package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Master-authoritative resumable bulk opening-stock batch and durable chunk checkpoint (#141 / #18).
 *
 * Bridges the 16-positive-slice receiving ceiling into the live opening-stock workflow by persisting
 * the deterministic [ResumableBulkOpeningPlanner] plan and advancing its [ResumableOpeningCheckpoint]
 * ONLY after independently verifying each chunk's committed `RECEIPT_DOCUMENT` in SQLite:
 * - Every approved allocation on the opening basis must have either >= 1 positive slice or an explicit
 *   ZERO confirmation (blank rows never imply zero).
 * - Quantity and owned-value ceilings per allocation are enforced strictly via [ResumableBulkOpeningPlanner].
 * - Each chunk receives a deterministic `chunkReceiptId` so a crash/restart between receipt commit and
 *   checkpoint confirmation reconciles cleanly without duplicating already-committed stock.
 * - Value fields are redacted from reads unless the caller holds current `INVENTORY_COST_READ`.
 */
@Serializable
public enum class LocalBulkOpeningBatchStatusV1 {
    IN_PROGRESS,
    COMPLETED,
}

@Serializable
public data class LocalBulkOpeningSliceInputV1(
    public val sourceId: DomainId,
    public val allocationId: DomainId,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val quantity: Quantity,
    public val ownedValue: Money,
    public val lotId: DomainId? = null,
    public val expiresAt: UtcInstant? = null,
    public val serialId: DomainId? = null,
    public val serialCode: String? = null,
    public val disposition: LocalReceiptDisposition = LocalReceiptDisposition.RELEASED,
) {
    init {
        quantity.requirePositive()
        require(ownedValue.minor >= 0L)
        require(disposition == LocalReceiptDisposition.RELEASED || disposition == LocalReceiptDisposition.QUARANTINE)
        require((serialId == null) == (serialCode == null))
    }

    public fun toCountedSlice(): CountedOpeningSlice = CountedOpeningSlice(
        sourceId = sourceId,
        allocationId = allocationId,
        skuId = skuId,
        warehouseId = warehouseId,
        quantity = quantity,
        ownedValue = ownedValue,
        lotId = lotId,
        serialId = serialId,
    )
}

@Serializable
public data class LocalBulkOpeningSliceViewV1(
    public val sourceId: DomainId,
    public val allocationId: DomainId,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val quantity: Quantity,
    public val ownedValue: Money? = null,
    public val lotId: DomainId? = null,
    public val expiresAt: UtcInstant? = null,
    public val serialId: DomainId? = null,
    public val serialCode: String? = null,
    public val disposition: LocalReceiptDisposition = LocalReceiptDisposition.RELEASED,
) {
    public fun withoutCosts(): LocalBulkOpeningSliceViewV1 = copy(ownedValue = null)

    public fun toCountedSlice(): CountedOpeningSlice = CountedOpeningSlice(
        sourceId = sourceId,
        allocationId = allocationId,
        skuId = skuId,
        warehouseId = warehouseId,
        quantity = quantity,
        ownedValue = checkNotNull(ownedValue),
        lotId = lotId,
        serialId = serialId,
    )
}

@Serializable
public data class LocalBulkOpeningChunkV1(
    public val chunkIndex: Int,
    public val chunkReceiptId: DomainId,
    public val chunkDigest: String,
    public val chunkTotalValue: Money? = null,
    public val slices: List<LocalBulkOpeningSliceViewV1>,
) {
    init {
        require(chunkIndex >= 0 && slices.size in 1..ResumableBulkOpeningPlanner.MAX_POSITIVE_SLICES_PER_CHUNK)
        require(chunkDigest.isNotBlank())
    }

    public fun withoutCosts(): LocalBulkOpeningChunkV1 = copy(
        chunkTotalValue = null,
        slices = slices.map { it.withoutCosts() },
    )
}

@Serializable
public data class LocalBulkOpeningCommittedChunkV1(
    public val chunkIndex: Int,
    public val receiptId: DomainId,
    public val operationId: OperationId,
    public val chunkDigest: String,
    public val committedSourceIds: List<DomainId>,
    public val committedValue: Money? = null,
    public val committedAt: UtcInstant,
) {
    public fun withoutCosts(): LocalBulkOpeningCommittedChunkV1 = copy(committedValue = null)

    public fun toDomainRecord(): CommittedOpeningChunkRecord = CommittedOpeningChunkRecord(
        chunkIndex = chunkIndex,
        receiptId = receiptId,
        operationId = operationId,
        chunkDigest = chunkDigest,
        committedSourceIds = committedSourceIds,
        committedValue = checkNotNull(committedValue),
        committedAt = committedAt,
    )
}

@Serializable
public data class LocalBulkOpeningBatchV1(
    public val batchId: DomainId,
    public val revision: Revision,
    public val basisId: DomainId,
    public val basisRevision: Revision,
    public val reasonCode: String,
    public val planDigest: String,
    public val totalPositiveSlices: Int,
    public val totalOwnedValue: Money? = null,
    public val explicitZeroAllocations: List<DomainId>,
    public val chunks: List<LocalBulkOpeningChunkV1>,
    public val committedChunks: List<LocalBulkOpeningCommittedChunkV1>,
    public val status: LocalBulkOpeningBatchStatusV1,
    public val plannedByActorId: DomainId,
    public val plannedAt: UtcInstant,
    public val updatedAt: UtcInstant,
) {
    public val nextChunkIndex: Int get() = committedChunks.size
    public val remainingChunks: Int get() = (chunks.size - committedChunks.size).coerceAtLeast(0)
    public fun nextChunkOrNull(): LocalBulkOpeningChunkV1? = chunks.getOrNull(committedChunks.size)

    public fun withoutCosts(): LocalBulkOpeningBatchV1 = copy(
        totalOwnedValue = null,
        chunks = chunks.map { it.withoutCosts() },
        committedChunks = committedChunks.map { it.withoutCosts() },
    )

    internal fun toDomainPlan(scope: BranchScope): BulkOpeningPlan = BulkOpeningPlan(
        batchId = batchId,
        scope = InventoryScope(scope.companyId, scope.branchId),
        basisId = basisId,
        basisRevision = basisRevision,
        chunks = chunks.map { c ->
            BulkOpeningChunkPlan(
                chunkIndex = c.chunkIndex,
                batchId = batchId,
                slices = c.slices.map { it.toCountedSlice() },
                chunkTotalValue = checkNotNull(c.chunkTotalValue),
                chunkDigest = c.chunkDigest,
            )
        },
        explicitZeroAllocations = explicitZeroAllocations.toSet(),
        totalPositiveSlices = totalPositiveSlices,
        totalOwnedValue = checkNotNull(totalOwnedValue),
        planDigest = planDigest,
    )

    internal fun toDomainCheckpoint(scope: BranchScope): ResumableOpeningCheckpoint = ResumableOpeningCheckpoint(
        batchId = batchId,
        scope = InventoryScope(scope.companyId, scope.branchId),
        basisId = basisId,
        basisRevision = basisRevision,
        planDigest = planDigest,
        totalChunks = chunks.size,
        committedChunks = committedChunks.map { it.toDomainRecord() },
        explicitZeroAllocations = explicitZeroAllocations.toSet(),
    )
}

@Serializable
public sealed interface LocalBulkOpeningRequestV1 {
    public val batchId: DomainId

    @Serializable @SerialName("PLAN_BATCH")
    public data class PlanBatch(
        override val batchId: DomainId,
        public val basisId: DomainId,
        public val expectedBasisRevision: Revision,
        public val slices: List<LocalBulkOpeningSliceInputV1>,
        public val explicitZeroAllocations: List<DomainId> = emptyList(),
        public val reasonCode: String,
    ) : LocalBulkOpeningRequestV1 {
        init {
            require(slices.size <= MAX_SLICES_PER_BATCH)
            require(explicitZeroAllocations.size <= MAX_ZERO_ALLOCATIONS &&
                explicitZeroAllocations.distinct().size == explicitZeroAllocations.size)
            require(reasonCode.length in 1..128 && reasonCode.isNotBlank() && reasonCode.none(Char::isISOControl))
        }

        public companion object {
            public const val MAX_SLICES_PER_BATCH: Int = 64
            public const val MAX_ZERO_ALLOCATIONS: Int = 64
        }
    }

    @Serializable @SerialName("RECORD_CHUNK_COMMITTED")
    public data class RecordChunkCommitted(
        override val batchId: DomainId,
        public val expectedRevision: Revision,
        public val chunkIndex: Int,
        public val receiptId: DomainId,
    ) : LocalBulkOpeningRequestV1 {
        init {
            require(expectedRevision.value >= 1L && chunkIndex >= 0)
        }
    }
}

@Serializable
public enum class LocalBulkOpeningRefusalV1 {
    STOCK_NOT_ACTIVATED,
    ALREADY_EXISTS,
    NOT_FOUND,
    STALE_REVISION,
    BASIS_REQUIRED,
    BASIS_EXPIRED,
    SKU_REQUIRED,
    WAREHOUSE_REQUIRED,
    EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY,
    ALLOWANCE_ALREADY_USED,
    PLANNING_REJECTED,
    ALREADY_COMPLETE,
    CHUNK_OUT_OF_ORDER,
    RECEIPT_VERIFICATION_FAILED,
    CAPACITY_REQUIRED,
}

@Serializable
public sealed interface LocalBulkOpeningResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val batch: LocalBulkOpeningBatchV1) : LocalBulkOpeningResultV1

    @Serializable @SerialName("REFUSED")
    public data class Refused(
        public val batchId: DomainId,
        public val reason: LocalBulkOpeningRefusalV1,
        public val detail: String? = null,
    ) : LocalBulkOpeningResultV1
}

@Serializable
public data class LocalBulkOpeningQueryV1(
    public val batchId: DomainId? = null,
    public val basisId: DomainId? = null,
    public val after: DomainId? = null,
    public val limit: Int = DEFAULT_PAGE_SIZE,
    public val includeCosts: Boolean = false,
) {
    init {
        require(limit in 1..MAX_PAGE_SIZE)
        require(batchId == null || (after == null && basisId == null))
    }

    public companion object {
        public const val DEFAULT_PAGE_SIZE: Int = 10
        public const val MAX_PAGE_SIZE: Int = 20
    }
}

@Serializable
public data class LocalBulkOpeningPageV1(
    public val query: LocalBulkOpeningQueryV1,
    public val items: List<LocalBulkOpeningBatchV1>,
    public val nextAfter: DomainId? = null,
    public val nextChunkReceiptCommitted: Boolean = false,
)

public fun localBulkOpeningChunkReceiptId(batchId: DomainId, chunkIndex: Int): DomainId =
    productionStockEventId("opening-batch-chunk-receipt", "${batchId.value}/$chunkIndex")

public object LocalBulkOpeningCodec {
    public val COMMAND: CommandKey = CommandKey("local.inventory.opening-batch.write", 1)
    public val QUERY: ReadKey = ReadKey("local.inventory.opening-batch.read", 1)
    public const val KIND: String = "local.inventory.opening-batch"
    public const val SCHEMA: String = "local.inventory.opening-batch/v1"
    public const val CLAIM_NAMESPACE: String = LocalStockStoreProfile.BULK_OPENING_CLAIM_NAMESPACE
    public const val REFUSED_CODE: String = "inventory.opening_batch.refused"
    internal const val MAX_REQUEST_BYTES: Int = 65_536
    internal const val MAX_RECORD_BYTES: Int = 65_536
    internal const val MAX_OUTPUT_BYTES: Int = 65_536

    private val json = StoreJsonProfiles.StrictOmitNulls

    public fun command(operationId: OperationId, request: LocalBulkOpeningRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))

    public fun encode(request: LocalBulkOpeningRequestV1): StoredBytes =
        encodeValue(request, LocalBulkOpeningRequestV1.serializer(), MAX_REQUEST_BYTES)

    public fun decode(body: StoredBytes): LocalBulkOpeningRequestV1 =
        decodeValue(body, LocalBulkOpeningRequestV1.serializer(), MAX_REQUEST_BYTES)

    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))

    public fun decodeResult(body: StoredBytes): LocalBulkOpeningResultV1 =
        decodeValue(body, LocalBulkOpeningResultV1.serializer(), MAX_RECORD_BYTES)

    public fun read(query: LocalBulkOpeningQueryV1 = LocalBulkOpeningQueryV1()): ReadRequest =
        ReadRequest(QUERY, encodeQuery(query))

    public fun encodeQuery(query: LocalBulkOpeningQueryV1): StoredBytes =
        encodeValue(query, LocalBulkOpeningQueryV1.serializer(), 1_024)

    public fun decodeQuery(body: StoredBytes): LocalBulkOpeningQueryV1 =
        decodeValue(body, LocalBulkOpeningQueryV1.serializer(), 1_024)

    public fun decodePage(body: StoredBytes): LocalBulkOpeningPageV1 =
        decodeValue(body, LocalBulkOpeningPageV1.serializer(), MAX_OUTPUT_BYTES)

    internal fun encodeResult(result: LocalBulkOpeningResultV1): StoredBytes =
        encodeValue(result, LocalBulkOpeningResultV1.serializer(), MAX_RECORD_BYTES)

    internal fun boundedEncodeResult(result: LocalBulkOpeningResultV1): StoredBytes? =
        boundedEncodeValue(result, LocalBulkOpeningResultV1.serializer(), MAX_RECORD_BYTES)

    internal fun encodePage(page: LocalBulkOpeningPageV1): StoredBytes =
        encodeValue(page, LocalBulkOpeningPageV1.serializer(), MAX_OUTPUT_BYTES)

    internal fun encodedPageByteSize(page: LocalBulkOpeningPageV1): Int =
        json.encodeToString(LocalBulkOpeningPageV1.serializer(), page).encodeToByteArray(throwOnInvalidSequence = true).size

    internal fun encodeRecord(record: BulkOpeningStoredRecordV1): StoredBytes =
        encodeValue(record, BulkOpeningStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun boundedEncodeRecord(record: BulkOpeningStoredRecordV1): StoredBytes? =
        boundedEncodeValue(record, BulkOpeningStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun decodeRecord(body: StoredBytes): BulkOpeningStoredRecordV1 =
        decodeValue(body, BulkOpeningStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun key(batchId: DomainId): AggregateKey = AggregateKey(KIND, batchId)
    internal fun idClaim(batchId: DomainId): ClaimKey = ClaimKey(CLAIM_NAMESPACE, "batch/${batchId.value}")
    internal fun basisClaim(basisId: DomainId): ClaimKey = ClaimKey(CLAIM_NAMESPACE, "basis/${basisId.value}")

    private fun <T> boundedEncodeValue(value: T, serializer: KSerializer<T>, maxBytes: Int): StoredBytes? {
        val bytes = json.encodeToString(serializer, value).encodeToByteArray(throwOnInvalidSequence = true)
        return if (bytes.size in 1..maxBytes) StoredBytes(bytes) else {
            bytes.fill(0)
            null
        }
    }

    private fun <T> encodeValue(value: T, serializer: KSerializer<T>, maxBytes: Int): StoredBytes {
        val bytes = json.encodeToString(serializer, value).encodeToByteArray(throwOnInvalidSequence = true)
        require(bytes.size <= maxBytes) { "Bulk opening payload exceeds $maxBytes bytes" }
        return StoredBytes(bytes)
    }

    private fun <T> decodeValue(body: StoredBytes, serializer: KSerializer<T>, maxBytes: Int): T {
        require(body.size in 1..maxBytes) { "Bulk opening payload out of bounds" }
        val text = body.copyBytes().decodeToString(throwOnInvalidSequence = true)
        return json.decodeFromString(serializer, text)
    }
}

@Serializable
internal data class BulkOpeningStoredRecordV1(
    val scope: BranchScope,
    val batch: LocalBulkOpeningBatchV1,
)

internal fun bulkOpeningRequirement(
    scope: BranchScope,
    request: LocalBulkOpeningRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement = when (request) {
    is LocalBulkOpeningRequestV1.PlanBatch -> AuthorizationRequirement(
        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.batchId, Revision(0), semanticDigest, operationId, "inventory.opening_batch.plan"),
    )
    is LocalBulkOpeningRequestV1.RecordChunkCommitted -> AuthorizationRequirement(
        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.batchId, request.expectedRevision, semanticDigest, operationId, "inventory.opening_batch.record_chunk"),
    )
}

internal fun bulkOpeningCostRequirement(
    scope: BranchScope,
    base: AuthorizationRequirement,
): AuthorizationRequirement = AuthorizationRequirement(
    Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM),
    scope,
    checkNotNull(base.binding).copy(reasonCode = "inventory.opening_batch.cost_disclosure"),
)

internal fun bulkOpeningResources(
    request: LocalBulkOpeningRequestV1,
    actorId: DomainId,
): Set<RecoveryResourceKey> = buildSet {
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId))
    add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.batchId))
    add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.batchId))
    when (request) {
        is LocalBulkOpeningRequestV1.PlanBatch -> {
            add(RecoveryResourceKey(RecoveryResourceKind.PO_ALLOWANCE, request.basisId))
            for (slice in request.slices) {
                add(RecoveryResourceKey(RecoveryResourceKind.STOCK, slice.skuId))
                add(RecoveryResourceKey(RecoveryResourceKind.STOCK, slice.warehouseId))
                add(RecoveryResourceKey(RecoveryResourceKind.PO_ALLOWANCE, slice.allocationId))
            }
            for (zeroAlloc in request.explicitZeroAllocations) {
                add(RecoveryResourceKey(RecoveryResourceKind.PO_ALLOWANCE, zeroAlloc))
            }
        }
        is LocalBulkOpeningRequestV1.RecordChunkCommitted -> {
            add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.receiptId))
            add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.receiptId))
        }
    }
}

private data class BulkOpeningBatchRowV1(
    val row: StoredAggregate,
    val record: BulkOpeningStoredRecordV1,
)

private suspend fun readBulkOpeningBatchFrom(
    scope: BranchScope,
    batchId: DomainId,
    readAggregate: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
): BulkOpeningBatchRowV1? {
    val row = readAggregate(LocalBulkOpeningCodec.key(batchId))
    val claim = readClaim(LocalBulkOpeningCodec.idClaim(batchId))
    check((row == null) == (claim == null)) { "Bulk opening batch row/claim mismatch" }
    if (row == null) return null
    check(row.schema == LocalBulkOpeningCodec.SCHEMA && claim == batchId && row.digest == sha256(row.payload.copyBytes()))
    val record = LocalBulkOpeningCodec.decodeRecord(row.payload)
    check(record.scope == scope && record.batch.batchId == batchId && record.batch.revision == row.revision)
    return BulkOpeningBatchRowV1(row, record)
}

/** Resolves the owning batch ID when [documentId] matches any planned chunk receipt ID of a
 * persisted legacy (#555/#556) bulk-opening batch that lacks explicit `receipt/` claims. */
internal suspend fun findLegacyBulkOpeningReceiptOwner(
    view: CommandReadView,
    documentId: DomainId,
): DomainId? {
    var found: DomainId? = null
    StoreCursorPaginator.scanClaimKeys(view, LocalBulkOpeningCodec.CLAIM_NAMESPACE, "batch/", pageSize = 50) { entry ->
        if (isLegacyBulkOpeningReceiptOwner(view.scope, entry.ownerId, documentId, { view.aggregate(it) }, { view.claim(it) })) {
            found = entry.ownerId
            false
        } else {
            true
        }
    }
    return found
}

internal suspend fun findLegacyBulkOpeningReceiptOwner(
    command: RuntimeHistoricalCommand,
    documentId: DomainId,
): DomainId? {
    var found: DomainId? = null
    command.forEachClaimKey(LocalBulkOpeningCodec.CLAIM_NAMESPACE, "batch/") { claimKey ->
        if (found != null) return@forEachClaimKey
        val batchId = command.claim(claimKey) ?: return@forEachClaimKey
        if (isLegacyBulkOpeningReceiptOwner(command.scope, batchId, documentId, { command.aggregateSource(it)?.row }, { command.claim(it) })) {
            found = batchId
        }
    }
    return found
}

private suspend fun isLegacyBulkOpeningReceiptOwner(
    scope: BranchScope,
    batchId: DomainId,
    documentId: DomainId,
    readAggregate: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
): Boolean {
    val row = readAggregate(LocalBulkOpeningCodec.key(batchId))
        ?: throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
    check(row.schema == LocalBulkOpeningCodec.SCHEMA && row.digest == sha256(row.payload.copyBytes()))
    val record = LocalBulkOpeningCodec.decodeRecord(row.payload)
    check(record.scope == scope && record.batch.batchId == batchId && record.batch.revision == row.revision)
    val batch = record.batch
    val hasExplicitReceiptClaim = batch.chunks.firstOrNull()?.let { first ->
        readClaim(LocalStockStoreProfile.bulkOpeningReceiptClaim(first.chunkReceiptId)) == batchId
    } == true
    return !hasExplicitReceiptClaim && batch.chunks.any { it.chunkReceiptId == documentId }
}

private data class BulkOpeningPlanConflictCacheV1(
    val legacyOccupiedReceiptIds: Set<DomainId>,
    val conflictingSourceIds: Set<DomainId>,
    val conflictingLineIds: Set<DomainId>,
    val conflictingSerialIds: Set<DomainId>,
    val conflictingSerialCodes: Set<String>,
    val conflictingFirstEntrySkuIds: Set<DomainId>,
)

/** Single-pass scan caching all pending batch conflicts and legacy receipt reservations for PlanBatch. */
private suspend fun scanBulkOpeningPlanConflicts(
    view: CommandReadView,
    chunkReceiptIds: Set<DomainId>,
    sourceIds: Set<DomainId>,
    lineIds: Set<DomainId>,
    serialIds: Set<DomainId>,
    serialCodes: Set<String>,
    firstEntrySkuIds: Set<DomainId>,
    excludeBatchId: DomainId,
): BulkOpeningPlanConflictCacheV1 {
    if (chunkReceiptIds.isEmpty() && sourceIds.isEmpty() && lineIds.isEmpty() &&
        serialIds.isEmpty() && serialCodes.isEmpty() && firstEntrySkuIds.isEmpty()
    ) {
        return BulkOpeningPlanConflictCacheV1(emptySet(), emptySet(), emptySet(), emptySet(), emptySet(), emptySet())
    }
    val legacyOccupiedReceiptIds = mutableSetOf<DomainId>()
    val conflictingSourceIds = mutableSetOf<DomainId>()
    val conflictingLineIds = mutableSetOf<DomainId>()
    val conflictingSerialIds = mutableSetOf<DomainId>()
    val conflictingSerialCodes = mutableSetOf<String>()
    val conflictingFirstEntrySkuIds = mutableSetOf<DomainId>()
    val excludedBatch = if (firstEntrySkuIds.isNotEmpty()) {
        readBulkOpeningBatchFrom(view.scope, excludeBatchId, { view.aggregate(it) }, { view.claim(it) })?.record?.batch
    } else null
    val itemClaimCache = mutableMapOf<DomainId, Boolean>()
    suspend fun hasItemClaim(skuId: DomainId): Boolean =
        itemClaimCache.getOrPut(skuId) { view.claim(LocalStockStoreProfile.itemClaim(skuId)) != null }
    val excludedSelfPostedCache = mutableMapOf<DomainId, Boolean>()
    suspend fun excludedBatchHasPosted(skuId: DomainId): Boolean =
        excludedBatch != null && excludedSelfPostedCache.getOrPut(skuId) {
            batchHasPostedChunkForSku(excludedBatch, skuId) { view.claim(it) }
        }
    StoreCursorPaginator.scanClaimKeys(view, LocalBulkOpeningCodec.CLAIM_NAMESPACE, "batch/", pageSize = 50) { entry ->
        val batchId = entry.ownerId
        val row = view.aggregate(LocalBulkOpeningCodec.key(batchId))
            ?: throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
        check(row.schema == LocalBulkOpeningCodec.SCHEMA && row.digest == sha256(row.payload.copyBytes()))
        val record = LocalBulkOpeningCodec.decodeRecord(row.payload)
        check(record.scope == view.scope && record.batch.batchId == batchId && record.batch.revision == row.revision)
        val batch = record.batch
        if (chunkReceiptIds.isNotEmpty() && batch.chunks.any { it.chunkReceiptId in chunkReceiptIds }) {
            val hasExplicitReceiptClaim = batch.chunks.firstOrNull()?.let { first ->
                view.claim(LocalStockStoreProfile.bulkOpeningReceiptClaim(first.chunkReceiptId)) == batchId
            } == true
            if (!hasExplicitReceiptClaim) {
                for (chunk in batch.chunks) {
                    if (chunk.chunkReceiptId in chunkReceiptIds) legacyOccupiedReceiptIds += chunk.chunkReceiptId
                }
            }
        }
        if (batchId == excludeBatchId) return@scanClaimKeys true
        var hasIdentityCandidate = false
        val matchedSkus = mutableSetOf<DomainId>()
        for (chunk in batch.chunks) {
            for (slice in chunk.slices) {
                if (!hasIdentityCandidate) {
                    if (slice.sourceId in sourceIds) {
                        hasIdentityCandidate = true
                    } else if (lineIds.isNotEmpty() &&
                        productionStockEventId("opening-batch-line", "${batch.batchId.value}/${chunk.chunkIndex}/${slice.sourceId.value}") in lineIds
                    ) {
                        hasIdentityCandidate = true
                    } else if (slice.serialId != null && slice.serialId in serialIds) {
                        hasIdentityCandidate = true
                    } else if (slice.serialCode != null && slice.serialCode in serialCodes) {
                        hasIdentityCandidate = true
                    }
                }
                if (slice.skuId in firstEntrySkuIds) {
                    matchedSkus += slice.skuId
                }
            }
        }
        if (!hasIdentityCandidate && matchedSkus.isEmpty()) return@scanClaimKeys true

        val chunkPosted = BooleanArray(batch.chunks.size)
        val batchPostedSkus = mutableSetOf<DomainId>()
        for ((idx, chunk) in batch.chunks.withIndex()) {
            val posted = view.claim(LocalStockStoreProfile.documentClaim(chunk.chunkReceiptId)) != null
            chunkPosted[idx] = posted
            if (posted) {
                for (slice in chunk.slices) batchPostedSkus += slice.skuId
            }
        }
        var firstSupersededChunkIdx = Int.MAX_VALUE
        for ((idx, chunk) in batch.chunks.withIndex()) {
            if (chunkPosted[idx]) continue
            for (slice in chunk.slices) {
                if (slice.skuId !in batchPostedSkus && hasItemClaim(slice.skuId)) {
                    firstSupersededChunkIdx = idx
                    break
                }
            }
            if (firstSupersededChunkIdx != Int.MAX_VALUE) break
        }
        if (hasIdentityCandidate) {
            for ((idx, chunk) in batch.chunks.withIndex()) {
                if (!chunkPosted[idx] && idx >= firstSupersededChunkIdx) continue
                for (slice in chunk.slices) {
                    if (slice.sourceId in sourceIds) conflictingSourceIds += slice.sourceId
                    if (lineIds.isNotEmpty()) {
                        val plannedLineId = productionStockEventId("opening-batch-line", "${batch.batchId.value}/${chunk.chunkIndex}/${slice.sourceId.value}")
                        if (plannedLineId in lineIds) conflictingLineIds += plannedLineId
                    }
                    if (slice.serialId != null && slice.serialId in serialIds) conflictingSerialIds += slice.serialId
                    if (slice.serialCode != null && slice.serialCode in serialCodes) conflictingSerialCodes += slice.serialCode
                }
            }
        }
        for (skuId in matchedSkus) {
            val otherHasPosted = skuId in batchPostedSkus
            val otherHasViableUnposted = batch.chunks.withIndex().any { (idx, chunk) ->
                !chunkPosted[idx] && idx < firstSupersededChunkIdx && chunk.slices.any { it.skuId == skuId }
            }
            val conflicts = if (excludedBatch == null) {
                otherHasViableUnposted
            } else if (otherHasPosted) {
                true
            } else if (otherHasViableUnposted && !hasItemClaim(skuId)) {
                val selfHasPosted = excludedBatchHasPosted(skuId)
                if (!selfHasPosted) {
                    val otherAt = batch.plannedAt.value.toEpochMilliseconds()
                    val selfAt = excludedBatch.plannedAt.value.toEpochMilliseconds()
                    otherAt < selfAt || (otherAt == selfAt && batch.batchId.value < excludedBatch.batchId.value)
                } else false
            } else false
            if (conflicts) conflictingFirstEntrySkuIds += skuId
        }
        true
    }
    return BulkOpeningPlanConflictCacheV1(
        legacyOccupiedReceiptIds = legacyOccupiedReceiptIds,
        conflictingSourceIds = conflictingSourceIds,
        conflictingLineIds = conflictingLineIds,
        conflictingSerialIds = conflictingSerialIds,
        conflictingSerialCodes = conflictingSerialCodes,
        conflictingFirstEntrySkuIds = conflictingFirstEntrySkuIds,
    )
}

/** Resolves the owning batch ID when any persisted bulk-opening batch reserves a requested
 * source ID, deterministic chunk line ID, serial ID, serial code, uncommitted (skuId, lotId) pair,
 * or pending opening SKU (until all chunks containing that SKU have posted). */
internal suspend fun findBulkOpeningSliceConflictOwner(
    view: CommandReadView,
    sourceIds: Set<DomainId> = emptySet(),
    lineIds: Set<DomainId> = emptySet(),
    serialIds: Set<DomainId> = emptySet(),
    serialCodes: Set<String> = emptySet(),
    skuLots: Set<Pair<DomainId, DomainId>> = emptySet(),
    firstEntrySkuIds: Set<DomainId> = emptySet(),
    excludeBatchId: DomainId? = null,
): DomainId? {
    if (sourceIds.isEmpty() && lineIds.isEmpty() && serialIds.isEmpty() &&
        serialCodes.isEmpty() && skuLots.isEmpty() && firstEntrySkuIds.isEmpty()
    ) {
        return null
    }
    val excludedBatch = if (firstEntrySkuIds.isNotEmpty() && excludeBatchId != null) {
        readBulkOpeningBatchFrom(view.scope, excludeBatchId, { view.aggregate(it) }, { view.claim(it) })?.record?.batch
    } else null
    var conflictOwner: DomainId? = null
    StoreCursorPaginator.scanClaimKeys(view, LocalBulkOpeningCodec.CLAIM_NAMESPACE, "batch/", pageSize = 50) { entry ->
        val batchId = entry.ownerId
        if (batchId == excludeBatchId) return@scanClaimKeys true
        if (batchHasSliceConflict(
                scope = view.scope,
                batchId = batchId,
                readAggregate = { view.aggregate(it) },
                readClaim = { view.claim(it) },
                sourceIds = sourceIds,
                lineIds = lineIds,
                serialIds = serialIds,
                serialCodes = serialCodes,
                skuLots = skuLots,
                firstEntrySkuIds = firstEntrySkuIds,
                excludedBatch = excludedBatch,
                historicalRule = BulkOpeningHistoricalConflictRule.CURRENT,
            )
        ) {
            conflictOwner = batchId
            false
        } else {
            true
        }
    }
    return conflictOwner
}

internal suspend fun findBulkOpeningSliceConflictOwner(
    command: RuntimeHistoricalCommand,
    sourceIds: Set<DomainId> = emptySet(),
    lineIds: Set<DomainId> = emptySet(),
    serialIds: Set<DomainId> = emptySet(),
    serialCodes: Set<String> = emptySet(),
    skuLots: Set<Pair<DomainId, DomainId>> = emptySet(),
    firstEntrySkuIds: Set<DomainId> = emptySet(),
    excludeBatchId: DomainId? = null,
    historicalRule: BulkOpeningHistoricalConflictRule = BulkOpeningHistoricalConflictRule.CURRENT,
): DomainId? {
    if (sourceIds.isEmpty() && lineIds.isEmpty() && serialIds.isEmpty() &&
        serialCodes.isEmpty() && skuLots.isEmpty() && firstEntrySkuIds.isEmpty()
    ) {
        return null
    }
    val excludedBatch = if (firstEntrySkuIds.isNotEmpty() && excludeBatchId != null) {
        readBulkOpeningBatchFrom(command.scope, excludeBatchId, { command.aggregateSource(it)?.row }, { command.claim(it) })?.record?.batch
    } else null
    var found: DomainId? = null
    command.forEachClaimKey(LocalBulkOpeningCodec.CLAIM_NAMESPACE, "batch/") { claimKey ->
        if (found != null) return@forEachClaimKey
        val batchId = command.claim(claimKey) ?: return@forEachClaimKey
        if (batchId == excludeBatchId) return@forEachClaimKey
        if (batchHasSliceConflict(
                scope = command.scope,
                batchId = batchId,
                readAggregate = { command.aggregateSource(it)?.row },
                readClaim = { command.claim(it) },
                sourceIds = sourceIds,
                lineIds = lineIds,
                serialIds = serialIds,
                serialCodes = serialCodes,
                skuLots = skuLots,
                firstEntrySkuIds = firstEntrySkuIds,
                excludedBatch = excludedBatch,
                historicalRule = historicalRule,
            )
        ) {
            found = batchId
        }
    }
    return found
}

private suspend fun batchHasPostedChunkForSku(
    batch: LocalBulkOpeningBatchV1,
    skuId: DomainId,
    readClaim: suspend (ClaimKey) -> DomainId?,
): Boolean {
    for (chunk in batch.chunks) {
        if (chunk.slices.any { it.skuId == skuId } &&
            readClaim(LocalStockStoreProfile.documentClaim(chunk.chunkReceiptId)) != null
        ) {
            return true
        }
    }
    return false
}

private suspend fun batchHasSliceConflict(
    scope: BranchScope,
    batchId: DomainId,
    readAggregate: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
    sourceIds: Set<DomainId>,
    lineIds: Set<DomainId>,
    serialIds: Set<DomainId>,
    serialCodes: Set<String>,
    skuLots: Set<Pair<DomainId, DomainId>>,
    firstEntrySkuIds: Set<DomainId>,
    excludedBatch: LocalBulkOpeningBatchV1?,
    historicalRule: BulkOpeningHistoricalConflictRule,
): Boolean {
    val row = readAggregate(LocalBulkOpeningCodec.key(batchId))
        ?: throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
    check(row.schema == LocalBulkOpeningCodec.SCHEMA && row.digest == sha256(row.payload.copyBytes()))
    val record = LocalBulkOpeningCodec.decodeRecord(row.payload)
    check(record.scope == scope && record.batch.batchId == batchId && record.batch.revision == row.revision)
    val batch = record.batch
    val committedChunkIndices = batch.committedChunks.map { it.chunkIndex }.toSet()
    var hasIdentityCandidate = false
    var hasLotCandidate = false
    val matchedSkus = mutableSetOf<DomainId>()
    for (chunk in batch.chunks) {
        val uncommitted = chunk.chunkIndex !in committedChunkIndices
        for (slice in chunk.slices) {
            if (!hasIdentityCandidate) {
                if (slice.sourceId in sourceIds) {
                    hasIdentityCandidate = true
                } else if (lineIds.isNotEmpty() &&
                    productionStockEventId("opening-batch-line", "${batch.batchId.value}/${chunk.chunkIndex}/${slice.sourceId.value}") in lineIds
                ) {
                    hasIdentityCandidate = true
                } else if (slice.serialId != null && slice.serialId in serialIds) {
                    hasIdentityCandidate = true
                } else if (slice.serialCode != null && slice.serialCode in serialCodes) {
                    hasIdentityCandidate = true
                }
            }
            if (uncommitted && slice.lotId != null && (slice.skuId to slice.lotId) in skuLots) {
                hasLotCandidate = true
            }
            if (slice.skuId in firstEntrySkuIds) {
                matchedSkus += slice.skuId
            }
        }
    }
    if (!hasIdentityCandidate && !hasLotCandidate && matchedSkus.isEmpty()) return false

    val chunkPosted = BooleanArray(batch.chunks.size)
    val batchPostedSkus = mutableSetOf<DomainId>()
    for ((idx, chunk) in batch.chunks.withIndex()) {
        val posted = readClaim(LocalStockStoreProfile.documentClaim(chunk.chunkReceiptId)) != null
        chunkPosted[idx] = posted
        if (posted) {
            for (slice in chunk.slices) batchPostedSkus += slice.skuId
        }
    }
    val itemClaimCache = mutableMapOf<DomainId, Boolean>()
    suspend fun hasItemClaim(skuId: DomainId): Boolean =
        itemClaimCache.getOrPut(skuId) { readClaim(LocalStockStoreProfile.itemClaim(skuId)) != null }
    // Chunks post atomically and sequentially (0..N-1). If any unposted chunk contains a SKU
    // already established by a different basis (itemClaim present and never posted by this batch),
    // that chunk and every later chunk in this batch are permanently superseded and unpostable.
    // Under CURRENT (#565+), unreachable superseded chunks release never-posted identity, lot, and
    // first-entry reservations; historical replay rules reproduce the exact PR #564 / #563 / #561 checks.
    var firstSupersededChunkIdx = Int.MAX_VALUE
    for ((idx, chunk) in batch.chunks.withIndex()) {
        if (chunkPosted[idx]) continue
        for (slice in chunk.slices) {
            if (slice.skuId !in batchPostedSkus && hasItemClaim(slice.skuId)) {
                firstSupersededChunkIdx = idx
                break
            }
        }
        if (firstSupersededChunkIdx != Int.MAX_VALUE) break
    }
    val includeSupersededIdentity = historicalRule != BulkOpeningHistoricalConflictRule.CURRENT
    if (hasIdentityCandidate) {
        for ((idx, chunk) in batch.chunks.withIndex()) {
            if (!includeSupersededIdentity && !chunkPosted[idx] && idx >= firstSupersededChunkIdx) continue
            for (slice in chunk.slices) {
                if (slice.sourceId in sourceIds) return true
                if (lineIds.isNotEmpty()) {
                    val plannedLineId = productionStockEventId("opening-batch-line", "${batch.batchId.value}/${chunk.chunkIndex}/${slice.sourceId.value}")
                    if (plannedLineId in lineIds) return true
                }
                if (slice.serialId != null && slice.serialId in serialIds) return true
                if (slice.serialCode != null && slice.serialCode in serialCodes) return true
            }
        }
    }
    if (hasLotCandidate) {
        for ((idx, chunk) in batch.chunks.withIndex()) {
            if (chunk.chunkIndex in committedChunkIndices ||
                (!includeSupersededIdentity && idx >= firstSupersededChunkIdx)
            ) continue
            for (slice in chunk.slices) {
                if (slice.lotId != null && (slice.skuId to slice.lotId) in skuLots) return true
            }
        }
    }
    when (historicalRule) {
        BulkOpeningHistoricalConflictRule.CURRENT,
        BulkOpeningHistoricalConflictRule.HISTORICAL_PR564 -> {
            for (skuId in matchedSkus) {
                val otherHasPosted = skuId in batchPostedSkus
                val otherHasViableUnposted = batch.chunks.withIndex().any { (idx, chunk) ->
                    !chunkPosted[idx] && idx < firstSupersededChunkIdx && chunk.slices.any { it.skuId == skuId }
                }
                if (excludedBatch == null) {
                    if (otherHasViableUnposted) return true
                } else {
                    if (otherHasPosted) return true
                    if (otherHasViableUnposted && !hasItemClaim(skuId)) {
                        val selfHasPosted = batchHasPostedChunkForSku(excludedBatch, skuId, readClaim)
                        if (!selfHasPosted) {
                            val otherAt = batch.plannedAt.value.toEpochMilliseconds()
                            val selfAt = excludedBatch.plannedAt.value.toEpochMilliseconds()
                            if (otherAt < selfAt || (otherAt == selfAt && batch.batchId.value < excludedBatch.batchId.value)) {
                                return true
                            }
                        }
                    }
                }
            }
        }
        BulkOpeningHistoricalConflictRule.HISTORICAL_PR563 -> {
            for (skuId in matchedSkus) {
                val otherHasPosted = skuId in batchPostedSkus
                val otherHasUnposted = batch.chunks.withIndex().any { (idx, chunk) ->
                    !chunkPosted[idx] && chunk.slices.any { it.skuId == skuId }
                }
                if (excludedBatch == null) {
                    if (otherHasUnposted && (otherHasPosted || !hasItemClaim(skuId))) return true
                } else {
                    if (otherHasPosted) return true
                    if (otherHasUnposted && !hasItemClaim(skuId)) {
                        val selfHasPosted = batchHasPostedChunkForSku(excludedBatch, skuId, readClaim)
                        if (!selfHasPosted) {
                            val otherAt = batch.plannedAt.value.toEpochMilliseconds()
                            val selfAt = excludedBatch.plannedAt.value.toEpochMilliseconds()
                            if (otherAt < selfAt || (otherAt == selfAt && batch.batchId.value < excludedBatch.batchId.value)) {
                                return true
                            }
                        }
                    }
                }
            }
        }
        BulkOpeningHistoricalConflictRule.HISTORICAL_PR561 -> {
            for (skuId in matchedSkus) {
                val firstIdx = batch.chunks.indexOfFirst { chunk -> chunk.slices.any { it.skuId == skuId } }
                if (firstIdx >= 0 && !chunkPosted[firstIdx]) return true
            }
        }
    }
    return false
}

private enum class PlanBatchValidationProfile {
    /** Historical #555 profile: pre-#556 validation, no chunk receipt reservation claims. */
    HISTORICAL_PRE_556,
    /** Historical #556 profile: #556 expiry/serial/size checks, no chunk receipt reservation claims or serial-qty-1 check. */
    HISTORICAL_556,
    /** Historical #557 profile: #557 receipt reservation + serial-qty-1 checks, before #558 unpriced-arrival conflict checks. */
    HISTORICAL_557,
    /** Historical #560 profile: #558/#560 unpriced-arrival + slice conflict checks, before #561 unposted-count document & planned first-entry checks. */
    HISTORICAL_560,
    /** Current #561+ profile: full validation + chunk receipt reservation claims + occupied stock, count document, arrival & planned first-entry checks. */
    CURRENT,
}

private fun PlanBatchValidationProfile.includesReceiptReservationClaims(): Boolean =
    this == PlanBatchValidationProfile.HISTORICAL_557 ||
        this == PlanBatchValidationProfile.HISTORICAL_560 ||
        this == PlanBatchValidationProfile.CURRENT

private fun PlanBatchValidationProfile.includesArrivalAndSliceConflicts(): Boolean =
    this == PlanBatchValidationProfile.HISTORICAL_560 || this == PlanBatchValidationProfile.CURRENT

private fun bulkOpeningSerialUnitScaled(scale: Int): Long? = when (scale) {
    0 -> 1L
    1 -> 10L
    2 -> 100L
    3 -> 1_000L
    4 -> 10_000L
    5 -> 100_000L
    6 -> 1_000_000L
    else -> null
}

private fun isValidBulkOpeningSerialCode(code: String): Boolean =
    code.isNotEmpty() &&
        code.length <= 128 &&
        code.encodeToByteArray(throwOnInvalidSequence = true).size <= 256 &&
        code == code.trim() &&
        code.none { it.code < 32 || it.code == 127 }

private data class BulkOpeningPlanSourcesV1(
    val stockActivated: Boolean,
    val existing: BulkOpeningBatchRowV1?,
    val basisBatchOwner: DomainId?,
    val basisRevision: Revision?,
    val basis: LocalReceivingApprovalV1?,
    val skus: Map<DomainId, LocalSignedSkuV1?>,
    val warehouses: Map<DomainId, LocalWarehouseV1?>,
    val existingStockSkus: Set<DomainId>,
    val usedAllowances: Set<DomainId>,
    val occupiedChunkReceiptIds: Set<DomainId> = emptySet(),
    val occupiedSliceSourceIds: Set<DomainId> = emptySet(),
    val occupiedSerialIds: Set<DomainId> = emptySet(),
    val occupiedSerialCodes: Set<String> = emptySet(),
    val arrivalConflictingSliceSourceIds: Set<DomainId> = emptySet(),
)

private suspend fun loadPlanSources(
    scope: BranchScope,
    request: LocalBulkOpeningRequestV1.PlanBatch,
    isActivated: suspend () -> Boolean,
    readAggregate: suspend (AggregateKey) -> StoredAggregate?,
    readClaim: suspend (ClaimKey) -> DomainId?,
    hasStockItem: suspend (DomainId) -> Boolean,
    hasAllowanceUsage: suspend (DomainId) -> Boolean,
    checkReceiptReservations: Boolean = true,
    checkUnpricedArrivalConflicts: Boolean = true,
    checkCountAndFirstEntryConflicts: Boolean = true,
    isLegacyReceiptOccupied: suspend (DomainId) -> Boolean = { false },
    hasArrivalConflict: suspend (LocalBulkOpeningSliceInputV1, DomainId?) -> Boolean = { _, _ -> false },
    hasPlannedFirstEntryConflict: suspend (DomainId) -> Boolean = { false },
): BulkOpeningPlanSourcesV1 {
    val activated = isActivated()
    val existing = readBulkOpeningBatchFrom(scope, request.batchId, readAggregate, readClaim)
    val basisBatchOwner = readClaim(LocalBulkOpeningCodec.basisClaim(request.basisId))
    val basisRow = readAggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.BASIS, request.basisId))
    val basisRecord = basisRow?.let {
        check(it.digest == sha256(it.payload.copyBytes()))
        decodeRecord(scope, it)
    }
    val basisRevision = basisRecord?.revision
    val basis = (basisRecord?.body as? ConfigurationBody.Basis)?.value
    val allSkuIds = (request.slices.map { it.skuId } + basis?.lines.orEmpty().map { it.skuId }).distinct()
    val skus = allSkuIds.associateWith { skuId ->
        readAggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, skuId))?.let { row ->
            check(row.digest == sha256(row.payload.copyBytes()))
            (decodeRecord(scope, row).body as? ConfigurationBody.Sku)?.value
        }
    }
    val allWarehouseIds = (request.slices.map { it.warehouseId } + basis?.lines.orEmpty().map { it.warehouseId }).distinct()
    val warehouses = allWarehouseIds.associateWith { whId ->
        readAggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.WAREHOUSE, whId))?.let { row ->
            check(row.digest == sha256(row.payload.copyBytes()))
            (decodeRecord(scope, row).body as? ConfigurationBody.Warehouse)?.value
        }
    }
    val existingStockSkus = buildSet {
        if (activated) {
            for (skuId in request.slices.map { it.skuId }.distinct()) {
                if (hasStockItem(skuId) || (checkCountAndFirstEntryConflicts && hasPlannedFirstEntryConflict(skuId))) {
                    add(skuId)
                }
            }
        }
    }
    val usedAllowances = buildSet {
        if (activated && basis != null) {
            for (line in basis.lines) {
                if (hasAllowanceUsage(line.allocationId)) add(line.allocationId)
            }
        }
    }
    val occupiedChunkReceiptIds = buildSet {
        if (checkReceiptReservations && activated && request.slices.isNotEmpty()) {
            val chunkCount = (request.slices.size + ResumableBulkOpeningPlanner.MAX_POSITIVE_SLICES_PER_CHUNK - 1) /
                ResumableBulkOpeningPlanner.MAX_POSITIVE_SLICES_PER_CHUNK
            for (chunkIndex in 0 until chunkCount) {
                val receiptId = localBulkOpeningChunkReceiptId(request.batchId, chunkIndex)
                if (readClaim(LocalStockStoreProfile.documentClaim(receiptId)) != null ||
                    readClaim(LocalStockStoreProfile.bulkOpeningReceiptClaim(receiptId)) != null ||
                    readAggregate(AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, receiptId)) != null ||
                    (checkUnpricedArrivalConflicts && isLegacyReceiptOccupied(receiptId))
                ) {
                    add(receiptId)
                }
            }
        }
    }
    val occupiedSliceSourceIds = buildSet {
        if (checkReceiptReservations && activated) {
            for (sourceId in request.slices.map { it.sourceId }.distinct()) {
                if (readClaim(LocalStockStoreProfile.receiptLineClaim(sourceId)) != null ||
                    readClaim(LocalStockStoreProfile.sourceClaim(sourceId)) != null ||
                    (checkCountAndFirstEntryConflicts && readClaim(LocalStockStoreProfile.documentClaim(sourceId)) != null)
                ) {
                    add(sourceId)
                }
            }
        }
    }
    val occupiedSerialIds = buildSet {
        if (checkReceiptReservations && activated) {
            for (serialId in request.slices.mapNotNull { it.serialId }.distinct()) {
                if (readClaim(LocalStockStoreProfile.serialClaim(serialId)) != null) {
                    add(serialId)
                }
            }
        }
    }
    val occupiedSerialCodes = buildSet {
        if (checkReceiptReservations && activated) {
            for (code in request.slices.mapNotNull { it.serialCode }.distinct()) {
                if (isValidBulkOpeningSerialCode(code) &&
                    readClaim(LocalStockStoreProfile.serialCodeClaim(code)) != null
                ) {
                    add(code)
                }
            }
        }
    }
    val arrivalConflictingSliceSourceIds = buildSet {
        if (checkUnpricedArrivalConflicts && activated) {
            val chunkIndexBySource = request.slices
                .sortedWith(compareBy({ it.allocationId.value }, { it.sourceId.value }))
                .mapIndexed { idx, slice -> slice.sourceId to (idx / ResumableBulkOpeningPlanner.MAX_POSITIVE_SLICES_PER_CHUNK) }
                .toMap()
            for (slice in request.slices) {
                val lineId = chunkIndexBySource[slice.sourceId]?.let { chunkIdx ->
                    productionStockEventId("opening-batch-line", "${request.batchId.value}/$chunkIdx/${slice.sourceId.value}")
                }
                if (hasArrivalConflict(slice, lineId)) {
                    add(slice.sourceId)
                }
            }
        }
    }
    return BulkOpeningPlanSourcesV1(
        stockActivated = activated,
        existing = existing,
        basisBatchOwner = basisBatchOwner,
        basisRevision = basisRevision,
        basis = basis,
        skus = skus,
        warehouses = warehouses,
        existingStockSkus = existingStockSkus,
        usedAllowances = usedAllowances,
        occupiedChunkReceiptIds = occupiedChunkReceiptIds,
        occupiedSliceSourceIds = occupiedSliceSourceIds,
        occupiedSerialIds = occupiedSerialIds,
        occupiedSerialCodes = occupiedSerialCodes,
        arrivalConflictingSliceSourceIds = arrivalConflictingSliceSourceIds,
    )
}

private fun evaluatePlanBatchOutcome(
    scope: BranchScope,
    actorId: DomainId,
    request: LocalBulkOpeningRequestV1.PlanBatch,
    sources: BulkOpeningPlanSourcesV1,
    recordedAt: UtcInstant,
    profile: PlanBatchValidationProfile = PlanBatchValidationProfile.CURRENT,
): ProposedOutcome {
    fun refuse(reason: LocalBulkOpeningRefusalV1, detail: String? = null): ProposedOutcome.Reject =
        ProposedOutcome.Reject(
            LocalBulkOpeningCodec.REFUSED_CODE,
            LocalBulkOpeningCodec.encodeResult(LocalBulkOpeningResultV1.Refused(request.batchId, reason, detail)),
        )
    if (!sources.stockActivated) return refuse(LocalBulkOpeningRefusalV1.STOCK_NOT_ACTIVATED)
    if (sources.existing != null || sources.basisBatchOwner != null) return refuse(LocalBulkOpeningRefusalV1.ALREADY_EXISTS)
    val basisRevision = sources.basisRevision
    val basis = sources.basis
    if (basisRevision == null || basis == null || basis.kind != LocalBasisKindV1.OPENING || basis.supplierId != null) {
        return refuse(LocalBulkOpeningRefusalV1.BASIS_REQUIRED)
    }
    if (basisRevision != request.expectedBasisRevision) {
        return refuse(LocalBulkOpeningRefusalV1.STALE_REVISION)
    }
    if (recordedAt < basis.validFrom || (basis.validUntil != null && recordedAt >= basis.validUntil)) {
        return refuse(LocalBulkOpeningRefusalV1.BASIS_EXPIRED)
    }
    if (sources.usedAllowances.isNotEmpty()) {
        return refuse(LocalBulkOpeningRefusalV1.ALLOWANCE_ALREADY_USED, "Opening basis already has committed stock allowances")
    }
    val allocationById = basis.lines.associateBy { it.allocationId }
    for (slice in request.slices) {
        val sku = sources.skus[slice.skuId]?.definition
        if (sku == null || !sku.active || sku.tracking == LocalTrackingV1.NONE) {
            return refuse(LocalBulkOpeningRefusalV1.SKU_REQUIRED, "SKU ${slice.skuId.value} is unavailable")
        }
        if (slice.quantity.unitId != sku.baseUnitId || slice.quantity.scale != sku.quantityScale) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Quantity unit/scale does not match SKU ${slice.skuId.value}")
        }
        val wh = sources.warehouses[slice.warehouseId]
        if (wh == null || !wh.active) {
            return refuse(LocalBulkOpeningRefusalV1.WAREHOUSE_REQUIRED, "Warehouse ${slice.warehouseId.value} is unavailable")
        }
        if (sku.tracking == LocalTrackingV1.LOT && slice.lotId == null) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Lot ID required for lot-tracked SKU ${slice.skuId.value}")
        }
        if (sku.tracking == LocalTrackingV1.SERIAL && (slice.serialId == null || slice.serialCode == null)) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Serial ID and code required for serial-tracked SKU ${slice.skuId.value}")
        }
        if (sku.tracking != LocalTrackingV1.SERIAL && (slice.serialId != null || slice.serialCode != null)) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Serial identity not allowed for non-serial SKU ${slice.skuId.value}")
        }
        if (sku.requiresExpiry && slice.expiresAt == null) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Expiry date required for SKU ${slice.skuId.value}")
        }
        if (profile != PlanBatchValidationProfile.HISTORICAL_PRE_556 &&
            slice.disposition == LocalReceiptDisposition.RELEASED &&
            slice.expiresAt != null &&
            slice.expiresAt <= recordedAt
        ) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Released slice for SKU ${slice.skuId.value} is already expired")
        }
        val alloc = allocationById[slice.allocationId]
        if (alloc != null && alloc.inspectionRequired && slice.disposition != LocalReceiptDisposition.QUARANTINE) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Allocation ${slice.allocationId.value} requires quarantine inspection")
        }
        if (profile.includesReceiptReservationClaims()) {
            if (sku.requiresExpiry && slice.lotId == null) {
                return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Lot ID required for expiry-tracked SKU ${slice.skuId.value}")
            }
            if (slice.expiresAt != null && slice.expiresAt.value.toEpochMilliseconds() < 0L) {
                return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Expiry date cannot precede Unix epoch for SKU ${slice.skuId.value}")
            }
            if (sku.tracking == LocalTrackingV1.SERIAL) {
                val oneBaseUnit = bulkOpeningSerialUnitScaled(slice.quantity.scale)
                if (oneBaseUnit == null || slice.quantity.scaled != oneBaseUnit) {
                    return refuse(
                        LocalBulkOpeningRefusalV1.PLANNING_REJECTED,
                        "Serialized opening slice for SKU ${slice.skuId.value} must have quantity equal to 1 base unit",
                    )
                }
                val code = slice.serialCode
                if (code == null || !isValidBulkOpeningSerialCode(code)) {
                    return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Invalid serial code for SKU ${slice.skuId.value}")
                }
            }
            if (slice.sourceId in sources.occupiedSliceSourceIds) {
                return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Slice source ${slice.sourceId.value} is already used")
            }
            if (slice.serialId != null && slice.serialId in sources.occupiedSerialIds) {
                return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Serial ID ${slice.serialId.value} is already used")
            }
            if (slice.serialCode != null && slice.serialCode in sources.occupiedSerialCodes) {
                return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Serial code is already used")
            }
        }
        if (profile.includesArrivalAndSliceConflicts() &&
            slice.sourceId in sources.arrivalConflictingSliceSourceIds
        ) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Slice identity ${slice.sourceId.value} conflicts with unpriced arrival custody")
        }
    }
    if (profile != PlanBatchValidationProfile.HISTORICAL_PRE_556) {
        for ((skuLot, group) in request.slices.groupBy { it.skuId to it.lotId }) {
            if (group.map { it.expiresAt }.distinct().size > 1) {
                return refuse(
                    LocalBulkOpeningRefusalV1.PLANNING_REJECTED,
                    "Conflicting expiry dates for SKU ${skuLot.first.value} lot ${skuLot.second?.value ?: "none"}",
                )
            }
        }
        val serialIds = request.slices.mapNotNull { it.serialId }
        if (serialIds.size != serialIds.distinct().size) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Duplicate serial ID across bulk opening plan")
        }
        val serialCodes = request.slices.mapNotNull { it.serialCode }
        if (serialCodes.size != serialCodes.distinct().size) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Duplicate serial code across bulk opening plan")
        }
    }
    val ceilings = basis.lines.map { line ->
        OpeningAllocationCeiling(
            allocationId = line.allocationId,
            skuId = line.skuId,
            warehouseId = line.warehouseId,
            maximumBaseQuantity = line.maximumBaseQuantity,
            maximumOwnedValue = line.maximumOwnedValue,
            inspectionRequired = line.inspectionRequired,
        )
    }
    val planResult = ResumableBulkOpeningPlanner.plan(
        batchId = request.batchId,
        scope = InventoryScope(scope.companyId, scope.branchId),
        basisId = request.basisId,
        basisRevision = request.expectedBasisRevision,
        ceilings = ceilings,
        positiveSlices = request.slices.map { it.toCountedSlice() },
        explicitZeroAllocations = request.explicitZeroAllocations.toSet(),
        existingStockSkuIds = sources.existingStockSkus,
        resumeExistingBatch = false,
    )
    val plan = when (planResult) {
        is BulkOpeningPlanResult.Rejected -> {
            val mapped = if (planResult.reason == BulkOpeningFailure.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY) {
                LocalBulkOpeningRefusalV1.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY
            } else {
                LocalBulkOpeningRefusalV1.PLANNING_REJECTED
            }
            return refuse(mapped, "${planResult.reason.name}: ${planResult.detail}")
        }
        is BulkOpeningPlanResult.Planned -> planResult.plan
    }
    val checkpoint = ResumableBulkOpeningPlanner.initialCheckpoint(plan)
    val inputBySource = request.slices.associateBy { it.sourceId }
    val chunks = plan.chunks.map { chunk ->
        LocalBulkOpeningChunkV1(
            chunkIndex = chunk.chunkIndex,
            chunkReceiptId = localBulkOpeningChunkReceiptId(request.batchId, chunk.chunkIndex),
            chunkDigest = chunk.chunkDigest,
            chunkTotalValue = chunk.chunkTotalValue,
            slices = chunk.slices.map { counted ->
                val raw = inputBySource.getValue(counted.sourceId)
                LocalBulkOpeningSliceViewV1(
                    sourceId = counted.sourceId,
                    allocationId = counted.allocationId,
                    skuId = counted.skuId,
                    warehouseId = counted.warehouseId,
                    quantity = counted.quantity,
                    ownedValue = counted.ownedValue,
                    lotId = counted.lotId,
                    expiresAt = raw.expiresAt,
                    serialId = counted.serialId,
                    serialCode = raw.serialCode,
                    disposition = raw.disposition,
                )
            },
        )
    }
    if (profile.includesReceiptReservationClaims() &&
        chunks.any { it.chunkReceiptId in sources.occupiedChunkReceiptIds }
    ) {
        return refuse(LocalBulkOpeningRefusalV1.ALREADY_EXISTS, "Planned chunk receipt ID is already occupied")
    }
    val batch = LocalBulkOpeningBatchV1(
        batchId = request.batchId,
        revision = Revision(1),
        basisId = request.basisId,
        basisRevision = request.expectedBasisRevision,
        reasonCode = request.reasonCode,
        planDigest = plan.planDigest,
        totalPositiveSlices = plan.totalPositiveSlices,
        totalOwnedValue = plan.totalOwnedValue,
        explicitZeroAllocations = plan.explicitZeroAllocations.sortedBy { it.value },
        chunks = chunks,
        committedChunks = emptyList(),
        status = if (checkpoint.isComplete) LocalBulkOpeningBatchStatusV1.COMPLETED else LocalBulkOpeningBatchStatusV1.IN_PROGRESS,
        plannedByActorId = actorId,
        plannedAt = recordedAt,
        updatedAt = recordedAt,
    )
    val record = BulkOpeningStoredRecordV1(scope, batch)
    val recordPayload = try {
        LocalBulkOpeningCodec.encodeRecord(record)
    } catch (_: IllegalArgumentException) {
        return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Planned batch record exceeds storage size ceiling")
    }
    val resultPayload = try {
        LocalBulkOpeningCodec.encodeResult(LocalBulkOpeningResultV1.Recorded(batch))
    } catch (_: IllegalArgumentException) {
        return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Planned batch result exceeds storage size ceiling")
    }
    if (profile != PlanBatchValidationProfile.HISTORICAL_PRE_556) {
        val worstCaseCompletedBatch = batch.copy(
            revision = Revision(chunks.size.toLong() + 1L),
            committedChunks = chunks.map { chunk ->
                LocalBulkOpeningCommittedChunkV1(
                    chunkIndex = chunk.chunkIndex,
                    receiptId = chunk.chunkReceiptId,
                    operationId = OperationId("ffffffff-ffff-4fff-8fff-ffffffffffff"),
                    chunkDigest = chunk.chunkDigest,
                    committedSourceIds = chunk.slices.map { it.sourceId },
                    committedValue = chunk.chunkTotalValue,
                    committedAt = recordedAt,
                )
            },
            status = LocalBulkOpeningBatchStatusV1.COMPLETED,
        )
        try {
            LocalBulkOpeningCodec.encodeRecord(BulkOpeningStoredRecordV1(scope, worstCaseCompletedBatch))
            LocalBulkOpeningCodec.encodeResult(LocalBulkOpeningResultV1.Recorded(worstCaseCompletedBatch))
        } catch (_: IllegalArgumentException) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Completed bulk opening batch would exceed storage size ceiling")
        }
        val worstCaseSingleItemPageSize = LocalBulkOpeningCodec.encodedPageByteSize(
            LocalBulkOpeningPageV1(
                query = LocalBulkOpeningQueryV1(
                    basisId = batch.basisId,
                    after = batch.batchId,
                    limit = LocalBulkOpeningQueryV1.MAX_PAGE_SIZE,
                    includeCosts = true,
                ),
                items = listOf(worstCaseCompletedBatch),
                nextAfter = batch.batchId,
                nextChunkReceiptCommitted = true,
            ),
        )
        if (worstCaseSingleItemPageSize > LocalBulkOpeningCodec.MAX_OUTPUT_BYTES) {
            return refuse(LocalBulkOpeningRefusalV1.PLANNING_REJECTED, "Planned batch exceeds readable page size ceiling")
        }
    }
    val change = AggregateChange(
        key = LocalBulkOpeningCodec.key(request.batchId),
        expectedRevision = null,
        schema = LocalBulkOpeningCodec.SCHEMA,
        payload = recordPayload,
    )
    val claims = buildList {
        add(ClaimChange.Acquire(LocalBulkOpeningCodec.idClaim(request.batchId), request.batchId))
        add(ClaimChange.Acquire(LocalBulkOpeningCodec.basisClaim(request.basisId), request.batchId))
        if (profile.includesReceiptReservationClaims()) {
            for (chunk in chunks) {
                add(
                    ClaimChange.Acquire(
                        LocalStockStoreProfile.bulkOpeningReceiptClaim(chunk.chunkReceiptId),
                        request.batchId,
                    ),
                )
            }
        }
        for (chunk in chunks.drop(1)) {
            add(
                ClaimChange.Acquire(
                    LocalStockStoreProfile.bulkOpeningContinuationClaim(chunk.chunkReceiptId, request.basisId),
                    request.batchId,
                ),
            )
        }
    }
    return ProposedOutcome.Apply(
        resultPayload,
        listOf(change),
        claims,
    )
}

private fun evaluateRecordChunkOutcome(
    scope: BranchScope,
    request: LocalBulkOpeningRequestV1.RecordChunkCommitted,
    existing: BulkOpeningBatchRowV1?,
    receipt: LocalStockOpeningReceiptSnapshotV1?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalBulkOpeningRefusalV1, detail: String? = null): ProposedOutcome.Reject =
        ProposedOutcome.Reject(
            LocalBulkOpeningCodec.REFUSED_CODE,
            LocalBulkOpeningCodec.encodeResult(LocalBulkOpeningResultV1.Refused(request.batchId, reason, detail)),
        )
    if (existing == null) return refuse(LocalBulkOpeningRefusalV1.NOT_FOUND)
    if (existing.row.revision != request.expectedRevision) return refuse(LocalBulkOpeningRefusalV1.STALE_REVISION)
    val current = existing.record.batch
    val plan = current.toDomainPlan(scope)
    val checkpoint = current.toDomainCheckpoint(scope)
    val nextReady = when (val resume = ResumableBulkOpeningPlanner.nextChunkToCommit(plan, checkpoint)) {
        is BulkOpeningResumeResult.AlreadyComplete -> return refuse(LocalBulkOpeningRefusalV1.ALREADY_COMPLETE)
        is BulkOpeningResumeResult.Rejected -> return refuse(LocalBulkOpeningRefusalV1.CHUNK_OUT_OF_ORDER, resume.detail)
        is BulkOpeningResumeResult.NextChunkReady -> resume.chunk
    }
    if (request.chunkIndex != nextReady.chunkIndex) {
        return refuse(LocalBulkOpeningRefusalV1.CHUNK_OUT_OF_ORDER, "Expected chunk ${nextReady.chunkIndex}, got ${request.chunkIndex}")
    }
    val expectedChunkView = current.chunks[nextReady.chunkIndex]
    if (request.receiptId != expectedChunkView.chunkReceiptId) {
        return refuse(LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED, "Receipt ID does not match deterministic chunk receipt ID")
    }
    if (receipt == null ||
        receipt.receiptId != request.receiptId ||
        receipt.basisKind != LocalStockBasisKind.OPENING ||
        receipt.basisId != current.basisId ||
        receipt.basisRevision != current.basisRevision ||
        receipt.lines.size != expectedChunkView.slices.size
    ) {
        return refuse(LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED, "Persisted OPENING receipt missing or mismatched")
    }
    val receiptLinesBySource = receipt.lines.associateBy { it.sourceId }
    if (receiptLinesBySource.size != expectedChunkView.slices.size) {
        return refuse(LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED, "Duplicate receipt source IDs")
    }
    var verifiedMinor = 0L
    for (slice in expectedChunkView.slices) {
        val actual = receiptLinesBySource[slice.sourceId]
            ?: return refuse(LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED, "Missing committed slice ${slice.sourceId.value}")
        val expectedVal = checkNotNull(slice.ownedValue)
        if (actual.allocationId != slice.allocationId ||
            actual.skuId != slice.skuId ||
            actual.warehouseId != slice.warehouseId ||
            actual.baseQuantity != slice.quantity ||
            actual.originalValue != expectedVal ||
            actual.lotId != slice.lotId ||
            actual.expiresAt != slice.expiresAt ||
            actual.serialId != slice.serialId ||
            actual.serialCode != slice.serialCode ||
            actual.disposition != slice.disposition
        ) {
            return refuse(LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED, "Receipt slice mismatch on ${slice.sourceId.value}")
        }
        verifiedMinor = checkedAddNonNegative(verifiedMinor, expectedVal.minor)
            ?: return refuse(LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED, "Receipt total value overflow")
    }
    val chunkCurrency = expectedChunkView.slices.firstOrNull()?.ownedValue?.currency ?: nextReady.chunkTotalValue.currency
    val committedValue = Money(chunkCurrency, verifiedMinor)
    if (committedValue != nextReady.chunkTotalValue) {
        return refuse(LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED, "Receipt total value mismatch")
    }
    val domainRecord = CommittedOpeningChunkRecord(
        chunkIndex = nextReady.chunkIndex,
        receiptId = receipt.receiptId,
        operationId = receipt.producerOperationId,
        chunkDigest = nextReady.chunkDigest,
        committedSourceIds = nextReady.slices.map { it.sourceId },
        committedValue = committedValue,
        committedAt = receipt.receivedAt,
    )
    val nextCheckpoint = ResumableBulkOpeningPlanner.recordChunkCommitted(plan, checkpoint, domainRecord)
    val persistedEntry = LocalBulkOpeningCommittedChunkV1(
        chunkIndex = domainRecord.chunkIndex,
        receiptId = domainRecord.receiptId,
        operationId = domainRecord.operationId,
        chunkDigest = domainRecord.chunkDigest,
        committedSourceIds = domainRecord.committedSourceIds,
        committedValue = domainRecord.committedValue,
        committedAt = domainRecord.committedAt,
    )
    if (existing.row.revision.value == Long.MAX_VALUE) {
        return refuse(LocalBulkOpeningRefusalV1.CAPACITY_REQUIRED, "Bulk opening batch revision capacity exhausted")
    }
    val updated = current.copy(
        revision = existing.row.revision.next(),
        committedChunks = current.committedChunks + persistedEntry,
        status = if (nextCheckpoint.isComplete) LocalBulkOpeningBatchStatusV1.COMPLETED else LocalBulkOpeningBatchStatusV1.IN_PROGRESS,
        updatedAt = recordedAt,
    )
    val recordPayload = LocalBulkOpeningCodec.boundedEncodeRecord(BulkOpeningStoredRecordV1(scope, updated))
        ?: return refuse(LocalBulkOpeningRefusalV1.CAPACITY_REQUIRED, "Recorded bulk opening batch exceeds storage size ceiling")
    val resultPayload = LocalBulkOpeningCodec.boundedEncodeResult(LocalBulkOpeningResultV1.Recorded(updated))
        ?: return refuse(LocalBulkOpeningRefusalV1.CAPACITY_REQUIRED, "Recorded bulk opening result exceeds storage size ceiling")
    val change = AggregateChange(
        key = LocalBulkOpeningCodec.key(request.batchId),
        expectedRevision = existing.row.revision,
        schema = LocalBulkOpeningCodec.SCHEMA,
        payload = recordPayload,
    )
    return ProposedOutcome.Apply(
        resultPayload,
        listOf(change),
        emptyList(),
    )
}

public class LocalBulkOpeningServices(
    stock: LocalStockRepository,
) {
    public val commands: List<MasterCommandHandler> = listOf(LocalBulkOpeningCommandHandler(stock))
    public val reads: List<MasterReadHandler> = listOf(LocalBulkOpeningReadHandler(stock))
    public val history: RuntimeHistoryBusinessProducer = LocalBulkOpeningHistoryProducer(stock)
}

public class LocalBulkOpeningCommandHandler(
    private val stock: LocalStockRepository,
) : MasterCommandHandler,
    LocalMasterRpcRetainedResultAccessProvider,
    MasterRetainedResultDisclosureProvider {
    override public val key: CommandKey = LocalBulkOpeningCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalBulkOpeningCodec.KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalBulkOpeningCodec.CLAIM_NAMESPACE)

    override public fun normalize(input: StoredBytes): StoredBytes = LocalBulkOpeningCodec.normalize(input)

    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    override public fun retainedResultDisclosureRequirements(
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalBulkOpeningCodec.decode(normalized)
        val base = bulkOpeningRequirement(context.scope, request, context.operationId, context.semanticDigest)
        return listOf(bulkOpeningCostRequirement(context.scope, base))
    }

    override public fun rpcRetainedResultRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(supportsRpcWorkflow(profile, normalized) && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalBulkOpeningCodec.decode(normalized)
        val base = bulkOpeningRequirement(context.scope, request, context.operationId, context.semanticDigest)
        return listOf(base, bulkOpeningCostRequirement(context.scope, base))
    }

    override public suspend fun prepare(
        normalized: StoredBytes,
        view: CommandReadView,
        context: CommandContext,
    ): PreparedMutation {
        check(context.scope == view.scope && context.key == key && normalize(normalized) == normalized &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalBulkOpeningCodec.decode(normalized)
        val req = bulkOpeningRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val costReq = bulkOpeningCostRequirement(context.scope, req)
        val resources = bulkOpeningResources(request, context.originalActorId)
        val planSources = if (request is LocalBulkOpeningRequestV1.PlanBatch) {
            val allSourceIds = request.slices.mapTo(HashSet(request.slices.size)) { it.sourceId }
            val allSerialIds = request.slices.mapNotNullTo(HashSet()) { it.serialId }
            val allSerialCodes = request.slices.mapNotNullTo(HashSet()) { it.serialCode }
            val allSkuIds = request.slices.mapTo(HashSet()) { it.skuId }
            val chunkCount = (request.slices.size + ResumableBulkOpeningPlanner.MAX_POSITIVE_SLICES_PER_CHUNK - 1) /
                ResumableBulkOpeningPlanner.MAX_POSITIVE_SLICES_PER_CHUNK
            val allChunkReceiptIds = (0 until chunkCount).mapTo(HashSet(chunkCount)) { chunkIndex ->
                localBulkOpeningChunkReceiptId(request.batchId, chunkIndex)
            }
            val chunkIndexBySource = request.slices
                .sortedWith(compareBy({ it.allocationId.value }, { it.sourceId.value }))
                .mapIndexed { idx, slice -> slice.sourceId to (idx / ResumableBulkOpeningPlanner.MAX_POSITIVE_SLICES_PER_CHUNK) }
                .toMap()
            val allLineIds = request.slices.mapNotNullTo(HashSet(request.slices.size)) { slice ->
                chunkIndexBySource[slice.sourceId]?.let { chunkIdx ->
                    productionStockEventId("opening-batch-line", "${request.batchId.value}/$chunkIdx/${slice.sourceId.value}")
                }
            }
            val conflictCache = scanBulkOpeningPlanConflicts(
                view = view,
                chunkReceiptIds = allChunkReceiptIds,
                sourceIds = allSourceIds,
                lineIds = allLineIds,
                serialIds = allSerialIds,
                serialCodes = allSerialCodes,
                firstEntrySkuIds = allSkuIds,
                excludeBatchId = request.batchId,
            )
            loadPlanSources(
                scope = context.scope,
                request = request,
                isActivated = { stock.isStockActivated(view) },
                readAggregate = { view.aggregate(it) },
                readClaim = { view.claim(it) },
                hasStockItem = { stock.hasStockItem(view, it) },
                hasAllowanceUsage = { allocId ->
                    val allowance = stock.purchaseAllowanceFacts(view, allocId)
                    allowance != null && (allowance.committedQuantity.scaled > 0L || allowance.committedOwnedValue.minor > 0L)
                },
                isLegacyReceiptOccupied = { receiptId ->
                    receiptId in conflictCache.legacyOccupiedReceiptIds
                },
                hasArrivalConflict = { slice, lineId ->
                    stock.hasUnpricedArrivalConflict(
                        view = view,
                        sourceId = slice.sourceId,
                        lineId = lineId,
                        skuId = slice.skuId,
                        lotId = slice.lotId,
                        serialId = slice.serialId,
                        serialCode = slice.serialCode,
                    ) ||
                        slice.sourceId in conflictCache.conflictingSourceIds ||
                        (lineId != null && lineId in conflictCache.conflictingLineIds) ||
                        (slice.serialId != null && slice.serialId in conflictCache.conflictingSerialIds) ||
                        (slice.serialCode != null && slice.serialCode in conflictCache.conflictingSerialCodes)
                },
                hasPlannedFirstEntryConflict = { skuId ->
                    skuId in conflictCache.conflictingFirstEntrySkuIds
                },
            )
        } else null
        val recordExisting = if (request is LocalBulkOpeningRequestV1.RecordChunkCommitted) {
            readBulkOpeningBatchFrom(context.scope, request.batchId, { view.aggregate(it) }, { view.claim(it) })
        } else null
        val recordReceipt = if (request is LocalBulkOpeningRequestV1.RecordChunkCommitted) {
            stock.openingReceiptSnapshot(view, request.receiptId)
        } else null
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val additionalRequirements: List<AuthorizationRequirement> = listOf(costReq)
            override val allowsActionApproval: Boolean = false
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(
                RecoveryResourceKind.STOCK,
                RecoveryResourceKind.PO_ALLOWANCE,
                RecoveryResourceKind.PURCHASE_CUSTODY,
                RecoveryResourceKind.AUTHORIZATION,
            )

            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return when (request) {
                    is LocalBulkOpeningRequestV1.PlanBatch -> evaluatePlanBatchOutcome(
                        context.scope, context.originalActorId, request, checkNotNull(planSources), recordedAt,
                    )
                    is LocalBulkOpeningRequestV1.RecordChunkCommitted -> evaluateRecordChunkOutcome(
                        context.scope, request, recordExisting, recordReceipt, recordedAt,
                    )
                }
            }
        }
    }
}

public class LocalBulkOpeningReadHandler(
    private val stock: LocalStockRepository,
) : MasterReadHandler {
    override public val key: ReadKey = LocalBulkOpeningCodec.QUERY

    override public fun normalize(input: StoredBytes): StoredBytes =
        LocalBulkOpeningCodec.encodeQuery(LocalBulkOpeningCodec.decodeQuery(input))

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
        val query = LocalBulkOpeningCodec.decodeQuery(normalized)
        val targetId = query.batchId ?: query.basisId ?: context.scope.branchId
        val required = buildList {
            add(
                AuthorizationRequirement(
                    Permission(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM),
                    context.scope,
                    ActionBinding(targetId, Revision(0), context.semanticDigest, null, "inventory.opening_batch.read"),
                ),
            )
            add(
                AuthorizationRequirement(
                    Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
                    context.scope,
                    ActionBinding(targetId, Revision(0), context.semanticDigest, null, "inventory.opening_batch.qty_read"),
                ),
            )
            if (query.includeCosts) {
                add(
                    AuthorizationRequirement(
                        Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM),
                        context.scope,
                        ActionBinding(targetId, Revision(0), context.semanticDigest, null, "inventory.opening_batch.cost_read"),
                    ),
                )
            }
        }
        suspend fun loadOne(batchId: DomainId): LocalBulkOpeningBatchV1? {
            val loaded = readBulkOpeningBatchFrom(context.scope, batchId, { view.aggregate(it) }, { view.claim(it) })
                ?: return null
            return if (query.includeCosts) loaded.record.batch else loaded.record.batch.withoutCosts()
        }
        val page = if (query.batchId != null) {
            val item = loadOne(query.batchId)
            val nextReceiptCommitted = if (item != null && item.status == LocalBulkOpeningBatchStatusV1.IN_PROGRESS) {
                val nextChunk = item.nextChunkOrNull()
                val snap = nextChunk?.let { stock.openingReceiptSnapshot(view, it.chunkReceiptId) }
                snap != null && snap.basisKind == LocalStockBasisKind.OPENING && snap.basisId == item.basisId
            } else false
            LocalBulkOpeningPageV1(query, listOfNotNull(item), null, nextChunkReceiptCommitted = nextReceiptCommitted)
        } else {
            val items = mutableListOf<LocalBulkOpeningBatchV1>()
            var cursor = query.after
            var nextAfter: DomainId? = null
            outer@ while (items.size < query.limit) {
                val keyPage = view.aggregateKeys(LocalBulkOpeningCodec.KIND, cursor, query.limit)
                if (keyPage.keys.isEmpty()) {
                    nextAfter = null
                    break
                }
                for (aggKey in keyPage.keys) {
                    val item = loadOne(aggKey.id) ?: error("Bulk opening batch aggregate vanished")
                    if (query.basisId != null && item.basisId != query.basisId) {
                        cursor = aggKey.id
                        continue
                    }
                    val candidateItems = items + item
                    val candidateSize = LocalBulkOpeningCodec.encodedPageByteSize(
                        LocalBulkOpeningPageV1(query, candidateItems, aggKey.id),
                    )
                    if (items.isNotEmpty() && candidateSize > LocalBulkOpeningCodec.MAX_OUTPUT_BYTES) {
                        nextAfter = items.last().batchId
                        break@outer
                    }
                    items += item
                    cursor = aggKey.id
                    if (items.size >= query.limit) {
                        nextAfter = if (aggKey != keyPage.keys.last() || keyPage.nextAfter != null) aggKey.id else null
                        break@outer
                    }
                }
                if (keyPage.nextAfter == null) {
                    nextAfter = null
                    break
                }
                cursor = keyPage.nextAfter
            }
            LocalBulkOpeningPageV1(query, items, nextAfter)
        }
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == required.size && authorizations.indices.all { i ->
                    authorizations[i].principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                        authorizations[i].isBoundTo(required[i], context.actorId)
                })
                return LocalBulkOpeningCodec.encodePage(page)
            }
        }
    }
}

public class LocalBulkOpeningHistoryProducer(
    private val stock: LocalStockRepository,
) : RuntimeHistoryBusinessProducer {
    override public val commands: Set<CommandKey> = setOf(LocalBulkOpeningCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (command.command != LocalBulkOpeningCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            retained.nativeOriginalProvenance != null
        ) return false
        val request = LocalBulkOpeningCodec.decode(command.normalized)
        check(LocalBulkOpeningCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest &&
            retained.scope == command.scope && retained.operationId == command.operationId && retained.command == command.command &&
            retained.originalActorId == command.actorId && retained.semanticDigest == command.semanticDigest &&
            retained.authenticationId == command.authenticationId && retained.policyRevision == command.policyRevision &&
            retained.normalized == command.normalized && retained.recordedAt == command.recordedAt)
        command.requireRequirement(bulkOpeningRequirement(command.scope, request, command.operationId, command.semanticDigest))
        val outcome = when (request) {
            is LocalBulkOpeningRequestV1.PlanBatch -> {
                suspend fun evaluateForProfile(
                    profile: PlanBatchValidationProfile,
                    historicalRule: BulkOpeningHistoricalConflictRule = BulkOpeningHistoricalConflictRule.CURRENT,
                ): ProposedOutcome {
                    val sources = loadPlanSources(
                        scope = command.scope,
                        request = request,
                        isActivated = { stock.isStockActivated(command) },
                        readAggregate = { command.aggregateSource(it)?.row },
                        readClaim = { command.claim(it) },
                        hasStockItem = { stock.hasStockItem(command, it) },
                        hasAllowanceUsage = { allocId ->
                            val allowance = stock.purchaseAllowanceFacts(command, allocId)
                            allowance != null && (allowance.committedQuantity.scaled > 0L || allowance.committedOwnedValue.minor > 0L)
                        },
                        checkReceiptReservations = profile.includesReceiptReservationClaims(),
                        checkUnpricedArrivalConflicts = profile.includesArrivalAndSliceConflicts(),
                        checkCountAndFirstEntryConflicts = profile == PlanBatchValidationProfile.CURRENT,
                        isLegacyReceiptOccupied = { receiptId ->
                            findLegacyBulkOpeningReceiptOwner(command, receiptId) != null
                        },
                        hasArrivalConflict = { slice, lineId ->
                            stock.hasUnpricedArrivalConflict(
                                command = command,
                                sourceId = slice.sourceId,
                                lineId = lineId,
                                skuId = slice.skuId,
                                lotId = slice.lotId,
                                serialId = slice.serialId,
                                serialCode = slice.serialCode,
                            ) || findBulkOpeningSliceConflictOwner(
                                command = command,
                                sourceIds = setOf(slice.sourceId),
                                lineIds = setOfNotNull(lineId),
                                serialIds = setOfNotNull(slice.serialId),
                                serialCodes = setOfNotNull(slice.serialCode),
                                excludeBatchId = request.batchId,
                                historicalRule = historicalRule,
                            ) != null
                        },
                        hasPlannedFirstEntryConflict = { skuId ->
                            findBulkOpeningSliceConflictOwner(
                                command = command,
                                firstEntrySkuIds = setOf(skuId),
                                excludeBatchId = request.batchId,
                                historicalRule = historicalRule,
                            ) != null
                        },
                    )
                    return evaluatePlanBatchOutcome(
                        scope = command.scope,
                        actorId = command.actorId,
                        request = request,
                        sources = sources,
                        recordedAt = command.recordedAt,
                        profile = profile,
                    )
                }
                if (retained.committed) {
                    val hasReceiptReservationClaims = retained.claimChanges.any {
                        it.key.namespace == LocalBulkOpeningCodec.CLAIM_NAMESPACE && it.key.key.startsWith("receipt/")
                    }
                    // #557+ commits with positive slices always acquire bulkOpeningReceiptClaim for every chunk.
                    // Pre-#557 (#555/#556) commits omit receipt-reservation claims and preserve exact #555 replay rules.
                    if (hasReceiptReservationClaims || request.slices.isEmpty()) {
                        val current = evaluateForProfile(PlanBatchValidationProfile.CURRENT)
                        if (current is ProposedOutcome.Apply) {
                            current
                        } else {
                            // Preserve cold-upgrade replay of genuine #557/#560 commits predating newer conflict checks.
                            val historical560 = evaluateForProfile(PlanBatchValidationProfile.HISTORICAL_560)
                            if (historical560 is ProposedOutcome.Apply) {
                                historical560
                            } else {
                                evaluateForProfile(PlanBatchValidationProfile.HISTORICAL_557)
                            }
                        }
                    } else {
                        evaluateForProfile(PlanBatchValidationProfile.HISTORICAL_PRE_556)
                    }
                } else {
                    val candidates = listOf(
                        PlanBatchValidationProfile.CURRENT to BulkOpeningHistoricalConflictRule.CURRENT,
                        PlanBatchValidationProfile.CURRENT to BulkOpeningHistoricalConflictRule.HISTORICAL_PR564,
                        PlanBatchValidationProfile.CURRENT to BulkOpeningHistoricalConflictRule.HISTORICAL_PR563,
                        PlanBatchValidationProfile.CURRENT to BulkOpeningHistoricalConflictRule.HISTORICAL_PR561,
                        PlanBatchValidationProfile.HISTORICAL_560 to BulkOpeningHistoricalConflictRule.CURRENT,
                        PlanBatchValidationProfile.HISTORICAL_560 to BulkOpeningHistoricalConflictRule.HISTORICAL_PR564,
                        PlanBatchValidationProfile.HISTORICAL_557 to BulkOpeningHistoricalConflictRule.CURRENT,
                        PlanBatchValidationProfile.HISTORICAL_556 to BulkOpeningHistoricalConflictRule.CURRENT,
                        PlanBatchValidationProfile.HISTORICAL_PRE_556 to BulkOpeningHistoricalConflictRule.CURRENT,
                    )
                    var matched: ProposedOutcome? = null
                    var firstOutcome: ProposedOutcome? = null
                    for ((candidate, historicalRule) in candidates) {
                        val evaluated = evaluateForProfile(candidate, historicalRule = historicalRule)
                        if (firstOutcome == null) firstOutcome = evaluated
                        if (evaluated is ProposedOutcome.Reject &&
                            evaluated.code == retained.code &&
                            evaluated.result == retained.result
                        ) {
                            matched = evaluated
                            break
                        }
                    }
                    matched ?: checkNotNull(firstOutcome)
                }
            }
            is LocalBulkOpeningRequestV1.RecordChunkCommitted -> {
                val existing = readBulkOpeningBatchFrom(
                    command.scope, request.batchId, { command.aggregateSource(it)?.row }, { command.claim(it) },
                )
                val receipt = stock.openingReceiptSnapshot(command, request.receiptId)
                evaluateRecordChunkOutcome(command.scope, request, existing, receipt, command.recordedAt)
            }
        }
        val resources = bulkOpeningResources(request, command.actorId)
        return when (outcome) {
            is ProposedOutcome.Apply -> {
                if (!retained.committed) return false
                command.requireLegacyEffects(outcome, resources)
                true
            }
            is ProposedOutcome.Reject -> {
                if (retained.committed) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                command.requireBulkOpeningBatchRejection(outcome, resources)
                true
            }
        }
    }
}
