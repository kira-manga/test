package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Recipe/kit acyclic graph authoring validation + virtual/configurable mixed-fulfillment kits
 * (LF-CAT-07, LF-CAT-09, #28, #163, #165, #166).
 *
 * Key invariants:
 * - Cyclic kit/recipe dependency graphs (direct or transitive), incompatible dimensional units,
 *   and missing required choice groups reject BEFORE activation.
 * - Zero fictional virtual parent stock (`virtualParentStockAllowed = false`).
 * - Parent charge is allocated penny-exactly across children (`sum == parentCharge`).
 * - Retail, kitchen-prepared, and service children retain independent reservation/issue/completion
 *   timing; parent payment NEVER reissues already-issued or completed children.
 */
@Serializable
public enum class LocalKitChildFulfillmentKindV1 {
    RETAIL_STOCKED,
    KITCHEN_PREPARED,
    SERVICE,
}

@Serializable
public enum class LocalKitChildTimingStageV1 {
    PENDING_ALLOCATION,
    RESERVED,
    SENT_TO_STATION,
    ISSUED_OR_PREPARING,
    COMPLETED,
}

@Serializable
public data class LocalKitGraphEdgeV1(
    public val parentSkuId: DomainId,
    public val childSkuId: DomainId,
)

@Serializable
public data class LocalKitChoiceGroupV1(
    public val groupId: DomainId,
    public val required: Boolean,
    public val optionIds: List<DomainId>,
    public val excludedOptionPairs: List<Pair<DomainId, DomainId>> = emptyList(),
) {
    init {
        require(optionIds.size in 1..16 && optionIds.distinct().size == optionIds.size)
    }
}

@Serializable
public data class LocalKitComponentSlotV1(
    public val slotId: DomainId,
    public val componentSkuId: DomainId,
    public val fulfillmentKind: LocalKitChildFulfillmentKindV1,
    public val quantity: Quantity,
    public val expectedUnitId: DomainId,
    public val expectedScale: Int,
    public val allocationWeightBasisPoints: Int,
    public val choiceGroupId: DomainId? = null,
    public val choiceOptionId: DomainId? = null,
) {
    init {
        require(quantity.scaled > 0 && allocationWeightBasisPoints > 0)
    }
}

@Serializable
public data class LocalKitChildAllocationV1(
    public val slotId: DomainId,
    public val componentSkuId: DomainId,
    public val fulfillmentKind: LocalKitChildFulfillmentKindV1,
    public val quantity: Quantity,
    public val allocatedCharge: Money,
    public val stage: LocalKitChildTimingStageV1,
    public val issueCount: Int,
    public val updatedAt: UtcInstant,
)

@Serializable
public sealed interface LocalConfigurableKitRequestV1 {
    public val recordId: DomainId

    /** Validate acyclic graph, dimensional unit compatibility, required choices & publish immutable kit definition. */
    @Serializable @SerialName("PUBLISH_KIT_DEFINITION")
    public data class PublishKitDefinition(
        override val recordId: DomainId,
        public val kitSkuId: DomainId,
        public val components: List<LocalKitComponentSlotV1>,
        public val choiceGroups: List<LocalKitChoiceGroupV1> = emptyList(),
        public val graphEdges: List<LocalKitGraphEdgeV1> = emptyList(),
    ) : LocalConfigurableKitRequestV1 {
        init {
            require(components.size in 1..16 && components.map { it.slotId }.distinct().size == components.size)
            require(choiceGroups.map { it.groupId }.distinct().size == choiceGroups.size)
        }
    }

    /** Allocate a configurable kit order without virtual parent stock, checking choices & splitting parent charge penny-exactly. */
    @Serializable @SerialName("ALLOCATE_KIT_ORDER")
    public data class AllocateKitOrder(
        override val recordId: DomainId,
        public val kitDefinitionId: DomainId,
        public val orderId: DomainId,
        public val parentCharge: Money,
        public val selectedChoiceOptionIds: List<DomainId> = emptyList(),
    ) : LocalConfigurableKitRequestV1 {
        init {
            require(parentCharge.minor > 0)
            require(selectedChoiceOptionIds.distinct().size == selectedChoiceOptionIds.size)
        }
    }

    /** Advance one child's independent fulfillment lifecycle (retail/kitchen/service). */
    @Serializable @SerialName("ADVANCE_CHILD_FULFILLMENT")
    public data class AdvanceChildFulfillment(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val slotId: DomainId,
        public val nextStage: LocalKitChildTimingStageV1,
    ) : LocalConfigurableKitRequestV1

    /** Record parent payment on the allocated kit order: NEVER reissues already-issued/completed children. */
    @Serializable @SerialName("RECORD_PARENT_PAYMENT")
    public data class RecordParentPayment(
        override val recordId: DomainId,
        public val expectedRevision: Revision,
        public val paymentOperationId: OperationId,
        public val amountPaid: Money,
    ) : LocalConfigurableKitRequestV1 {
        init {
            require(amountPaid.minor > 0)
        }
    }
}

@Serializable
public enum class LocalConfigurableKitRefusalV1 {
    RECORD_ALREADY_EXISTS,
    RECORD_NOT_FOUND,
    KIT_DEFINITION_NOT_FOUND,
    REVISION_CONFLICT,
    CYCLIC_RECIPE_OR_KIT_GRAPH,
    INCOMPATIBLE_COMPONENT_UNIT,
    INVALID_CHOICE_REFERENCE,
    MISSING_REQUIRED_CHOICE,
    EXCLUDED_CHOICE_COMBINATION,
    CHILD_SLOT_NOT_FOUND,
    INVALID_CHILD_STAGE_TRANSITION,
    ALREADY_PAID,
    PAYMENT_AMOUNT_MISMATCH,
}

@Serializable
public data class LocalKitDefinitionViewV1(
    public val kitDefinitionId: DomainId,
    public val revision: Revision,
    public val kitSkuId: DomainId,
    public val virtualParentStockAllowed: Boolean,
    public val components: List<LocalKitComponentSlotV1>,
    public val choiceGroups: List<LocalKitChoiceGroupV1>,
    public val graphEdges: List<LocalKitGraphEdgeV1>,
    public val publishedAt: UtcInstant,
)

@Serializable
public data class LocalKitOrderViewV1(
    public val kitOrderId: DomainId,
    public val revision: Revision,
    public val kitDefinitionId: DomainId,
    public val orderId: DomainId,
    public val virtualParentStockAllowed: Boolean,
    public val parentCharge: Money,
    public val selectedChoiceOptionIds: List<DomainId>,
    public val children: List<LocalKitChildAllocationV1>,
    public val parentPaid: Boolean,
    public val paymentOperationId: OperationId?,
    public val paymentReissueCount: Int,
    public val allocatedAt: UtcInstant,
    public val paidAt: UtcInstant?,
)

@Serializable
public sealed interface LocalConfigurableKitResultV1 {
    @Serializable @SerialName("DEFINITION_RECORDED")
    public data class DefinitionRecorded(public val definition: LocalKitDefinitionViewV1) : LocalConfigurableKitResultV1
    @Serializable @SerialName("ORDER_RECORDED")
    public data class OrderRecorded(public val order: LocalKitOrderViewV1) : LocalConfigurableKitResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalConfigurableKitRefusalV1) : LocalConfigurableKitResultV1
}

@Serializable
public data class LocalConfigurableKitQueryV1(public val recordId: DomainId)

@Serializable
public sealed interface LocalConfigurableKitReadResultV1 {
    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalConfigurableKitReadResultV1
    @Serializable @SerialName("DEFINITION")
    public data class Definition(public val definition: LocalKitDefinitionViewV1) : LocalConfigurableKitReadResultV1
    @Serializable @SerialName("ORDER")
    public data class Order(public val order: LocalKitOrderViewV1) : LocalConfigurableKitReadResultV1
}

public object LocalConfigurableKitCodec {
    public val COMMAND: CommandKey = CommandKey("sales.configurable-kit.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.configurable-kit.read", 1)
    public const val KIND: String = "sales.configurable-kit"
    public const val SCHEMA: String = "sales.configurable-kit/v1"

    public fun command(operationId: OperationId, request: LocalConfigurableKitRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalConfigurableKitRequestV1): StoredBytes =
        localSalesEncode(request, LocalConfigurableKitRequestV1.serializer(), 16_384)
    public fun decode(body: StoredBytes): LocalConfigurableKitRequestV1 =
        localSalesDecode(body, LocalConfigurableKitRequestV1.serializer(), 16_384)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun decodeResult(body: StoredBytes): LocalConfigurableKitResultV1 =
        localSalesDecode(body, LocalConfigurableKitResultV1.serializer(), 32_768)
    public fun read(recordId: DomainId): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(LocalConfigurableKitQueryV1(recordId), LocalConfigurableKitQueryV1.serializer(), 512))
    public fun decodeRead(body: StoredBytes): LocalConfigurableKitReadResultV1 =
        localSalesDecode(body, LocalConfigurableKitReadResultV1.serializer(), 32_768)

    internal fun result(value: LocalConfigurableKitResultV1): StoredBytes =
        localSalesEncode(value, LocalConfigurableKitResultV1.serializer(), 32_768)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("configurable_kit", id)
}

@Serializable
internal sealed interface ConfigurableKitStoredBodyV1 {
    val recordId: DomainId
    val revision: Revision
    @Serializable @SerialName("DEFINITION")
    data class Definition(val view: LocalKitDefinitionViewV1) : ConfigurableKitStoredBodyV1 {
        override val recordId: DomainId get() = view.kitDefinitionId
        override val revision: Revision get() = view.revision
    }
    @Serializable @SerialName("ORDER")
    data class Order(val view: LocalKitOrderViewV1) : ConfigurableKitStoredBodyV1 {
        override val recordId: DomainId get() = view.kitOrderId
        override val revision: Revision get() = view.revision
    }
}

@Serializable
internal data class ConfigurableKitRecordV1(val scope: LocalSalesScope, val body: ConfigurableKitStoredBodyV1)

internal suspend fun readConfigurableKitRecord(view: BusinessFactRead, id: DomainId): LocalSalesRow<ConfigurableKitStoredBodyV1>? =
    readConfigurableKitFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readConfigurableKitRecord(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<ConfigurableKitStoredBodyV1>? =
    readConfigurableKitFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readConfigurableKitFrom(
    scope: BranchScope,
    id: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claim: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<ConfigurableKitStoredBodyV1>? {
    val row = aggregate(LocalConfigurableKitCodec.key(id)) ?: return null
    requireLocalSalesSource(row.schema == LocalConfigurableKitCodec.SCHEMA && claim(LocalConfigurableKitCodec.idClaim(id)) == id)
    val record = decodeLocalSalesSource(row.payload, ConfigurableKitRecordV1.serializer(), 32_768)
    requireLocalSalesSource(record.scope.value() == scope && record.body.recordId == id && record.body.revision == row.domainRevision())
    return LocalSalesRow(row, record.body)
}

/** Deterministic DFS cycle detection over kit/recipe component dependency graph (LF-CAT-07). */
internal fun hasRecipeOrKitCycle(kitSkuId: DomainId, components: List<LocalKitComponentSlotV1>, extraEdges: List<LocalKitGraphEdgeV1>): Boolean {
    val adj = linkedMapOf<DomainId, MutableList<DomainId>>()
    for (c in components) adj.getOrPut(kitSkuId) { mutableListOf() }.add(c.componentSkuId)
    for (e in extraEdges) adj.getOrPut(e.parentSkuId) { mutableListOf() }.add(e.childSkuId)
    val state = mutableMapOf<DomainId, Int>() // 0=unvisited, 1=visiting, 2=done
    fun dfs(u: DomainId): Boolean {
        state[u] = 1
        for (v in adj[u].orEmpty()) {
            when (state[v] ?: 0) {
                1 -> return true
                0 -> if (dfs(v)) return true
            }
        }
        state[u] = 2
        return false
    }
    val nodes = (adj.keys + adj.values.flatten()).distinct()
    return nodes.any { (state[it] ?: 0) == 0 && dfs(it) }
}

/** Exact 128-bit overflow-free floor((a * b) / c) for 0 <= a, 0 <= b <= c <= Long.MAX_VALUE. */
private fun mulDivFloorNonNegative(a: Long, b: Long, c: Long): Long {
    check(a >= 0L && b >= 0L && c > 0L && b <= c)
    if (a == 0L || b == 0L) return 0L
    val au = a.toULong()
    val bu = b.toULong()
    val cu = c.toULong()
    val aHi = au shr 32
    val aLo = au and 0xffff_ffffuL
    val bHi = bu shr 32
    val bLo = bu and 0xffff_ffffuL
    val p0 = aLo * bLo
    val p1 = aLo * bHi
    val p2 = aHi * bLo
    val p3 = aHi * bHi
    val mid = (p0 shr 32) + (p1 and 0xffff_ffffuL) + (p2 and 0xffff_ffffuL)
    var hi = p3 + (p1 shr 32) + (p2 shr 32) + (mid shr 32)
    val lo = (mid shl 32) or (p0 and 0xffff_ffffuL)
    // Guaranteed hi < cu because b <= c => a * b <= a * c < 2^64 * c.
    var rem = hi
    var quotient = 0uL
    for (bit in 63 downTo 0) {
        val nextBit = (lo shr bit) and 1uL
        val overflowBit = rem shr 63
        rem = (rem shl 1) or nextBit
        if (overflowBit != 0uL || rem >= cu) {
            rem -= cu
            quotient = quotient or (1uL shl bit)
        }
    }
    return quotient.toLong()
}

/** Exact deterministic minor-unit parent charge allocation across kit children (`sum == parentCharge`). */
internal fun allocateParentChargeExact(parentCharge: Money, slots: List<LocalKitComponentSlotV1>): List<Money> {
    check(parentCharge.minor >= 0L && slots.isNotEmpty())
    var totalWeight = 0L
    for (slot in slots) {
        totalWeight = checkedAddNonNegative(totalWeight, slot.allocationWeightBasisPoints.toLong())
            ?: error("Kit allocation weight sum overflow")
    }
    check(totalWeight > 0L)
    val shares = LongArray(slots.size)
    var assigned = 0L
    for (i in slots.indices) {
        val share = mulDivFloorNonNegative(parentCharge.minor, slots[i].allocationWeightBasisPoints.toLong(), totalWeight)
        shares[i] = share
        assigned = checkedAddNonNegative(assigned, share) ?: error("Kit allocation share sum overflow")
    }
    var remainder = checkedSubNonNegative(parentCharge.minor, assigned) ?: error("Kit allocation remainder underflow")
    var idx = 0
    while (remainder > 0L) {
        shares[idx % shares.size] = checkedAddNonNegative(shares[idx % shares.size], 1L)
            ?: error("Kit allocation remainder overflow")
        remainder -= 1L
        idx += 1
    }
    return shares.map { Money(parentCharge.currency, it) }
}

internal fun configurableKitAuthorizationRequirement(
    scope: BranchScope,
    request: LocalConfigurableKitRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement = when (request) {
    is LocalConfigurableKitRequestV1.PublishKitDefinition -> AuthorizationRequirement(
        Permission(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER),
        scope,
        ActionBinding(request.recordId, Revision(0), semanticDigest, operationId, "kit.definition.publish"),
    )
    is LocalConfigurableKitRequestV1.AllocateKitOrder -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.recordId, Revision(0), semanticDigest, operationId, "kit.order.allocate"),
    )
    is LocalConfigurableKitRequestV1.AdvanceChildFulfillment -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.recordId, request.expectedRevision, semanticDigest, operationId, "kit.order.advance_child"),
    )
    is LocalConfigurableKitRequestV1.RecordParentPayment -> AuthorizationRequirement(
        Permission(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.recordId, request.expectedRevision, semanticDigest, operationId, "kit.order.record_payment"),
    )
}

internal fun configurableKitResources(recordId: DomainId, definitionId: DomainId?, actorId: DomainId): Set<RecoveryResourceKey> = buildSet {
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, recordId))
    definitionId?.let { add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, it)) }
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId))
}

internal fun proposeConfigurableKit(
    scope: BranchScope,
    request: LocalConfigurableKitRequestV1,
    current: LocalSalesRow<ConfigurableKitStoredBodyV1>?,
    definitionRow: LocalSalesRow<ConfigurableKitStoredBodyV1>?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalConfigurableKitRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject(
            "sales.configurable-kit.refused",
            LocalConfigurableKitCodec.result(LocalConfigurableKitResultV1.Refused(reason)),
        )
    fun write(body: ConfigurableKitStoredBodyV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalConfigurableKitCodec.key(body.recordId),
            before?.revision,
            LocalConfigurableKitCodec.SCHEMA,
            localSalesEncode(ConfigurableKitRecordV1(LocalSalesScope.from(scope), body), ConfigurableKitRecordV1.serializer(), 32_768),
        )

    return when (request) {
        is LocalConfigurableKitRequestV1.PublishKitDefinition -> when {
            current != null -> refuse(LocalConfigurableKitRefusalV1.RECORD_ALREADY_EXISTS)
            hasRecipeOrKitCycle(request.kitSkuId, request.components, request.graphEdges) ->
                refuse(LocalConfigurableKitRefusalV1.CYCLIC_RECIPE_OR_KIT_GRAPH)
            request.components.any { it.quantity.unitId != it.expectedUnitId || it.quantity.scale != it.expectedScale } ->
                refuse(LocalConfigurableKitRefusalV1.INCOMPATIBLE_COMPONENT_UNIT)
            request.components.any { slot ->
                val gid = slot.choiceGroupId
                val oid = slot.choiceOptionId
                (gid != null) != (oid != null) ||
                    (gid != null && request.choiceGroups.none { it.groupId == gid && oid in it.optionIds })
            } -> refuse(LocalConfigurableKitRefusalV1.INVALID_CHOICE_REFERENCE)
            else -> {
                val created = LocalKitDefinitionViewV1(
                    kitDefinitionId = request.recordId,
                    revision = Revision(0),
                    kitSkuId = request.kitSkuId,
                    virtualParentStockAllowed = false,
                    components = request.components,
                    choiceGroups = request.choiceGroups,
                    graphEdges = request.graphEdges,
                    publishedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalConfigurableKitCodec.result(LocalConfigurableKitResultV1.DefinitionRecorded(created)),
                    listOf(write(ConfigurableKitStoredBodyV1.Definition(created), null)),
                    listOf(ClaimChange.Acquire(LocalConfigurableKitCodec.idClaim(request.recordId), request.recordId)),
                )
            }
        }
        is LocalConfigurableKitRequestV1.AllocateKitOrder -> {
            val def = (definitionRow?.value as? ConfigurableKitStoredBodyV1.Definition)?.view
            when {
                current != null -> refuse(LocalConfigurableKitRefusalV1.RECORD_ALREADY_EXISTS)
                def == null -> refuse(LocalConfigurableKitRefusalV1.KIT_DEFINITION_NOT_FOUND)
                def.choiceGroups.any { group ->
                    group.required && group.optionIds.none { it in request.selectedChoiceOptionIds }
                } -> refuse(LocalConfigurableKitRefusalV1.MISSING_REQUIRED_CHOICE)
                def.choiceGroups.any { group ->
                    group.excludedOptionPairs.any { (a, b) -> a in request.selectedChoiceOptionIds && b in request.selectedChoiceOptionIds }
                } -> refuse(LocalConfigurableKitRefusalV1.EXCLUDED_CHOICE_COMBINATION)
                else -> {
                    val activeSlots = def.components.filter { it.choiceOptionId == null || it.choiceOptionId in request.selectedChoiceOptionIds }
                    if (activeSlots.isEmpty()) return refuse(LocalConfigurableKitRefusalV1.MISSING_REQUIRED_CHOICE)
                    val charges = allocateParentChargeExact(request.parentCharge, activeSlots)
                    val children = activeSlots.zip(charges).map { (slot, charge) ->
                        val initialStage = when (slot.fulfillmentKind) {
                            LocalKitChildFulfillmentKindV1.RETAIL_STOCKED -> LocalKitChildTimingStageV1.RESERVED
                            LocalKitChildFulfillmentKindV1.KITCHEN_PREPARED -> LocalKitChildTimingStageV1.PENDING_ALLOCATION
                            LocalKitChildFulfillmentKindV1.SERVICE -> LocalKitChildTimingStageV1.PENDING_ALLOCATION
                        }
                        LocalKitChildAllocationV1(
                            slotId = slot.slotId,
                            componentSkuId = slot.componentSkuId,
                            fulfillmentKind = slot.fulfillmentKind,
                            quantity = slot.quantity,
                            allocatedCharge = charge,
                            stage = initialStage,
                            issueCount = 0,
                            updatedAt = recordedAt,
                        )
                    }
                    val orderView = LocalKitOrderViewV1(
                        kitOrderId = request.recordId,
                        revision = Revision(0),
                        kitDefinitionId = def.kitDefinitionId,
                        orderId = request.orderId,
                        virtualParentStockAllowed = false,
                        parentCharge = request.parentCharge,
                        selectedChoiceOptionIds = request.selectedChoiceOptionIds,
                        children = children,
                        parentPaid = false,
                        paymentOperationId = null,
                        paymentReissueCount = 0,
                        allocatedAt = recordedAt,
                        paidAt = null,
                    )
                    ProposedOutcome.Apply(
                        LocalConfigurableKitCodec.result(LocalConfigurableKitResultV1.OrderRecorded(orderView)),
                        listOf(write(ConfigurableKitStoredBodyV1.Order(orderView), null)),
                        listOf(ClaimChange.Acquire(LocalConfigurableKitCodec.idClaim(request.recordId), request.recordId)),
                    )
                }
            }
        }
        is LocalConfigurableKitRequestV1.AdvanceChildFulfillment -> {
            val order = (current?.value as? ConfigurableKitStoredBodyV1.Order)?.view
            val child = order?.children?.singleOrNull { it.slotId == request.slotId }
            when {
                order == null -> refuse(LocalConfigurableKitRefusalV1.RECORD_NOT_FOUND)
                order.revision != request.expectedRevision -> refuse(LocalConfigurableKitRefusalV1.REVISION_CONFLICT)
                child == null -> refuse(LocalConfigurableKitRefusalV1.CHILD_SLOT_NOT_FOUND)
                request.nextStage.ordinal <= child.stage.ordinal -> refuse(LocalConfigurableKitRefusalV1.INVALID_CHILD_STAGE_TRANSITION)
                else -> {
                    val incrementIssue = child.issueCount == 0 && request.nextStage in setOf(
                        LocalKitChildTimingStageV1.SENT_TO_STATION,
                        LocalKitChildTimingStageV1.ISSUED_OR_PREPARING,
                        LocalKitChildTimingStageV1.COMPLETED,
                    )
                    val updatedChild = child.copy(
                        stage = request.nextStage,
                        issueCount = if (incrementIssue) 1 else child.issueCount,
                        updatedAt = recordedAt,
                    )
                    val next = order.copy(
                        revision = order.revision.next(),
                        children = order.children.map { if (it.slotId == request.slotId) updatedChild else it },
                    )
                    ProposedOutcome.Apply(
                        LocalConfigurableKitCodec.result(LocalConfigurableKitResultV1.OrderRecorded(next)),
                        listOf(write(ConfigurableKitStoredBodyV1.Order(next), current.stored)),
                        emptyList(),
                    )
                }
            }
        }
        is LocalConfigurableKitRequestV1.RecordParentPayment -> {
            val order = (current?.value as? ConfigurableKitStoredBodyV1.Order)?.view
            when {
                order == null -> refuse(LocalConfigurableKitRefusalV1.RECORD_NOT_FOUND)
                order.revision != request.expectedRevision -> refuse(LocalConfigurableKitRefusalV1.REVISION_CONFLICT)
                order.parentPaid -> refuse(LocalConfigurableKitRefusalV1.ALREADY_PAID)
                request.amountPaid != order.parentCharge -> refuse(LocalConfigurableKitRefusalV1.PAYMENT_AMOUNT_MISMATCH)
                else -> {
                    // Parent payment NEVER reissues children: every child's stage & issueCount remain untouched.
                    val next = order.copy(
                        revision = order.revision.next(),
                        parentPaid = true,
                        paymentOperationId = request.paymentOperationId,
                        paymentReissueCount = 0,
                        paidAt = recordedAt,
                    )
                    ProposedOutcome.Apply(
                        LocalConfigurableKitCodec.result(LocalConfigurableKitResultV1.OrderRecorded(next)),
                        listOf(write(ConfigurableKitStoredBodyV1.Order(next), current.stored)),
                        emptyList(),
                    )
                }
            }
        }
    }
}

public class LocalConfigurableKitHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalConfigurableKitCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalConfigurableKitCodec.KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalConfigurableKitCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalConfigurableKitCodec.decode(normalized)
        val defId = (request as? LocalConfigurableKitRequestV1.AllocateKitOrder)?.kitDefinitionId
        val req = configurableKitAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val resources = configurableKitResources(request.recordId, defId, context.originalActorId)
        fun refuseOutcome(reason: LocalConfigurableKitRefusalV1): ProposedOutcome.Reject =
            ProposedOutcome.Reject("sales.configurable-kit.refused",
                LocalConfigurableKitCodec.result(LocalConfigurableKitResultV1.Refused(reason)))
        val current: LocalSalesRow<ConfigurableKitStoredBodyV1>?
        val definitionRow: LocalSalesRow<ConfigurableKitStoredBodyV1>?
        try {
            current = readConfigurableKitRecord(view, request.recordId)
            definitionRow = defId?.let { readConfigurableKitRecord(view, it) }
        } catch (_: LocalSalesSourceUnavailable) {
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = resources
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    refuseOutcome(LocalConfigurableKitRefusalV1.RECORD_NOT_FOUND)
            }
        }
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return try {
                    proposeConfigurableKit(context.scope, request, current, definitionRow, recordedAt)
                } catch (_: LocalSalesWireCapacityExceeded) {
                    refuseOutcome(LocalConfigurableKitRefusalV1.INVALID_CHILD_STAGE_TRANSITION)
                } catch (_: LocalSalesCapacityExceeded) {
                    refuseOutcome(LocalConfigurableKitRefusalV1.INVALID_CHILD_STAGE_TRANSITION)
                } catch (_: ArithmeticException) {
                    refuseOutcome(LocalConfigurableKitRefusalV1.PAYMENT_AMOUNT_MISMATCH)
                }
            }
        }
    }
}

public class LocalConfigurableKitReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalConfigurableKitCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalConfigurableKitQueryV1.serializer(), 512),
            LocalConfigurableKitQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalConfigurableKitQueryV1.serializer(), 512)
        val found = readConfigurableKitRecord(view, query.recordId)?.value
        val result: LocalConfigurableKitReadResultV1 = when (found) {
            null -> LocalConfigurableKitReadResultV1.NotFound
            is ConfigurableKitStoredBodyV1.Definition -> LocalConfigurableKitReadResultV1.Definition(found.view)
            is ConfigurableKitStoredBodyV1.Order -> LocalConfigurableKitReadResultV1.Order(found.view)
        }
        val binding = ActionBinding(query.recordId, Revision(0), context.semanticDigest, null, "kit.record.read")
        val required = listOf(
            if (found is ConfigurableKitStoredBodyV1.Order) {
                AuthorizationRequirement(
                    Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM),
                    context.scope,
                    binding,
                    owner = OwnerConstraint.OwnerPrivate(context.actorId),
                )
            } else {
                AuthorizationRequirement(
                    Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                    context.scope,
                    binding,
                )
            },
        )
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(result, LocalConfigurableKitReadResultV1.serializer(), 32_768)
            }
        }
    }
}
