package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.ReturnDisposition
import com.ukkera.pos.sales.store.readReturnCaseSupplierReturnDisposition
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Supplier return dispatch, claim/variance recognition, and inspected replacement receipt
 * lifecycle (PUR-11, PUR-12, LF-PUR-07, #22).
 *
 * - Company-owned stock returns remove authoritative moving-average carrying value from
 *   [InventoryPoolProjection] and never steal reserved/sold stock or produce negative inventory.
 * - Rejected supplier-owned custody returns debit only `REJECTED_HELD` supplier-owned positions
 *   with zero carrying value and zero impact on company-owned valuation pools.
 * - Customer-return `SUPPLIER_RETURN` dispositions connect accepted customer return cases to
 *   supplier dispatch without double-debiting sellable warehouse stock and cannot be dispatched twice.
 * - Claim agreement records agreed supplier credit/refund and explicit purchase-cost variance
 *   (`agreedCredit - dispatchedCarryingValue`) without moving stock or rewriting earlier sale costs.
 * - Replacement arrival posts ONE inspected stock receipt with explicit FREE (0) or CHARGED (>0)
 *   terms without reversing the original dispatch or doubling stock/payable.
 */
@Serializable
public enum class LocalSupplierReturnCustodyBasisV1 {
    COMPANY_RELEASED,
    COMPANY_QUARANTINE,
    REJECTED_SUPPLIER_OWNED,
    CUSTOMER_RETURN_DISPOSITION,
}

@Serializable
public enum class LocalSupplierReturnStatusV1 {
    DISPATCHED_PENDING_CLAIM,
    CLAIM_AGREED,
    PARTIALLY_REPLACED,
    REPLACED,
    CLOSED_NO_RECOVERY,
}

@Serializable
public enum class LocalSupplierReturnClaimOutcomeV1 {
    AGREED_CREDIT,
    AGREED_REFUND,
    REPLACEMENT_EXPECTED,
    REJECTED_BY_SUPPLIER,
}

@Serializable
public enum class LocalSupplierReplacementTermsV1 {
    FREE_REPLACEMENT,
    CHARGED_REPLACEMENT,
}

@Serializable
public enum class LocalSupplierReplacementDispositionV1 {
    RELEASED,
    QUARANTINE,
}

@Serializable
public data class LocalSupplierReturnReplacementReceiptV1(
    public val replacementReceiptId: DomainId,
    public val warehouseId: DomainId,
    public val quantity: Quantity,
    public val terms: LocalSupplierReplacementTermsV1,
    public val replacementCost: Money? = null,
    public val disposition: LocalSupplierReplacementDispositionV1,
    public val lotId: DomainId? = null,
    public val expiresAt: UtcInstant? = null,
    public val serialId: DomainId? = null,
    public val serialCode: String? = null,
    public val recordedByActorId: DomainId,
    public val recordedAt: UtcInstant,
    public val note: String,
) {
    init {
        quantity.requirePositive()
        require(serialId != null || serialCode == null)
        require(expiresAt == null || expiresAt.value.toEpochMilliseconds() >= 0L)
        replacementCost?.let {
            require(it.minor >= 0L)
            when (terms) {
                LocalSupplierReplacementTermsV1.FREE_REPLACEMENT -> require(it.minor == 0L)
                LocalSupplierReplacementTermsV1.CHARGED_REPLACEMENT -> require(it.minor > 0L)
            }
        }
        require(note.length in 1..256 && note.isNotBlank() && note.none(Char::isISOControl))
    }
}

@Serializable
public data class LocalSupplierReturnV1(
    public val supplierReturnId: DomainId,
    public val revision: Revision,
    public val supplierId: DomainId,
    public val originalReceiptId: DomainId,
    public val originalReceiptLineId: DomainId,
    public val sourceReturnCaseId: DomainId? = null,
    public val sourceAcceptedReturnId: DomainId? = null,
    public val skuId: DomainId,
    public val warehouseId: DomainId,
    public val custodyBasis: LocalSupplierReturnCustodyBasisV1,
    public val lotId: DomainId? = null,
    public val serialId: DomainId? = null,
    public val dispatchedQuantity: Quantity,
    public val originalReceiptTotalValue: Money? = null,
    public val dispatchedCarryingValue: Money? = null,
    public val claimedAmount: Money? = null,
    public val claimOutcome: LocalSupplierReturnClaimOutcomeV1? = null,
    public val agreedCreditAmount: Money? = null,
    public val purchaseCostVarianceMinor: Long? = null,
    public val status: LocalSupplierReturnStatusV1,
    public val dispatchedByActorId: DomainId,
    public val dispatchedAt: UtcInstant,
    public val dispatchReason: String,
    public val claimResolvedByActorId: DomainId? = null,
    public val claimResolvedAt: UtcInstant? = null,
    public val claimResolutionNote: String? = null,
    public val replacements: List<LocalSupplierReturnReplacementReceiptV1> = emptyList(),
    public val replacementReceivedQuantity: Quantity,
) {
    public fun withoutCosts(): LocalSupplierReturnV1 = copy(
        originalReceiptTotalValue = null,
        dispatchedCarryingValue = null,
        claimedAmount = null,
        agreedCreditAmount = null,
        purchaseCostVarianceMinor = null,
        replacements = replacements.map { it.copy(replacementCost = null) },
    )
}

@Serializable
public sealed interface LocalSupplierReturnRequestV1 {
    public val supplierReturnId: DomainId

    @Serializable @SerialName("DISPATCH")
    public data class Dispatch(
        override val supplierReturnId: DomainId,
        public val supplierId: DomainId,
        public val originalReceiptId: DomainId,
        public val originalReceiptLineId: DomainId,
        public val skuId: DomainId,
        public val warehouseId: DomainId,
        public val custodyBasis: LocalSupplierReturnCustodyBasisV1,
        public val quantity: Quantity,
        public val claimedAmount: Money,
        public val lotId: DomainId? = null,
        public val serialId: DomainId? = null,
        public val sourceReturnCaseId: DomainId? = null,
        public val sourceAcceptedReturnId: DomainId? = null,
        public val reason: String,
    ) : LocalSupplierReturnRequestV1 {
        init {
            quantity.requirePositive()
            require(claimedAmount.minor >= 0L)
            require(reason.length in 1..256 && reason.isNotBlank() && reason.none(Char::isISOControl))
            if (custodyBasis == LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION) {
                require(sourceReturnCaseId != null && sourceAcceptedReturnId != null)
            } else {
                require(sourceReturnCaseId == null && sourceAcceptedReturnId == null)
            }
        }
    }

    @Serializable @SerialName("RECORD_CLAIM_AGREEMENT")
    public data class RecordClaimAgreement(
        override val supplierReturnId: DomainId,
        public val expectedRevision: Revision,
        public val claimOutcome: LocalSupplierReturnClaimOutcomeV1,
        public val agreedCreditAmount: Money,
        public val note: String,
    ) : LocalSupplierReturnRequestV1 {
        init {
            require(expectedRevision.value >= 1L)
            require(agreedCreditAmount.minor >= 0L)
            if (claimOutcome == LocalSupplierReturnClaimOutcomeV1.REJECTED_BY_SUPPLIER ||
                claimOutcome == LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED
            ) {
                require(agreedCreditAmount.minor == 0L)
            }
            require(note.length in 1..256 && note.isNotBlank() && note.none(Char::isISOControl))
        }
    }

    @Serializable @SerialName("RECEIVE_REPLACEMENT")
    public data class ReceiveReplacement(
        override val supplierReturnId: DomainId,
        public val expectedRevision: Revision,
        public val replacementReceiptId: DomainId,
        public val warehouseId: DomainId,
        public val quantity: Quantity,
        public val terms: LocalSupplierReplacementTermsV1,
        public val replacementCost: Money,
        public val disposition: LocalSupplierReplacementDispositionV1,
        public val lotId: DomainId? = null,
        public val expiresAt: UtcInstant? = null,
        public val serialId: DomainId? = null,
        public val serialCode: String? = null,
        public val note: String,
    ) : LocalSupplierReturnRequestV1 {
        init {
            require(expectedRevision.value >= 1L)
            quantity.requirePositive()
            require(serialId != null || serialCode == null)
            require(expiresAt == null || expiresAt.value.toEpochMilliseconds() >= 0L)
            require(replacementCost.minor >= 0L)
            when (terms) {
                LocalSupplierReplacementTermsV1.FREE_REPLACEMENT -> require(replacementCost.minor == 0L)
                LocalSupplierReplacementTermsV1.CHARGED_REPLACEMENT -> require(replacementCost.minor > 0L)
            }
            require(note.length in 1..256 && note.isNotBlank() && note.none(Char::isISOControl))
        }
    }
}

@Serializable
public enum class LocalSupplierReturnRefusalV1 {
    STOCK_NOT_ACTIVATED,
    ALREADY_EXISTS,
    NOT_FOUND,
    STALE_REVISION,
    SUPPLIER_REQUIRED,
    WAREHOUSE_REQUIRED,
    RECEIPT_NOT_FOUND,
    RECEIPT_LINE_MISMATCH,
    RECEIPT_QUANTITY_EXHAUSTED,
    RETURN_CASE_DISPOSITION_REQUIRED,
    RETURN_CASE_QUANTITY_EXHAUSTED,
    INSUFFICIENT_AVAILABLE_STOCK,
    INVALID_UNIT_OR_SERIAL,
    CLAIM_ALREADY_RESOLVED,
    REPLACEMENT_ALREADY_USED,
    REPLACEMENT_QUANTITY_EXCEEDS_DISPATCHED,
    REPLACEMENT_NOT_ALLOWED,
    CAPACITY_REQUIRED,
}

@Serializable
public sealed interface LocalSupplierReturnResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val supplierReturn: LocalSupplierReturnV1) : LocalSupplierReturnResultV1

    @Serializable @SerialName("REFUSED")
    public data class Refused(
        public val supplierReturnId: DomainId,
        public val reason: LocalSupplierReturnRefusalV1,
    ) : LocalSupplierReturnResultV1
}

@Serializable
public data class LocalSupplierReturnQueryV1(
    public val supplierReturnId: DomainId? = null,
    public val after: DomainId? = null,
    public val limit: Int = DEFAULT_PAGE_SIZE,
    public val includeCosts: Boolean = false,
) {
    init {
        require(limit in 1..MAX_PAGE_SIZE)
        require(supplierReturnId == null || after == null)
    }

    public companion object {
        public const val DEFAULT_PAGE_SIZE: Int = 20
        public const val MAX_PAGE_SIZE: Int = 20
    }
}

@Serializable
public data class LocalSupplierReturnPageV1(
    public val query: LocalSupplierReturnQueryV1,
    public val items: List<LocalSupplierReturnV1>,
    public val nextAfter: DomainId? = null,
)

public object LocalSupplierReturnCodec {
    public val COMMAND: CommandKey = StockStreamingCommandsV2.SUPPLIER_RETURN
    public val QUERY: ReadKey = ReadKey("local.purchasing.supplier-return.read", 1)
    public const val KIND: String = "local.purchasing.supplier-return"
    public const val RECEIPT_PROGRESS_KIND: String = "local.purchasing.supplier-return-receipt-progress"
    public const val CASE_PROGRESS_KIND: String = "local.purchasing.supplier-return-case-progress"
    public const val SCHEMA: String = "local.purchasing.supplier-return/v1"
    public const val PROGRESS_SCHEMA: String = "local.purchasing.supplier-return-progress/v1"
    public const val CLAIM_NAMESPACE: String = "local.purchasing.supplier-return.id"
    public const val REFUSED_CODE: String = "purchasing.supplier_return.refused"
    internal const val MAX_REQUEST_BYTES: Int = 16_384
    internal const val MAX_RECORD_BYTES: Int = 32_768
    internal const val MAX_OUTPUT_BYTES: Int = 65_536
    internal const val MAX_REPLACEMENTS: Int = 64

    private val json = StoreJsonProfiles.StrictOmitNulls

    public fun command(operationId: OperationId, request: LocalSupplierReturnRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))

    public fun encode(request: LocalSupplierReturnRequestV1): StoredBytes =
        encodeValue(request, LocalSupplierReturnRequestV1.serializer(), MAX_REQUEST_BYTES)

    public fun decode(body: StoredBytes): LocalSupplierReturnRequestV1 =
        decodeValue(body, LocalSupplierReturnRequestV1.serializer(), MAX_REQUEST_BYTES)

    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))

    public fun decodeResult(body: StoredBytes): LocalSupplierReturnResultV1 =
        decodeValue(body, LocalSupplierReturnResultV1.serializer(), MAX_RECORD_BYTES)

    public fun read(query: LocalSupplierReturnQueryV1 = LocalSupplierReturnQueryV1()): ReadRequest =
        ReadRequest(QUERY, encodeQuery(query))

    public fun encodeQuery(query: LocalSupplierReturnQueryV1): StoredBytes =
        encodeValue(query, LocalSupplierReturnQueryV1.serializer(), 1_024)

    public fun decodeQuery(body: StoredBytes): LocalSupplierReturnQueryV1 =
        decodeValue(body, LocalSupplierReturnQueryV1.serializer(), 1_024)

    public fun decodePage(body: StoredBytes): LocalSupplierReturnPageV1 =
        decodeValue(body, LocalSupplierReturnPageV1.serializer(), MAX_OUTPUT_BYTES)

    internal fun encodeResult(result: LocalSupplierReturnResultV1): StoredBytes =
        encodeValue(result, LocalSupplierReturnResultV1.serializer(), MAX_RECORD_BYTES)

    internal fun boundedEncodeResult(result: LocalSupplierReturnResultV1): StoredBytes? =
        boundedEncodeValue(result, LocalSupplierReturnResultV1.serializer(), MAX_RECORD_BYTES)

    internal fun encodePage(page: LocalSupplierReturnPageV1): StoredBytes =
        encodeValue(page, LocalSupplierReturnPageV1.serializer(), MAX_OUTPUT_BYTES)

    internal fun encodedPageByteSize(page: LocalSupplierReturnPageV1): Int =
        json.encodeToString(LocalSupplierReturnPageV1.serializer(), page).encodeToByteArray(throwOnInvalidSequence = true).size

    internal fun encodedItemByteSize(item: LocalSupplierReturnV1): Int =
        json.encodeToString(LocalSupplierReturnV1.serializer(), item).encodeToByteArray(throwOnInvalidSequence = true).size

    internal fun encodeRecord(record: SupplierReturnStoredRecordV1): StoredBytes =
        encodeValue(record, SupplierReturnStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun boundedEncodeRecord(record: SupplierReturnStoredRecordV1): StoredBytes? =
        boundedEncodeValue(record, SupplierReturnStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun decodeRecord(body: StoredBytes): SupplierReturnStoredRecordV1 =
        decodeValue(body, SupplierReturnStoredRecordV1.serializer(), MAX_RECORD_BYTES)

    internal fun encodeProgress(progress: SupplierReturnProgressRecordV1): StoredBytes =
        encodeValue(progress, SupplierReturnProgressRecordV1.serializer(), 2_048)

    internal fun boundedEncodeProgress(progress: SupplierReturnProgressRecordV1): StoredBytes? =
        boundedEncodeValue(progress, SupplierReturnProgressRecordV1.serializer(), 2_048)

    internal fun decodeProgress(body: StoredBytes): SupplierReturnProgressRecordV1 =
        decodeValue(body, SupplierReturnProgressRecordV1.serializer(), 2_048)

    internal fun key(id: DomainId): AggregateKey = AggregateKey(KIND, id)
    internal fun receiptProgressKey(lineId: DomainId): AggregateKey = AggregateKey(RECEIPT_PROGRESS_KIND, lineId)
    internal fun caseProgressKey(acceptedReturnId: DomainId): AggregateKey = AggregateKey(CASE_PROGRESS_KIND, acceptedReturnId)
    internal fun idClaim(id: DomainId): ClaimKey = ClaimKey(CLAIM_NAMESPACE, "return/${id.value}")
    internal fun replacementClaim(id: DomainId): ClaimKey = ClaimKey(CLAIM_NAMESPACE, "replacement/${id.value}")

    private fun <T> boundedEncodeValue(value: T, serializer: KSerializer<T>, maxBytes: Int): StoredBytes? {
        val bytes = json.encodeToString(serializer, value).encodeToByteArray(throwOnInvalidSequence = true)
        return if (bytes.size in 1..maxBytes) StoredBytes(bytes) else {
            bytes.fill(0)
            null
        }
    }

    private fun <T> encodeValue(value: T, serializer: KSerializer<T>, maxBytes: Int): StoredBytes {
        val bytes = json.encodeToString(serializer, value).encodeToByteArray(throwOnInvalidSequence = true)
        require(bytes.size <= maxBytes) { "Supplier return payload exceeds $maxBytes bytes" }
        return StoredBytes(bytes)
    }

    private fun <T> decodeValue(body: StoredBytes, serializer: KSerializer<T>, maxBytes: Int): T {
        require(body.size in 1..maxBytes) { "Supplier return payload out of bounds" }
        val text = body.copyBytes().decodeToString(throwOnInvalidSequence = true)
        return json.decodeFromString(serializer, text)
    }
}

@Serializable
internal data class SupplierReturnStoredRecordV1(
    val scope: BranchScope,
    val supplierReturn: LocalSupplierReturnV1,
)

@Serializable
internal data class SupplierReturnProgressRecordV1(
    val scope: BranchScope,
    val sourceId: DomainId,
    val dispatchedQuantity: Quantity,
)

internal fun supplierReturnRequirement(
    scope: BranchScope,
    request: LocalSupplierReturnRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement = when (request) {
    is LocalSupplierReturnRequestV1.Dispatch -> AuthorizationRequirement(
        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.supplierReturnId, Revision(0), semanticDigest, operationId, "supplier.return.dispatch"),
    )
    is LocalSupplierReturnRequestV1.RecordClaimAgreement -> AuthorizationRequirement(
        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.supplierReturnId, request.expectedRevision, semanticDigest, operationId, "supplier.return.claim_agree"),
        LimitUse.Monetary(request.agreedCreditAmount),
    )
    is LocalSupplierReturnRequestV1.ReceiveReplacement -> AuthorizationRequirement(
        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.supplierReturnId, request.expectedRevision, semanticDigest, operationId, "supplier.return.replacement"),
    )
}

internal fun supplierReturnCostRequirement(
    scope: BranchScope,
    base: AuthorizationRequirement,
): AuthorizationRequirement = AuthorizationRequirement(
    Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM),
    scope,
    checkNotNull(base.binding).copy(reasonCode = "supplier.return.cost_disclosure"),
)

internal fun legacyPre539SupplierReturnResources(
    request: LocalSupplierReturnRequestV1,
    actorId: DomainId,
): Set<RecoveryResourceKey> = buildSet {
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId))
    add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.supplierReturnId))
    add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.supplierReturnId))
    if (request is LocalSupplierReturnRequestV1.Dispatch) {
        add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.skuId))
        add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.warehouseId))
        add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.originalReceiptId))
        add(RecoveryResourceKey(RecoveryResourceKind.SUPPLIER_SETTLEMENT, request.supplierId))
        request.sourceAcceptedReturnId?.let { add(RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, it)) }
    } else if (request is LocalSupplierReturnRequestV1.ReceiveReplacement) {
        add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.warehouseId))
        add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.replacementReceiptId))
    }
}

internal fun supplierReturnResources(
    request: LocalSupplierReturnRequestV1,
    actorId: DomainId,
): Set<RecoveryResourceKey> = buildSet {
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId))
    add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.supplierReturnId))
    add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.supplierReturnId))
    if (request is LocalSupplierReturnRequestV1.Dispatch) {
        add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.skuId))
        add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.warehouseId))
        add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.originalReceiptId))
        add(RecoveryResourceKey(RecoveryResourceKind.SUPPLIER_SETTLEMENT, request.supplierId))
        request.lotId?.let { add(RecoveryResourceKey(RecoveryResourceKind.STOCK, it)) }
        request.serialId?.let { add(RecoveryResourceKey(RecoveryResourceKind.STOCK, it)) }
        request.sourceAcceptedReturnId?.let { add(RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, it)) }
    } else if (request is LocalSupplierReturnRequestV1.ReceiveReplacement) {
        add(RecoveryResourceKey(RecoveryResourceKind.STOCK, request.warehouseId))
        add(RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, request.replacementReceiptId))
        request.lotId?.let { add(RecoveryResourceKey(RecoveryResourceKind.STOCK, it)) }
        request.serialId?.let { add(RecoveryResourceKey(RecoveryResourceKind.STOCK, it)) }
        request.serialCode?.let { add(RecoveryResourceKey(RecoveryResourceKind.STOCK, stockSerialCodeResourceId(it))) }
    }
}

@Suppress("UNUSED_PARAMETER")
internal suspend fun planSupplierReturn(
    configuration: LocalConfigurationRepository,
    access: LocalStockProductionAccess,
    request: LocalSupplierReturnRequestV1,
    legacyPre539: Boolean = false,
    allowLegacyUnfilteredLotOrSerial: Boolean = legacyPre539,
    useLegacyResources: Boolean = false,
    enforceReplacementSkuRules: Boolean = true,
): LocalStockProductionPlanOutcome = planSupplierReturn(
    access = access,
    request = request,
    legacyPre539 = legacyPre539,
    allowLegacyUnfilteredLotOrSerial = allowLegacyUnfilteredLotOrSerial,
    useLegacyResources = useLegacyResources,
    enforceReplacementSkuRules = enforceReplacementSkuRules,
)

internal suspend fun planSupplierReturn(
    access: LocalStockProductionAccess,
    request: LocalSupplierReturnRequestV1,
    legacyPre539: Boolean = false,
    allowLegacyUnfilteredLotOrSerial: Boolean = legacyPre539,
    useLegacyResources: Boolean = false,
    enforceReplacementSkuRules: Boolean = true,
): LocalStockProductionPlanOutcome {
    fun refuse(reason: LocalSupplierReturnRefusalV1): LocalStockProductionPlanOutcome.Reject =
        LocalStockProductionPlanOutcome.Reject(
            LocalSupplierReturnCodec.REFUSED_CODE,
            LocalSupplierReturnCodec.encodeResult(LocalSupplierReturnResultV1.Refused(request.supplierReturnId, reason)),
        )

    if (!access.isStockActivated()) return refuse(LocalSupplierReturnRefusalV1.STOCK_NOT_ACTIVATED)
    val returnKey = LocalSupplierReturnCodec.key(request.supplierReturnId)
    val existingRow = access.companionAggregate(returnKey)
    val existingClaim = access.claim(LocalSupplierReturnCodec.idClaim(request.supplierReturnId))
    check((existingRow == null) == (existingClaim == null)) { "Supplier return row/claim mismatch" }
    val existingRecord = existingRow?.let {
        check(it.schema == LocalSupplierReturnCodec.SCHEMA && existingClaim == request.supplierReturnId &&
            it.digest == sha256(it.payload.copyBytes()))
        LocalSupplierReturnCodec.decodeRecord(it.payload).also { rec ->
            check(rec.scope == access.scope && rec.supplierReturn.supplierReturnId == request.supplierReturnId &&
                rec.supplierReturn.revision == it.revision)
        }
    }

    val companionResources = if (useLegacyResources) {
        legacyPre539SupplierReturnResources(request, access.actorId)
    } else {
        supplierReturnResources(request, access.actorId)
    }

    return when (request) {
        is LocalSupplierReturnRequestV1.Dispatch -> {
            if (existingRecord != null) return refuse(LocalSupplierReturnRefusalV1.ALREADY_EXISTS)

            val supplierRow = access.companionAggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.SUPPLIER, request.supplierId))
            val supplier = supplierRow?.let {
                check(it.digest == sha256(it.payload.copyBytes()))
                (decodeRecord(access.scope, it.key, it.revision, it.schema, it.payload).body
                    as? ConfigurationBody.Supplier)?.value
            }
            if (supplier == null || !supplier.active) return refuse(LocalSupplierReturnRefusalV1.SUPPLIER_REQUIRED)

            val warehouseRow = access.companionAggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.WAREHOUSE, request.warehouseId))
            val warehouse = warehouseRow?.let {
                check(it.digest == sha256(it.payload.copyBytes()))
                (decodeRecord(access.scope, it.key, it.revision, it.schema, it.payload).body
                    as? ConfigurationBody.Warehouse)?.value
            }
            if (warehouse == null || !warehouse.active) return refuse(LocalSupplierReturnRefusalV1.WAREHOUSE_REQUIRED)

            val receipt = access.readReceiptDocument(request.originalReceiptId)
                ?: return refuse(LocalSupplierReturnRefusalV1.RECEIPT_NOT_FOUND)
            // On live writes, require documentary proof of the named supplier and exact receipt lot/serial identity.
            // Pre-#539 replay preserves historical verification for earlier records written before PR #539.
            val supplierMismatch = if (legacyPre539) {
                receipt.supplierId != null && receipt.supplierId != request.supplierId
            } else {
                receipt.supplierId == null || receipt.supplierId != request.supplierId
            }
            if (supplierMismatch) {
                return refuse(LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH)
            }
            val receiptLine = receipt.lines.singleOrNull { it.lineId == request.originalReceiptLineId }
                ?: return refuse(LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH)
            val lotMismatch = if (legacyPre539) {
                request.lotId != null && receiptLine.lotId != request.lotId
            } else {
                receiptLine.lotId != request.lotId
            }
            val serialMismatch = if (legacyPre539) {
                request.serialId != null && receiptLine.serialId != request.serialId
            } else {
                receiptLine.serialId != request.serialId
            }
            if (receiptLine.skuId != request.skuId ||
                receiptLine.warehouseId != request.warehouseId ||
                receiptLine.baseQuantity.unitId != request.quantity.unitId ||
                receiptLine.baseQuantity.scale != request.quantity.scale ||
                (receiptLine.originalValue != null && request.claimedAmount.currency != receiptLine.originalValue?.currency) ||
                lotMismatch ||
                serialMismatch
            ) return refuse(LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH)

            val dispositionCompatible = when (request.custodyBasis) {
                LocalSupplierReturnCustodyBasisV1.REJECTED_SUPPLIER_OWNED ->
                    receiptLine.disposition == LocalReceiptDisposition.REJECTED_HELD
                LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
                LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE,
                LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION ->
                    receiptLine.disposition == LocalReceiptDisposition.RELEASED ||
                        receiptLine.disposition == LocalReceiptDisposition.QUARANTINE
            }
            if (!dispositionCompatible) return refuse(LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH)

            val receiptProgressKey = LocalSupplierReturnCodec.receiptProgressKey(request.originalReceiptLineId)
            val priorReceiptProgressRow = access.companionAggregate(receiptProgressKey)
            val priorReceiptDispatched = priorReceiptProgressRow?.let {
                check(it.schema == LocalSupplierReturnCodec.PROGRESS_SCHEMA && it.digest == sha256(it.payload.copyBytes()))
                LocalSupplierReturnCodec.decodeProgress(it.payload).also { prog ->
                    check(prog.scope == access.scope && prog.sourceId == request.originalReceiptLineId)
                }.dispatchedQuantity
            } ?: Quantity(request.quantity.unitId, 0L, request.quantity.scale)
            if (request.quantity > receiptLine.baseQuantity - priorReceiptDispatched) {
                return refuse(LocalSupplierReturnRefusalV1.RECEIPT_QUANTITY_EXHAUSTED)
            }
            val nextReceiptDispatched = priorReceiptDispatched + request.quantity

            val companionWrites = mutableListOf<AggregateChange>()
            var carryingValue: Money

            if (request.custodyBasis == LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION) {
                val caseId = checkNotNull(request.sourceReturnCaseId)
                val acceptedReturnId = checkNotNull(request.sourceAcceptedReturnId)
                val disposition = readReturnCaseSupplierReturnDisposition(access, caseId, acceptedReturnId)
                    ?: return refuse(LocalSupplierReturnRefusalV1.RETURN_CASE_DISPOSITION_REQUIRED)
                if (disposition.disposition != ReturnDisposition.SUPPLIER_RETURN ||
                    disposition.skuId != request.skuId ||
                    disposition.quantity.unitId != request.quantity.unitId ||
                    disposition.quantity.scale != request.quantity.scale
                ) return refuse(LocalSupplierReturnRefusalV1.RETURN_CASE_DISPOSITION_REQUIRED)

                val caseProgressKey = LocalSupplierReturnCodec.caseProgressKey(acceptedReturnId)
                val priorCaseProgressRow = access.companionAggregate(caseProgressKey)
                val priorCaseDispatched = priorCaseProgressRow?.let {
                    check(it.schema == LocalSupplierReturnCodec.PROGRESS_SCHEMA && it.digest == sha256(it.payload.copyBytes()))
                    LocalSupplierReturnCodec.decodeProgress(it.payload).also { prog ->
                        check(prog.scope == access.scope && prog.sourceId == acceptedReturnId)
                    }.dispatchedQuantity
                } ?: Quantity(request.quantity.unitId, 0L, request.quantity.scale)
                if (request.quantity > disposition.quantity - priorCaseDispatched) {
                    return refuse(LocalSupplierReturnRefusalV1.RETURN_CASE_QUANTITY_EXHAUSTED)
                }
                val nextCaseDispatched = priorCaseDispatched + request.quantity
                val caseProgressPayload = LocalSupplierReturnCodec.boundedEncodeProgress(
                    SupplierReturnProgressRecordV1(access.scope, acceptedReturnId, nextCaseDispatched),
                ) ?: return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
                companionWrites += AggregateChange(
                    caseProgressKey,
                    priorCaseProgressRow?.revision,
                    LocalSupplierReturnCodec.PROGRESS_SCHEMA,
                    caseProgressPayload,
                )
                // Customer return with SUPPLIER_RETURN disposition was never restored to sellable warehouse stock,
                // so dispatching it removes 0 from current warehouse pools (carrying value already left on sale).
                carryingValue = Money(receiptLine.originalValue?.currency ?: request.claimedAmount.currency, 0L)
            } else {
                val stockCustody = when (request.custodyBasis) {
                    LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED -> StockCustody.RELEASED
                    LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE -> StockCustody.QUARANTINE
                    LocalSupplierReturnCustodyBasisV1.REJECTED_SUPPLIER_OWNED -> StockCustody.REJECTED_HELD
                    LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION -> error("Unreachable")
                }
                val ownershipSupplier = if (request.custodyBasis == LocalSupplierReturnCustodyBasisV1.REJECTED_SUPPLIER_OWNED) {
                    request.supplierId
                } else null
                val sourceEventId = productionStockEventId("supplier-return-dispatch", "${access.operationId.value}/${request.supplierReturnId.value}")
                carryingValue = try {
                    access.debitSupplierReturnStock(
                        skuId = request.skuId,
                        warehouseId = request.warehouseId,
                        quantity = request.quantity,
                        custody = stockCustody,
                        supplierOwnershipId = ownershipSupplier,
                        lotId = request.lotId,
                        serialId = request.serialId,
                        sourceEventId = sourceEventId,
                        sliceOwnerId = request.supplierReturnId,
                        allowLegacyUnfilteredLotOrSerial = allowLegacyUnfilteredLotOrSerial,
                        currency = receiptLine.originalValue?.currency ?: request.claimedAmount.currency,
                    )
                } catch (rejected: LocalStockRejected) {
                    return when (rejected.failure) {
                        LocalStockFailure.INSUFFICIENT_STOCK,
                        LocalStockFailure.STOCK_MISSING -> refuse(LocalSupplierReturnRefusalV1.INSUFFICIENT_AVAILABLE_STOCK)
                        LocalStockFailure.BOUND_EXCEEDED -> refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
                        LocalStockFailure.WAREHOUSE_UNAVAILABLE -> refuse(LocalSupplierReturnRefusalV1.WAREHOUSE_REQUIRED)
                        LocalStockFailure.STALE_REVISION -> refuse(LocalSupplierReturnRefusalV1.STALE_REVISION)
                        LocalStockFailure.SOURCE_ALREADY_USED -> refuse(LocalSupplierReturnRefusalV1.ALREADY_EXISTS)
                        LocalStockFailure.INVALID_UNIT,
                        LocalStockFailure.INVALID_LOT,
                        LocalStockFailure.INVALID_SERIAL,
                        LocalStockFailure.INVALID_QUANTITY,
                        LocalStockFailure.ITEM_UNAVAILABLE,
                        LocalStockFailure.BASIS_UNAVAILABLE,
                        LocalStockFailure.BASIS_EXPIRED,
                        LocalStockFailure.ALLOWANCE_EXCEEDED,
                        LocalStockFailure.SERIAL_WORKFLOW_REQUIRED,
                        LocalStockFailure.SERIAL_REGISTRATION_REQUIRED,
                        LocalStockFailure.INSPECTION_REQUIRED,
                        LocalStockFailure.UNSAFE_STOCK,
                        LocalStockFailure.COUNT_REQUIRES_RECOUNT,
                        LocalStockFailure.COUNT_SURPLUS_REQUIRES_APPROVAL,
                        LocalStockFailure.OPENING_ALREADY_ESTABLISHED,
                        LocalStockFailure.ORIGINAL_RECEIPT_REQUIRED,
                        LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE,
                        LocalStockFailure.INVALID_STATE -> refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                        LocalStockFailure.MALFORMED,
                        LocalStockFailure.NON_CANONICAL,
                        LocalStockFailure.STORAGE_INCONSISTENT,
                        LocalStockFailure.PRODUCER_UNAVAILABLE,
                        LocalStockFailure.AUTHORITY_UNAVAILABLE,
                        LocalStockFailure.WRONG_SCOPE -> throw rejected
                    }
                }
            }

            val created = LocalSupplierReturnV1(
                supplierReturnId = request.supplierReturnId,
                revision = Revision(1),
                supplierId = request.supplierId,
                originalReceiptId = request.originalReceiptId,
                originalReceiptLineId = request.originalReceiptLineId,
                sourceReturnCaseId = request.sourceReturnCaseId,
                sourceAcceptedReturnId = request.sourceAcceptedReturnId,
                skuId = request.skuId,
                warehouseId = request.warehouseId,
                custodyBasis = request.custodyBasis,
                lotId = request.lotId,
                serialId = request.serialId,
                dispatchedQuantity = request.quantity,
                originalReceiptTotalValue = receiptLine.originalValue,
                dispatchedCarryingValue = carryingValue,
                claimedAmount = request.claimedAmount,
                status = LocalSupplierReturnStatusV1.DISPATCHED_PENDING_CLAIM,
                dispatchedByActorId = access.actorId,
                dispatchedAt = access.now,
                dispatchReason = request.reason,
                replacements = emptyList(),
                replacementReceivedQuantity = Quantity(request.quantity.unitId, 0L, request.quantity.scale),
            )
            val createdRecordPayload = LocalSupplierReturnCodec.boundedEncodeRecord(SupplierReturnStoredRecordV1(access.scope, created))
                ?: return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
            val createdResultPayload = LocalSupplierReturnCodec.boundedEncodeResult(LocalSupplierReturnResultV1.Recorded(created))
                ?: return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
            val receiptProgressPayload = LocalSupplierReturnCodec.boundedEncodeProgress(
                SupplierReturnProgressRecordV1(access.scope, request.originalReceiptLineId, nextReceiptDispatched),
            ) ?: return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
            companionWrites += AggregateChange(
                returnKey,
                null,
                LocalSupplierReturnCodec.SCHEMA,
                createdRecordPayload,
            )
            companionWrites += AggregateChange(
                receiptProgressKey,
                priorReceiptProgressRow?.revision,
                LocalSupplierReturnCodec.PROGRESS_SCHEMA,
                receiptProgressPayload,
            )
            LocalStockProductionPlanOutcome.Apply(
                LocalStockProductionCompanionResult(
                    result = createdResultPayload,
                    companionWrites = companionWrites,
                    companionClaims = listOf(ClaimChange.Acquire(LocalSupplierReturnCodec.idClaim(request.supplierReturnId), request.supplierReturnId)),
                    companionResources = companionResources,
                    effectId = request.supplierReturnId,
                ),
            )
        }

        is LocalSupplierReturnRequestV1.RecordClaimAgreement -> {
            if (existingRow == null || existingRecord == null) return refuse(LocalSupplierReturnRefusalV1.NOT_FOUND)
            if (existingRow.revision != request.expectedRevision) return refuse(LocalSupplierReturnRefusalV1.STALE_REVISION)
            val current = existingRecord.supplierReturn
            if (current.claimOutcome != null) return refuse(LocalSupplierReturnRefusalV1.CLAIM_ALREADY_RESOLVED)
            if (current.replacements.isNotEmpty() &&
                request.claimOutcome != LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED
            ) {
                return refuse(LocalSupplierReturnRefusalV1.CLAIM_ALREADY_RESOLVED)
            }

            val carrying = checkNotNull(current.dispatchedCarryingValue)
            if (request.agreedCreditAmount.currency != carrying.currency) {
                return refuse(LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH)
            }
            val varianceMinor = checkedSubSigned(request.agreedCreditAmount.minor, carrying.minor)
                ?: return refuse(LocalSupplierReturnRefusalV1.RECEIPT_LINE_MISMATCH)
            val nextStatus = when (request.claimOutcome) {
                LocalSupplierReturnClaimOutcomeV1.AGREED_CREDIT,
                LocalSupplierReturnClaimOutcomeV1.AGREED_REFUND -> LocalSupplierReturnStatusV1.CLAIM_AGREED
                LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED ->
                    if (current.replacements.isNotEmpty()) current.status else LocalSupplierReturnStatusV1.CLAIM_AGREED
                LocalSupplierReturnClaimOutcomeV1.REJECTED_BY_SUPPLIER -> LocalSupplierReturnStatusV1.CLOSED_NO_RECOVERY
            }
            if (existingRow.revision.value == Long.MAX_VALUE) {
                return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
            }
            val updated = current.copy(
                revision = existingRow.revision.next(),
                claimOutcome = request.claimOutcome,
                agreedCreditAmount = request.agreedCreditAmount,
                purchaseCostVarianceMinor = varianceMinor,
                status = nextStatus,
                claimResolvedByActorId = access.actorId,
                claimResolvedAt = access.now,
                claimResolutionNote = request.note,
            )
            val recordPayload = LocalSupplierReturnCodec.boundedEncodeRecord(SupplierReturnStoredRecordV1(access.scope, updated))
                ?: return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
            val resultPayload = LocalSupplierReturnCodec.boundedEncodeResult(LocalSupplierReturnResultV1.Recorded(updated))
                ?: return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
            LocalStockProductionPlanOutcome.Apply(
                LocalStockProductionCompanionResult(
                    result = resultPayload,
                    companionWrites = listOf(
                        AggregateChange(
                            returnKey,
                            existingRow.revision,
                            LocalSupplierReturnCodec.SCHEMA,
                            recordPayload,
                        ),
                    ),
                    companionClaims = emptyList(),
                    companionResources = companionResources,
                    effectId = request.supplierReturnId,
                ),
            )
        }

        is LocalSupplierReturnRequestV1.ReceiveReplacement -> {
            if (existingRow == null || existingRecord == null) return refuse(LocalSupplierReturnRefusalV1.NOT_FOUND)
            if (existingRow.revision != request.expectedRevision) return refuse(LocalSupplierReturnRefusalV1.STALE_REVISION)
            val current = existingRecord.supplierReturn
            if (current.status == LocalSupplierReturnStatusV1.REPLACED ||
                current.status == LocalSupplierReturnStatusV1.CLOSED_NO_RECOVERY ||
                current.claimOutcome == LocalSupplierReturnClaimOutcomeV1.AGREED_CREDIT ||
                current.claimOutcome == LocalSupplierReturnClaimOutcomeV1.AGREED_REFUND
            ) return refuse(LocalSupplierReturnRefusalV1.REPLACEMENT_NOT_ALLOWED)

            if (access.claim(LocalSupplierReturnCodec.replacementClaim(request.replacementReceiptId)) != null) {
                return refuse(LocalSupplierReturnRefusalV1.REPLACEMENT_ALREADY_USED)
            }
            val warehouseRow = access.companionAggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.WAREHOUSE, request.warehouseId))
            val warehouse = warehouseRow?.let {
                check(it.digest == sha256(it.payload.copyBytes()))
                (decodeRecord(access.scope, it.key, it.revision, it.schema, it.payload).body
                    as? ConfigurationBody.Warehouse)?.value
            }
            if (warehouse == null || !warehouse.active) return refuse(LocalSupplierReturnRefusalV1.WAREHOUSE_REQUIRED)

            if (request.quantity.unitId != current.dispatchedQuantity.unitId ||
                request.quantity.scale != current.dispatchedQuantity.scale ||
                request.replacementCost.currency != checkNotNull(current.dispatchedCarryingValue).currency
            ) return refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
            if (request.quantity > current.dispatchedQuantity - current.replacementReceivedQuantity) {
                return refuse(LocalSupplierReturnRefusalV1.REPLACEMENT_QUANTITY_EXCEEDS_DISPATCHED)
            }
            val nextReplaced = current.replacementReceivedQuantity + request.quantity

            if (enforceReplacementSkuRules) {
                val skuRow = access.companionAggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, current.skuId))
                val sku = skuRow?.let {
                    check(it.digest == sha256(it.payload.copyBytes()))
                    (decodeRecord(access.scope, it.key, it.revision, it.schema, it.payload).body
                        as? ConfigurationBody.Sku)?.value?.definition
                }
                if (sku == null || !sku.active || sku.tracking == LocalTrackingV1.NONE) {
                    return refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                }
                if (sku.baseUnitId != request.quantity.unitId || sku.quantityScale != request.quantity.scale) {
                    return refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                }
                if ((sku.tracking == LocalTrackingV1.SERIAL) != (request.serialId != null)) {
                    return refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                }
                if (sku.tracking == LocalTrackingV1.LOT && request.lotId == null) {
                    return refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                }
                if (sku.requiresExpiry && (request.lotId == null || request.expiresAt == null)) {
                    return refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                }
                if (request.expiresAt != null && request.expiresAt.value.toEpochMilliseconds() < 0L) {
                    return refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                }
                if (request.disposition == LocalSupplierReplacementDispositionV1.RELEASED &&
                    request.expiresAt != null && access.now >= request.expiresAt
                ) {
                    return refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                }
            }

            if (existingRow.revision.value == Long.MAX_VALUE ||
                current.replacements.size >= LocalSupplierReturnCodec.MAX_REPLACEMENTS
            ) {
                return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
            }
            val entry = LocalSupplierReturnReplacementReceiptV1(
                replacementReceiptId = request.replacementReceiptId,
                warehouseId = request.warehouseId,
                quantity = request.quantity,
                terms = request.terms,
                replacementCost = request.replacementCost,
                disposition = request.disposition,
                lotId = request.lotId,
                expiresAt = request.expiresAt,
                serialId = request.serialId,
                serialCode = request.serialCode,
                recordedByActorId = access.actorId,
                recordedAt = access.now,
                note = request.note,
            )
            val nextStatus = if (nextReplaced == current.dispatchedQuantity) {
                LocalSupplierReturnStatusV1.REPLACED
            } else {
                LocalSupplierReturnStatusV1.PARTIALLY_REPLACED
            }
            val updated = current.copy(
                revision = existingRow.revision.next(),
                replacements = current.replacements + entry,
                replacementReceivedQuantity = nextReplaced,
                status = nextStatus,
            )
            val recordPayload = LocalSupplierReturnCodec.boundedEncodeRecord(SupplierReturnStoredRecordV1(access.scope, updated))
                ?: return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
            val resultPayload = LocalSupplierReturnCodec.boundedEncodeResult(LocalSupplierReturnResultV1.Recorded(updated))
                ?: return refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)

            val stockCustody = when (request.disposition) {
                LocalSupplierReplacementDispositionV1.RELEASED -> StockCustody.RELEASED
                LocalSupplierReplacementDispositionV1.QUARANTINE -> StockCustody.QUARANTINE
            }
            val sourceEventId = productionStockEventId("supplier-return-replacement", "${access.operationId.value}/${request.replacementReceiptId.value}")
            val creditResult: LocalStockReplacementCreditResult = try {
                access.creditReplacementStock(
                    skuId = current.skuId,
                    warehouseId = request.warehouseId,
                    quantity = request.quantity,
                    value = request.replacementCost,
                    custody = stockCustody,
                    lotId = request.lotId,
                    serialId = request.serialId,
                    serialCode = request.serialCode,
                    expiresAt = request.expiresAt,
                    enforceSkuTrackingAndExpiry = enforceReplacementSkuRules,
                    sourceEventId = sourceEventId,
                    sliceOwnerId = request.replacementReceiptId,
                )
            } catch (rejected: LocalStockRejected) {
                return when (rejected.failure) {
                    LocalStockFailure.BOUND_EXCEEDED -> refuse(LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED)
                    LocalStockFailure.WAREHOUSE_UNAVAILABLE -> refuse(LocalSupplierReturnRefusalV1.WAREHOUSE_REQUIRED)
                    LocalStockFailure.STALE_REVISION -> refuse(LocalSupplierReturnRefusalV1.STALE_REVISION)
                    LocalStockFailure.INSUFFICIENT_STOCK,
                    LocalStockFailure.STOCK_MISSING -> refuse(LocalSupplierReturnRefusalV1.INSUFFICIENT_AVAILABLE_STOCK)
                    LocalStockFailure.INVALID_UNIT,
                    LocalStockFailure.INVALID_LOT,
                    LocalStockFailure.INVALID_SERIAL,
                    LocalStockFailure.INVALID_QUANTITY,
                    LocalStockFailure.ITEM_UNAVAILABLE,
                    LocalStockFailure.SOURCE_ALREADY_USED,
                    LocalStockFailure.SERIAL_WORKFLOW_REQUIRED,
                    LocalStockFailure.SERIAL_REGISTRATION_REQUIRED,
                    LocalStockFailure.INSPECTION_REQUIRED,
                    LocalStockFailure.BASIS_UNAVAILABLE,
                    LocalStockFailure.BASIS_EXPIRED,
                    LocalStockFailure.ALLOWANCE_EXCEEDED,
                    LocalStockFailure.UNSAFE_STOCK,
                    LocalStockFailure.COUNT_REQUIRES_RECOUNT,
                    LocalStockFailure.COUNT_SURPLUS_REQUIRES_APPROVAL,
                    LocalStockFailure.OPENING_ALREADY_ESTABLISHED,
                    LocalStockFailure.ORIGINAL_RECEIPT_REQUIRED,
                    LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE,
                    LocalStockFailure.INVALID_STATE -> refuse(LocalSupplierReturnRefusalV1.INVALID_UNIT_OR_SERIAL)
                    LocalStockFailure.MALFORMED,
                    LocalStockFailure.NON_CANONICAL,
                    LocalStockFailure.STORAGE_INCONSISTENT,
                    LocalStockFailure.PRODUCER_UNAVAILABLE,
                    LocalStockFailure.AUTHORITY_UNAVAILABLE,
                    LocalStockFailure.WRONG_SCOPE -> throw rejected
                }
            }

            val writes = buildList {
                add(
                    AggregateChange(
                        returnKey,
                        existingRow.revision,
                        LocalSupplierReturnCodec.SCHEMA,
                        recordPayload,
                    ),
                )
                creditResult.serialDocumentWrite?.let { add(it) }
            }
            LocalStockProductionPlanOutcome.Apply(
                LocalStockProductionCompanionResult(
                    result = resultPayload,
                    companionWrites = writes,
                    companionClaims = listOf(
                        ClaimChange.Acquire(
                            LocalSupplierReturnCodec.replacementClaim(request.replacementReceiptId),
                            request.supplierReturnId,
                        ),
                    ),
                    companionResources = companionResources + creditResult.resources,
                    effectId = request.supplierReturnId,
                ),
            )
        }
    }
}

public class LocalSupplierReturnServices(
    stock: LocalStockRepository,
) {
    @Suppress("UNUSED_PARAMETER")
    public constructor(configuration: LocalConfigurationRepository, stock: LocalStockRepository) : this(stock)

    public val commands: List<MasterCommandHandler> = listOf(LocalSupplierReturnCommandHandler(stock))
    public val reads: List<MasterReadHandler> = listOf(LocalSupplierReturnReadHandler())
    public val history: RuntimeHistoryBusinessProducer = LocalSupplierReturnHistoryProducer(stock)
}

public class LocalSupplierReturnCommandHandler(
    private val stock: LocalStockRepository,
) : MasterStreamingCommandHandler,
    LocalMasterRpcRetainedResultAccessProvider,
    MasterRetainedResultDisclosureProvider {
    @Suppress("UNUSED_PARAMETER")
    public constructor(configuration: LocalConfigurationRepository, stock: LocalStockRepository) : this(stock)
    override public val key: CommandKey = LocalSupplierReturnCodec.COMMAND
    override public val writableKinds: Set<String> =
        StockRelationalKindsV2.all - StockRelationalKindsV2.ACTIVATION + setOf(
            LocalStockStoreProfile.SERIAL_ORIGIN,
            LocalSupplierReturnCodec.KIND,
            LocalSupplierReturnCodec.RECEIPT_PROGRESS_KIND,
            LocalSupplierReturnCodec.CASE_PROGRESS_KIND,
        )
    override public val claimNamespaces: Set<String> =
        LocalStockStoreProfile.inventoryClaimNamespaces + setOf(
            LocalStockStoreProfile.SERIAL_ID_CLAIM,
            LocalStockStoreProfile.SERIAL_CODE_CLAIM,
            LocalSupplierReturnCodec.CLAIM_NAMESPACE,
        )

    override public fun normalize(input: StoredBytes): StoredBytes = LocalSupplierReturnCodec.normalize(input)

    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    override public fun retainedResultDisclosureRequirements(
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalSupplierReturnCodec.decode(normalized)
        val base = supplierReturnRequirement(context.scope, request, context.operationId, context.semanticDigest)
        return listOf(supplierReturnCostRequirement(context.scope, base))
    }

    override public fun rpcRetainedResultRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(supportsRpcWorkflow(profile, normalized) && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalSupplierReturnCodec.decode(normalized)
        val base = supplierReturnRequirement(context.scope, request, context.operationId, context.semanticDigest)
        return listOf(base, supplierReturnCostRequirement(context.scope, base))
    }

    override public suspend fun prepare(
        normalized: StoredBytes,
        view: CommandReadView,
        context: CommandContext,
    ): PreparedStreamingMutation {
        check(context.scope == view.scope && context.key == key && normalize(normalized) == normalized &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalSupplierReturnCodec.decode(normalized)
        val req = supplierReturnRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val costReq = supplierReturnCostRequirement(context.scope, req)
        val resources = supplierReturnResources(request, context.originalActorId)
        return object : PreparedStreamingMutation() {
            override val requirement: AuthorizationRequirement = req
            override val additionalRequirements: List<AuthorizationRequirement> = listOf(costReq)
            override val affectedResources: Set<RecoveryResourceKey> = resources
            override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(
                RecoveryResourceKind.STOCK,
                RecoveryResourceKind.PURCHASE_CUSTODY,
                RecoveryResourceKind.SUPPLIER_SETTLEMENT,
                RecoveryResourceKind.AUTHORIZATION,
            )
            override val allowsActionApproval: Boolean = false
            override fun supportsRecordedRejection(rejection: StreamedMutationDecision.Reject): Boolean =
                rejection.code == LocalSupplierReturnCodec.REFUSED_CODE

            override suspend fun propose(
                authorization: AuthorizedAction,
                recordedAt: UtcInstant,
                sink: StreamedCommandSink,
            ): StreamedMutationDecision {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return stock.executeSupplierReturn(view, context, normalized, sink, recordedAt) { access ->
                    planSupplierReturn(access, request)
                }
            }
        }
    }
}

public class LocalSupplierReturnCompositeVerifier() : LocalStockRelationalCompositeVerifier {
    @Suppress("UNUSED_PARAMETER")
    public constructor(configuration: LocalConfigurationRepository) : this()
    override public val commands: Set<CommandKey> = setOf(LocalSupplierReturnCodec.COMMAND)
    override public val requiresStandardStockTransitions: Boolean = false

    override public suspend fun requireOriginalSource(
        original: RetainedOriginalV2,
        observation: StreamedSourceObservationV2.Aggregate,
    ) {
        // Companion sources (configuration, receipts, return cases, supplier returns) are verified by digest/schema.
    }

    override public suspend fun requireComplete(
        original: RetainedStreamedCommand,
        stock: LocalStockRelationalInspection,
    ) {
        val producer = original.identity.producer
        check(producer.command == LocalSupplierReturnCodec.COMMAND &&
            stock.operationId == producer.operationId &&
            stock.scope == original.identity.scope &&
            stock.recordedAt == original.identity.recordedAt &&
            LocalSupplierReturnCodec.normalize(original.normalized) == original.normalized &&
            semanticDigest(original.identity.scope, producer.originalActorId, producer.command, original.normalized) == producer.semanticDigest)
        val request = LocalSupplierReturnCodec.decode(original.normalized)
        val isDispatch = request is LocalSupplierReturnRequestV1.Dispatch
        var useLegacyResources = false
        var allowLegacyWildcard = false
        var enforceReplacementSkuRules = true
        if (request is LocalSupplierReturnRequestV1.ReceiveReplacement) {
            var observedSku = false
            original.frames { frame ->
                val source = (frame as? RetainedCommandFrameV2.Source)?.value
                val key = when (source) {
                    is StreamedSourceObservationV2.Current -> source.key
                    is StreamedSourceObservationV2.Aggregate -> source.key
                    is StreamedSourceObservationV2.CurrentAbsent -> source.key
                    else -> null
                }
                if (key?.kind == LocalConfigurationProfile.SKU) observedSku = true
            }
            if (request.expiresAt != null) check(observedSku)
            enforceReplacementSkuRules = observedSku
        }
        if (request is LocalSupplierReturnRequestV1.Dispatch) {
            val custody = when (request.custodyBasis) {
                LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED -> StockCustody.RELEASED
                LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE -> StockCustody.QUARANTINE
                LocalSupplierReturnCustodyBasisV1.REJECTED_SUPPLIER_OWNED -> StockCustody.REJECTED_HELD
                LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION -> null
            }
            val exactPositionKey = custody?.let { c ->
                val ownership = if (request.custodyBasis == LocalSupplierReturnCustodyBasisV1.REJECTED_SUPPLIER_OWNED) {
                    StockOwnership.SupplierOwned(request.supplierId)
                } else StockOwnership.CompanyOwned
                LocalStockRelationalProfileV2.positionKey(
                    StockPositionKey(
                        StockPoolKey(
                            InventoryScope(original.identity.scope.companyId, original.identity.scope.branchId),
                            request.skuId,
                            request.warehouseId,
                            ownership,
                        ),
                        lotId = request.lotId,
                        custody = c,
                        serialId = request.serialId,
                    ),
                )
            }
            val checkLegacyWildcard = exactPositionKey != null && (request.lotId == null || request.serialId == null)
            val requiredCustomerResources = if (request.custodyBasis == LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION &&
                (request.lotId != null || request.serialId != null)
            ) {
                buildSet {
                    request.lotId?.let { add(RecoveryResourceKey(RecoveryResourceKind.STOCK, it)) }
                    request.serialId?.let { add(RecoveryResourceKey(RecoveryResourceKind.STOCK, it)) }
                }
            } else emptySet()
            if (checkLegacyWildcard || requiredCustomerResources.isNotEmpty()) {
                val observedCustomerResources = mutableSetOf<RecoveryResourceKey>()
                original.frames { frame ->
                    when (frame) {
                        is RetainedCommandFrameV2.Resource -> {
                            if (frame.value in requiredCustomerResources) observedCustomerResources += frame.value
                        }
                        is RetainedCommandFrameV2.Write -> {
                            if (checkLegacyWildcard &&
                                frame.value.key.kind == StockRelationalKindsV2.POSITION &&
                                frame.value.key != exactPositionKey
                            ) {
                                allowLegacyWildcard = true
                            }
                        }
                        is RetainedCommandFrameV2.Source -> {
                            if (checkLegacyWildcard) {
                                val range = frame.value as? StreamedSourceObservationV2.StockRange
                                val members = range?.query as? StockQueryV2.PositionMembers
                                if (members != null && members.positionId != checkNotNull(exactPositionKey).id) {
                                    allowLegacyWildcard = true
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                if (requiredCustomerResources.isNotEmpty() && observedCustomerResources != requiredCustomerResources) {
                    useLegacyResources = true
                }
            }
        }
        requireSupplierReturnStockProducer(original, stock) { access ->
            planSupplierReturn(
                access,
                request,
                legacyPre539 = isDispatch,
                allowLegacyUnfilteredLotOrSerial = allowLegacyWildcard,
                useLegacyResources = useLegacyResources,
                enforceReplacementSkuRules = enforceReplacementSkuRules,
            )
        }
    }
}

public class LocalSupplierReturnReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalSupplierReturnCodec.QUERY

    override public fun normalize(input: StoredBytes): StoredBytes =
        LocalSupplierReturnCodec.encodeQuery(LocalSupplierReturnCodec.decodeQuery(input))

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
        val query = LocalSupplierReturnCodec.decodeQuery(normalized)
        val targetId = query.supplierReturnId ?: context.scope.branchId
        val required = buildList {
            add(
                AuthorizationRequirement(
                    Permission(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM),
                    context.scope,
                    ActionBinding(targetId, Revision(0), context.semanticDigest, null, "supplier.return.read"),
                ),
            )
            add(
                AuthorizationRequirement(
                    Permission(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
                    context.scope,
                    ActionBinding(targetId, Revision(0), context.semanticDigest, null, "supplier.return.qty_read"),
                ),
            )
            if (query.includeCosts) {
                add(
                    AuthorizationRequirement(
                        Permission(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM),
                        context.scope,
                        ActionBinding(targetId, Revision(0), context.semanticDigest, null, "supplier.return.cost_read"),
                    ),
                )
            }
        }
        suspend fun loadOne(id: DomainId): LocalSupplierReturnV1? {
            val row = view.aggregate(LocalSupplierReturnCodec.key(id))
            val claim = view.claim(LocalSupplierReturnCodec.idClaim(id))
            check((row == null) == (claim == null)) { "Supplier return row/claim mismatch" }
            if (row == null) return null
            check(row.schema == LocalSupplierReturnCodec.SCHEMA && claim == id && row.digest == sha256(row.payload.copyBytes()))
            val rec = LocalSupplierReturnCodec.decodeRecord(row.payload)
            check(rec.scope == context.scope && rec.supplierReturn.supplierReturnId == id && rec.supplierReturn.revision == row.revision)
            return if (query.includeCosts) rec.supplierReturn else rec.supplierReturn.withoutCosts()
        }
        val page = if (query.supplierReturnId != null) {
            LocalSupplierReturnPageV1(query, listOfNotNull(loadOne(query.supplierReturnId)), null)
        } else {
            val keyPage = view.aggregateKeys(LocalSupplierReturnCodec.KIND, query.after, query.limit)
            val items = mutableListOf<LocalSupplierReturnV1>()
            var nextAfter: DomainId? = keyPage.nextAfter
            val baseOverhead = LocalSupplierReturnCodec.encodedPageByteSize(
                LocalSupplierReturnPageV1(query, emptyList(), keyPage.nextAfter ?: context.scope.branchId),
            )
            var usedBytes = baseOverhead
            for (aggKey in keyPage.keys) {
                val item = loadOne(aggKey.id) ?: error("Supplier return aggregate vanished")
                val itemBytes = LocalSupplierReturnCodec.encodedItemByteSize(item) + 1
                if (items.isNotEmpty() && usedBytes + itemBytes > LocalSupplierReturnCodec.MAX_OUTPUT_BYTES) {
                    nextAfter = items.last().supplierReturnId
                    break
                }
                items += item
                usedBytes += itemBytes
            }
            LocalSupplierReturnPageV1(query, items, nextAfter)
        }
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == required.size && authorizations.indices.all { i ->
                    authorizations[i].principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                        authorizations[i].isBoundTo(required[i], context.actorId)
                })
                return LocalSupplierReturnCodec.encodePage(page)
            }
        }
    }
}

public class LocalSupplierReturnHistoryProducer(
    private val stock: LocalStockRepository,
) : RuntimeHistoryBusinessProducer {
    @Suppress("UNUSED_PARAMETER")
    public constructor(configuration: LocalConfigurationRepository, stock: LocalStockRepository) : this(stock)
    override public val commands: Set<CommandKey> = setOf(LocalSupplierReturnCodec.COMMAND)

    override public suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        if (command.command != LocalSupplierReturnCodec.COMMAND ||
            command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND
        ) return false
        val request = LocalSupplierReturnCodec.decode(command.normalized)
        check(LocalSupplierReturnCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val req = supplierReturnRequirement(command.scope, request, command.operationId, command.semanticDigest)
        command.requireRequirement(req)
        return when (val original = command.original) {
            is RetainedOriginalV2.Streamed -> {
                stock.requireHistoricalRelationalProducer(command)
                if (request is LocalSupplierReturnRequestV1.ReceiveReplacement) {
                    val beforeRow = checkNotNull(command.aggregateSource(LocalSupplierReturnCodec.key(request.supplierReturnId))).row
                    val beforeReturn = LocalSupplierReturnCodec.decodeRecord(beforeRow.payload).supplierReturn
                    val sourceEventId = productionStockEventId(
                        "supplier-return-replacement",
                        "${command.operationId.value}/${request.replacementReceiptId.value}",
                    )
                    requireReplacementArrivalAbsentBefore(
                        command = command,
                        skuId = beforeReturn.skuId,
                        lotId = request.lotId,
                        serialId = request.serialId,
                        serialCode = request.serialCode,
                        sourceEventId = sourceEventId,
                        sliceOwnerId = request.replacementReceiptId,
                    )
                }
                true
            }
            is RetainedOriginalV2.Legacy -> {
                val retained = original.evidence
                if (retained.committed || retained.nativeOriginalProvenance != null) return false
                check(retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty())
                val canBePre539Refusal = when (request) {
                    is LocalSupplierReturnRequestV1.Dispatch -> true
                    is LocalSupplierReturnRequestV1.ReceiveReplacement -> request.serialCode == null
                    else -> false
                }
                val strictOutcome = planSupplierReturn(
                    stock.historicalProductionAccess(command, legacyPre539 = false),
                    request,
                    legacyPre539 = false,
                )
                if (strictOutcome is LocalStockProductionPlanOutcome.Reject &&
                    strictOutcome.code == retained.code &&
                    strictOutcome.result == retained.result
                ) {
                    val legacyResources = if (canBePre539Refusal) {
                        legacyPre539SupplierReturnResources(request, command.actorId)
                    } else null
                    command.requireSupplierReturnRejection(
                        ProposedOutcome.Reject(strictOutcome.code, strictOutcome.result),
                        supplierReturnResources(request, command.actorId),
                        legacyResources = legacyResources,
                    )
                    return true
                }
                val pre565Outcome = planSupplierReturn(
                    stock.historicalProductionAccess(command, legacyPre539 = false, allowHistoricalPre565SupersededConflict = true),
                    request,
                    legacyPre539 = false,
                )
                if (pre565Outcome is LocalStockProductionPlanOutcome.Reject &&
                    pre565Outcome.code == retained.code &&
                    pre565Outcome.result == retained.result
                ) {
                    val legacyResources = if (canBePre539Refusal) {
                        legacyPre539SupplierReturnResources(request, command.actorId)
                    } else null
                    command.requireSupplierReturnRejection(
                        ProposedOutcome.Reject(pre565Outcome.code, pre565Outcome.result),
                        supplierReturnResources(request, command.actorId),
                        legacyResources = legacyResources,
                    )
                    return true
                }
                if (request is LocalSupplierReturnRequestV1.ReceiveReplacement && request.expiresAt == null) {
                    val preSkuOutcome = planSupplierReturn(
                        stock.historicalProductionAccess(command, legacyPre539 = false),
                        request,
                        legacyPre539 = false,
                        enforceReplacementSkuRules = false,
                    )
                    if (preSkuOutcome is LocalStockProductionPlanOutcome.Reject &&
                        preSkuOutcome.code == retained.code &&
                        preSkuOutcome.result == retained.result
                    ) {
                        val legacyResources = if (canBePre539Refusal) {
                            legacyPre539SupplierReturnResources(request, command.actorId)
                        } else null
                        command.requireSupplierReturnRejection(
                            ProposedOutcome.Reject(preSkuOutcome.code, preSkuOutcome.result),
                            supplierReturnResources(request, command.actorId),
                            legacyResources = legacyResources,
                        )
                        return true
                    }
                }
                if (!canBePre539Refusal) return false
                val legacyOutcome = planSupplierReturn(
                    stock.historicalProductionAccess(command, legacyPre539 = true),
                    request,
                    legacyPre539 = true,
                    enforceReplacementSkuRules = false,
                )
                val legacyRejected = legacyOutcome as? LocalStockProductionPlanOutcome.Reject ?: return false
                command.requireSupplierReturnRejection(
                    ProposedOutcome.Reject(legacyRejected.code, legacyRejected.result),
                    legacyPre539SupplierReturnResources(request, command.actorId),
                )
                true
            }
        }
    }
}
