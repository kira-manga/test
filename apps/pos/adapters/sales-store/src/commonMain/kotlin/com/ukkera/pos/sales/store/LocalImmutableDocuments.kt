package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.pricing.PricingSnapshot
import com.ukkera.pos.pricing.StoredPricingSnapshotCodec
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.FoodCurrentUnpaidPayable
import com.ukkera.pos.sales.FoodPreparationStatus
import com.ukkera.pos.sales.PaidSale
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Immutable original document identity, complete content, and durable marked reprints (LF-UI-05, #33, #182–#184).
 *
 * - Distinguishes UNPAID_CHECK, PAID_RECEIPT, and REFUND_DOCUMENT strictly.
 * - Reads ONLY immutable committed sources (PaidSale, Order, AcceptedReturn); NEVER substitutes
 *   mutable current catalog labels or remaining return entitlement for original sold quantities/values.
 * - Keeps fiscal status strictly separate from payment/receipt completion.
 * - Marked reprints assign monotonic copy numbers (1, 2, 3...) and record print outcomes
 *   (ATTESTED_PRINTED, PRINT_FAILED, OUTCOME_UNKNOWN) without ever reversing, voiding, or
 *   recreating the underlying sale, refund, cash, or stock state.
 */
@Serializable
public enum class LocalDocumentKindV1 { UNPAID_CHECK, PAID_RECEIPT, REFUND_DOCUMENT }

@Serializable
public enum class LocalDocumentFiscalStatusV1 {
    /** Local POS receipt/refund only; not submitted to a fiscal authority. */
    NOT_SUBMITTED_LOCAL_ONLY,
    QUEUED_FOR_FISCAL,
    FISCAL_CONFIRMED,
}

@Serializable
public enum class LocalDocumentPrintOutcomeV1 {
    REQUESTED,
    ATTESTED_PRINTED,
    PRINT_FAILED,
    OUTCOME_UNKNOWN,
}

@Serializable
public data class LocalDocumentComponentViewV1(
    public val key: String,
    public val kind: String,
    public val amount: Money,
)

@Serializable
public data class LocalImmutableDocumentVariantV1(
    public val axis: String,
    public val value: String,
)

@Serializable
public data class LocalImmutableDocumentLineTermsV1(
    /** SIGNED_PRESENT when an immutable original return policy was captured; SIGNED_ABSENT when explicitly absent. */
    public val state: String,
    public val policyId: DomainId? = null,
    public val policyRevision: Revision? = null,
    public val categoryCode: String? = null,
    public val englishTerms: String? = null,
    public val arabicTerms: String? = null,
    public val changeOfMindReceiptWindowDays: Int? = null,
    public val defectiveReceiptWindowDays: Int? = null,
    public val defectiveResolutionDays: Int? = null,
)

@Serializable
public data class LocalImmutableDocumentLineV1(
    public val lineId: DomainId,
    public val portionId: DomainId,
    public val quantity: Quantity,
    public val payable: Money,
    public val skuId: DomainId? = null,
    public val itemCode: String? = null,
    public val itemNameEnglish: String? = null,
    public val itemNameArabic: String? = null,
    public val productNameEnglish: String? = null,
    public val productNameArabic: String? = null,
    public val unitCode: String? = null,
    public val variants: List<LocalImmutableDocumentVariantV1> = emptyList(),
    public val choiceId: DomainId? = null,
    public val modifiers: List<String> = emptyList(),
    public val itemNote: String? = null,
    public val terms: LocalImmutableDocumentLineTermsV1? = null,
    /** Index into [LocalImmutableDocumentViewV1.termsCatalog] when deduplicated at the Master. */
    public val termsIndex: Int? = null,
)

@Serializable
public data class LocalImmutableDocumentPaymentV1(
    public val attemptId: DomainId,
    public val tender: LocalTenderViewV1,
    public val amount: Money,
    public val cashReceived: Money? = null,
    public val changeGiven: Money? = null,
    public val collectorId: DomainId,
    public val cashSessionId: DomainId,
)

@Serializable
public data class LocalImmutableDocumentViewV1(
    public val kind: LocalDocumentKindV1,
    public val documentId: DomainId,
    /** Stable branch-scoped document identity label derived from kind + immutable ID. */
    public val documentNumber: String,
    public val organizationId: DomainId,
    public val companyId: DomainId,
    public val branchId: DomainId,
    public val originalCreatorId: DomainId,
    public val collectorId: DomainId? = null,
    public val cashSessionId: DomainId? = null,
    public val relatedOrderId: DomainId? = null,
    public val relatedSaleId: DomainId? = null,
    public val relatedClaimId: DomainId? = null,
    public val beforeDiscountPayable: Money,
    public val advertisedDiscount: Money,
    public val totalPayable: Money,
    public val lines: List<LocalImmutableDocumentLineV1>,
    public val components: List<LocalDocumentComponentViewV1>,
    public val payments: List<LocalImmutableDocumentPaymentV1>,
    /** Original return policy reference if present at finalization; never today's edited policy. */
    public val returnPolicySourceId: DomainId? = null,
    /** Explicit flag indicating legacy Finalize compatibility (without normalized price-source row). */
    public val legacyFinalizeProfile: Boolean = false,
    public val fiscalStatus: LocalDocumentFiscalStatusV1 = LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY,
    public val reprintCount: Long = 0L,
    /** Optional legacy field; live read observation time is carried by ReadReply.Data.observedAt so RPC change-cut digests remain deterministic. */
    public val observedAt: UtcInstant? = null,
    /** Deduplicated signed return terms referenced by [LocalImmutableDocumentLineV1.termsIndex]. */
    public val termsCatalog: List<LocalImmutableDocumentLineTermsV1> = emptyList(),
    /** Total lines on this immutable document across all Master line pages. */
    public val totalLineCount: Int = lines.size,
    public val lineOffset: Int = 0,
    public val nextLineOffset: Int? = null,
)

@Serializable
public sealed interface LocalImmutableDocumentQueryV1 {
    public val lineOffset: Int
    public val lineLimit: Int?

    public fun withLineOffset(offset: Int): LocalImmutableDocumentQueryV1

    @Serializable @SerialName("UNPAID_CHECK")
    public data class UnpaidCheck(
        public val orderId: DomainId,
        override val lineOffset: Int = 0,
        override val lineLimit: Int? = null,
    ) : LocalImmutableDocumentQueryV1 {
        init {
            require(lineOffset >= 0 && (lineLimit == null || lineLimit in 1..64))
        }
        override fun withLineOffset(offset: Int): UnpaidCheck = copy(lineOffset = offset)
    }

    @Serializable @SerialName("PAID_RECEIPT")
    public data class PaidReceipt(
        public val saleId: DomainId,
        override val lineOffset: Int = 0,
        override val lineLimit: Int? = null,
    ) : LocalImmutableDocumentQueryV1 {
        init {
            require(lineOffset >= 0 && (lineLimit == null || lineLimit in 1..64))
        }
        override fun withLineOffset(offset: Int): PaidReceipt = copy(lineOffset = offset)
    }

    @Serializable @SerialName("REFUND_DOCUMENT")
    public data class RefundDocument(
        public val saleId: DomainId,
        public val claimId: DomainId,
        public val returnId: DomainId,
        override val lineOffset: Int = 0,
        override val lineLimit: Int? = null,
    ) : LocalImmutableDocumentQueryV1 {
        init {
            require(lineOffset >= 0 && (lineLimit == null || lineLimit in 1..64))
        }
        override fun withLineOffset(offset: Int): RefundDocument = copy(lineOffset = offset)
    }
}

@Serializable
public sealed interface LocalImmutableDocumentReadResultV1 {
    @Serializable @SerialName("NOT_AVAILABLE")
    public data object NotAvailable : LocalImmutableDocumentReadResultV1
    @Serializable @SerialName("DOCUMENT")
    public data class Document(public val document: LocalImmutableDocumentViewV1) : LocalImmutableDocumentReadResultV1
}

@Serializable
public sealed interface LocalDocumentReprintRequestV1 {
    public val reprintId: DomainId

    @Serializable @SerialName("BEGIN")
    public data class Begin(
        override val reprintId: DomainId,
        public val documentKind: LocalDocumentKindV1,
        public val documentId: DomainId,
        public val relatedSaleId: DomainId? = null,
        public val relatedClaimId: DomainId? = null,
        public val reason: String,
    ) : LocalDocumentReprintRequestV1 {
        init {
            require(reason.length in 1..128 && reason.none { it.isISOControl() })
        }
    }

    @Serializable @SerialName("RECORD_OUTCOME")
    public data class RecordOutcome(
        override val reprintId: DomainId,
        public val expectedRevision: Revision,
        public val outcome: LocalDocumentPrintOutcomeV1,
        public val diagnosticCode: String? = null,
    ) : LocalDocumentReprintRequestV1 {
        init {
            require(outcome != LocalDocumentPrintOutcomeV1.REQUESTED)
            require(diagnosticCode == null || diagnosticCode.length in 1..64 && diagnosticCode.none { it.isISOControl() })
        }
    }
}

@Serializable
public data class LocalDocumentReprintViewV1(
    public val reprintId: DomainId,
    public val revision: Revision,
    public val documentKind: LocalDocumentKindV1,
    public val documentId: DomainId,
    /** Strictly monotonic copy sequence (1, 2, 3...) for this original document. */
    public val reprintSequence: Long,
    public val watermarkLabel: String,
    public val reason: String,
    public val outcome: LocalDocumentPrintOutcomeV1,
    public val diagnosticCode: String? = null,
    public val requestedByActorId: DomainId,
    public val requestedOperationId: OperationId,
    public val requestedAt: UtcInstant,
    public val outcomeRecordedByActorId: DomainId? = null,
    public val outcomeOperationId: OperationId? = null,
    public val outcomeRecordedAt: UtcInstant? = null,
)

@Serializable
public enum class LocalDocumentReprintRefusalV1 {
    REPRINT_ID_EXISTS,
    DOCUMENT_NOT_FOUND,
    UNSUPPORTED_DOCUMENT_KIND,
    REPRINT_NOT_FOUND,
    STALE_REVISION,
    OUTCOME_ALREADY_TERMINAL,
}

@Serializable
public sealed interface LocalDocumentReprintResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val reprint: LocalDocumentReprintViewV1) : LocalDocumentReprintResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalDocumentReprintRefusalV1) : LocalDocumentReprintResultV1
}

@Serializable
public data class LocalDocumentReprintQueryV1(
    public val documentKind: LocalDocumentKindV1,
    public val documentId: DomainId,
    public val offset: Int = 0,
    public val limit: Int = DEFAULT_PAGE_SIZE,
) {
    init {
        require(offset >= 0)
        require(limit in 1..MAX_PAGE_SIZE)
    }

    public companion object {
        public const val DEFAULT_PAGE_SIZE: Int = 16
        public const val MAX_PAGE_SIZE: Int = 32
    }
}

@Serializable
public data class LocalDocumentReprintPageV1(
    public val documentKind: LocalDocumentKindV1,
    public val documentId: DomainId,
    public val totalReprints: Long,
    public val reprints: List<LocalDocumentReprintViewV1>,
    public val offset: Int = 0,
    public val nextOffset: Int? = null,
)

public object LocalImmutableDocumentCodec {
    public val DOCUMENT_QUERY: ReadKey = ReadKey("sales.immutable-document.read", 1)
    public val REPRINT_COMMAND: CommandKey = CommandKey("sales.document-reprint.write", 1)
    public val REPRINT_QUERY: ReadKey = ReadKey("sales.document-reprint.read", 1)
    public const val REPRINT_KIND: String = "sales.document-reprint"
    public const val REPRINT_HEAD_KIND: String = "sales.document-reprint-head"
    public const val REPRINT_SCHEMA: String = "sales.document-reprint/v1"
    public const val REPRINT_HEAD_SCHEMA: String = "sales.document-reprint-head/v1"

    public fun readDocument(query: LocalImmutableDocumentQueryV1): ReadRequest =
        ReadRequest(DOCUMENT_QUERY, localSalesEncode(query, LocalImmutableDocumentQueryV1.serializer(), 1_024))
    public fun decodeDocumentResult(body: StoredBytes): LocalImmutableDocumentReadResultV1 =
        localSalesDecode(body, LocalImmutableDocumentReadResultV1.serializer(), 65_536)

    public fun reprintCommand(operationId: OperationId, request: LocalDocumentReprintRequestV1): MutationRequest =
        MutationRequest(operationId, REPRINT_COMMAND, encodeReprint(request))
    public fun encodeReprint(request: LocalDocumentReprintRequestV1): StoredBytes =
        localSalesEncode(request, LocalDocumentReprintRequestV1.serializer(), 4_096)
    public fun decodeReprint(body: StoredBytes): LocalDocumentReprintRequestV1 =
        localSalesDecode(body, LocalDocumentReprintRequestV1.serializer(), 4_096)
    public fun normalizeReprint(body: StoredBytes): StoredBytes = encodeReprint(decodeReprint(body))
    public fun decodeReprintResult(body: StoredBytes): LocalDocumentReprintResultV1 =
        localSalesDecode(body, LocalDocumentReprintResultV1.serializer(), 16_384)
    public fun readReprints(query: LocalDocumentReprintQueryV1): ReadRequest =
        ReadRequest(REPRINT_QUERY, localSalesEncode(query, LocalDocumentReprintQueryV1.serializer(), 1_024))
    public fun decodeReprintPage(body: StoredBytes): LocalDocumentReprintPageV1 =
        localSalesDecode(body, LocalDocumentReprintPageV1.serializer(), 65_536)

    internal fun reprintResult(value: LocalDocumentReprintResultV1): StoredBytes =
        localSalesEncode(value, LocalDocumentReprintResultV1.serializer(), 16_384)
    internal fun reprintKey(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(REPRINT_KIND, id)
    internal fun headKey(documentId: DomainId): AggregateKey = LocalSalesStoreProfile.key(REPRINT_HEAD_KIND, documentId)
    internal fun reprintClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("doc_reprint", id)
    internal fun headClaim(documentId: DomainId): ClaimKey = LocalSalesStoreProfile.unique("doc_reprint_head", documentId)
}

@Serializable
internal data class DocumentReprintRecordV1(val scope: LocalSalesScope, val view: LocalDocumentReprintViewV1)

@Serializable
internal data class DocumentReprintHeadV1(
    val scope: LocalSalesScope,
    val documentKind: LocalDocumentKindV1,
    val documentId: DomainId,
    val revision: Revision,
    val reprintIds: List<DomainId>,
)

internal fun documentNumber(kind: LocalDocumentKindV1, id: DomainId): String {
    val prefix = when (kind) {
        LocalDocumentKindV1.UNPAID_CHECK -> "CHK"
        LocalDocumentKindV1.PAID_RECEIPT -> "RCP"
        LocalDocumentKindV1.REFUND_DOCUMENT -> "RFD"
    }
    return "$prefix-${id.value.take(8).uppercase()}"
}

internal suspend fun readReprintHead(view: BusinessFactRead, documentId: DomainId): LocalSalesRow<DocumentReprintHeadV1>? =
    readReprintHeadFrom(view.scope, documentId, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readReprintHead(command: RuntimeHistoricalCommand, documentId: DomainId): LocalSalesRow<DocumentReprintHeadV1>? =
    readReprintHeadFrom(command.scope, documentId, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readReprintHeadFrom(
    scope: BranchScope,
    documentId: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claimLookup: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<DocumentReprintHeadV1>? {
    val row = aggregate(LocalImmutableDocumentCodec.headKey(documentId))
    val claim = claimLookup(LocalImmutableDocumentCodec.headClaim(documentId))
    if (row == null) {
        requireLocalSalesSource(claim == null)
        return null
    }
    requireLocalSalesSource(row.schema == LocalImmutableDocumentCodec.REPRINT_HEAD_SCHEMA && claim == documentId)
    val value = decodeLocalSalesSource(row.payload, DocumentReprintHeadV1.serializer(), 65_536)
    requireLocalSalesSource(value.scope.value() == scope && value.documentId == documentId &&
        value.revision == row.domainRevision() && value.reprintIds.size.toLong() == value.revision.value + 1L)
    return LocalSalesRow(row, value)
}

internal suspend fun readReprintRecord(view: BusinessFactRead, reprintId: DomainId): LocalSalesRow<LocalDocumentReprintViewV1>? =
    readReprintRecordFrom(view.scope, reprintId, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readReprintRecord(command: RuntimeHistoricalCommand, reprintId: DomainId): LocalSalesRow<LocalDocumentReprintViewV1>? =
    readReprintRecordFrom(command.scope, reprintId, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readReprintRecordFrom(
    scope: BranchScope,
    reprintId: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claimLookup: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalDocumentReprintViewV1>? {
    val row = aggregate(LocalImmutableDocumentCodec.reprintKey(reprintId))
    val claim = claimLookup(LocalImmutableDocumentCodec.reprintClaim(reprintId))
    if (row == null) {
        requireLocalSalesSource(claim == null)
        return null
    }
    requireLocalSalesSource(row.schema == LocalImmutableDocumentCodec.REPRINT_SCHEMA && claim == reprintId)
    val value = decodeLocalSalesSource(row.payload, DocumentReprintRecordV1.serializer(), 16_384)
    requireLocalSalesSource(value.scope.value() == scope && value.view.reprintId == reprintId &&
        value.view.revision == row.domainRevision())
    return LocalSalesRow(row, value.view)
}

internal fun reprintAuthorizationRequirement(
    scope: BranchScope,
    request: LocalDocumentReprintRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
    ownerActorId: DomainId? = null,
): AuthorizationRequirement {
    val (revision, reason) = when (request) {
        is LocalDocumentReprintRequestV1.Begin -> Revision(0) to "document.reprint.begin"
        is LocalDocumentReprintRequestV1.RecordOutcome -> request.expectedRevision to "document.reprint.outcome"
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.RETURN_RECEIPT_LOOKUP, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.reprintId, revision, semanticDigest, operationId, reason),
        owner = if (request is LocalDocumentReprintRequestV1.RecordOutcome && ownerActorId != null)
            OwnerConstraint.OwnerPrivate(ownerActorId) else OwnerConstraint.Unrestricted,
    )
}

internal fun reprintResources(reprintId: DomainId, documentId: DomainId?, actorId: DomainId): Set<RecoveryResourceKey> = buildSet {
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, reprintId))
    documentId?.let { add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, it)) }
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId))
}

internal suspend fun reprintTargetExists(view: BusinessFactRead, request: LocalDocumentReprintRequestV1.Begin): Boolean =
    reprintTargetExistsFrom(request) { view.aggregate(it) }

internal suspend fun reprintTargetExists(command: RuntimeHistoricalCommand, request: LocalDocumentReprintRequestV1.Begin): Boolean =
    reprintTargetExistsFrom(request) { command.aggregateSource(it)?.row }

private suspend fun reprintTargetExistsFrom(
    request: LocalDocumentReprintRequestV1.Begin,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
): Boolean = when (request.documentKind) {
    LocalDocumentKindV1.UNPAID_CHECK -> false
    LocalDocumentKindV1.PAID_RECEIPT ->
        aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.SALE_KIND, request.documentId)) != null ||
            aggregate(AggregateKey(LocalFoodFinancialProfileV1.SALE, request.documentId)) != null
    LocalDocumentKindV1.REFUND_DOCUMENT ->
        aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_KIND, request.documentId)) != null ||
            aggregate(AggregateKey(LocalFoodFinancialProfileV1.REFUND, request.documentId)) != null
}

internal fun proposeDocumentReprint(
    scope: BranchScope,
    actorId: DomainId,
    operationId: OperationId,
    request: LocalDocumentReprintRequestV1,
    existingReprint: LocalSalesRow<LocalDocumentReprintViewV1>?,
    head: LocalSalesRow<DocumentReprintHeadV1>?,
    targetExists: Boolean,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalDocumentReprintRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject("sales.document-reprint.refused",
            LocalImmutableDocumentCodec.reprintResult(LocalDocumentReprintResultV1.Refused(reason)))
    fun reprintWrite(view: LocalDocumentReprintViewV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalImmutableDocumentCodec.reprintKey(view.reprintId),
            before?.revision,
            LocalImmutableDocumentCodec.REPRINT_SCHEMA,
            localSalesEncode(DocumentReprintRecordV1(LocalSalesScope.from(scope), view), DocumentReprintRecordV1.serializer(), 16_384),
        )
    fun headWrite(value: DocumentReprintHeadV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalImmutableDocumentCodec.headKey(value.documentId),
            before?.revision,
            LocalImmutableDocumentCodec.REPRINT_HEAD_SCHEMA,
            localSalesEncode(value, DocumentReprintHeadV1.serializer(), 65_536),
        )

    return try {
        when (request) {
            is LocalDocumentReprintRequestV1.Begin -> when {
                existingReprint != null -> refuse(LocalDocumentReprintRefusalV1.REPRINT_ID_EXISTS)
                request.documentKind == LocalDocumentKindV1.UNPAID_CHECK ->
                    refuse(LocalDocumentReprintRefusalV1.UNSUPPORTED_DOCUMENT_KIND)
                !targetExists -> refuse(LocalDocumentReprintRefusalV1.DOCUMENT_NOT_FOUND)
                head != null && head.value.documentKind != request.documentKind ->
                    refuse(LocalDocumentReprintRefusalV1.UNSUPPORTED_DOCUMENT_KIND)
                else -> {
                    val seq = (head?.value?.reprintIds?.size ?: 0).toLong() + 1L
                    val created = LocalDocumentReprintViewV1(
                        reprintId = request.reprintId,
                        revision = Revision(0),
                        documentKind = request.documentKind,
                        documentId = request.documentId,
                        reprintSequence = seq,
                        watermarkLabel = "REPRINT COPY #$seq",
                        reason = request.reason,
                        outcome = LocalDocumentPrintOutcomeV1.REQUESTED,
                        requestedByActorId = actorId,
                        requestedOperationId = operationId,
                        requestedAt = recordedAt,
                    )
                    val nextHead = DocumentReprintHeadV1(
                        scope = LocalSalesScope.from(scope),
                        documentKind = request.documentKind,
                        documentId = request.documentId,
                        revision = head?.value?.revision?.next() ?: Revision(0),
                        reprintIds = (head?.value?.reprintIds ?: emptyList()) + request.reprintId,
                    )
                    val claims = buildList {
                        add(ClaimChange.Acquire(LocalImmutableDocumentCodec.reprintClaim(request.reprintId), request.reprintId))
                        if (head == null) add(ClaimChange.Acquire(LocalImmutableDocumentCodec.headClaim(request.documentId), request.documentId))
                    }
                    ProposedOutcome.Apply(
                        LocalImmutableDocumentCodec.reprintResult(LocalDocumentReprintResultV1.Recorded(created)),
                        listOf(reprintWrite(created, null), headWrite(nextHead, head?.stored)),
                        claims,
                    )
                }
            }
            is LocalDocumentReprintRequestV1.RecordOutcome -> when {
                existingReprint == null -> refuse(LocalDocumentReprintRefusalV1.REPRINT_NOT_FOUND)
                existingReprint.value.revision != request.expectedRevision ->
                    refuse(LocalDocumentReprintRefusalV1.STALE_REVISION)
                existingReprint.value.outcome == LocalDocumentPrintOutcomeV1.ATTESTED_PRINTED ->
                    refuse(LocalDocumentReprintRefusalV1.OUTCOME_ALREADY_TERMINAL)
                else -> {
                    val updated = existingReprint.value.copy(
                        revision = existingReprint.value.revision.next(),
                        outcome = request.outcome,
                        diagnosticCode = request.diagnosticCode,
                        outcomeRecordedByActorId = actorId,
                        outcomeOperationId = operationId,
                        outcomeRecordedAt = recordedAt,
                    )
                    ProposedOutcome.Apply(
                        LocalImmutableDocumentCodec.reprintResult(LocalDocumentReprintResultV1.Recorded(updated)),
                        listOf(reprintWrite(updated, existingReprint.stored)),
                        emptyList(),
                    )
                }
            }
        }
    } catch (_: LocalSalesWireCapacityExceeded) {
        refuse(LocalDocumentReprintRefusalV1.OUTCOME_ALREADY_TERMINAL)
    } catch (_: LocalSalesCapacityExceeded) {
        refuse(LocalDocumentReprintRefusalV1.OUTCOME_ALREADY_TERMINAL)
    }
}

/** Read-only return promise terms extracted from an immutable company-signed SKU publication. */
public data class CatalogPublicationReturnPromiseSummary(
    public val policyId: DomainId,
    public val policyRevision: Revision,
    public val categoryCode: String,
    public val englishTerms: String,
    public val arabicTerms: String,
    public val changeOfMindReceiptWindowDays: Int? = null,
    public val defectiveReceiptWindowDays: Int? = null,
    public val defectiveResolutionDays: Int? = null,
)

/** Read-only summary of an immutable (revision 1) company-signed SKU publication for document rendering. */
public data class CatalogPublicationSummary(
    public val publicationId: DomainId,
    public val skuId: DomainId,
    public val code: String,
    public val itemNameEnglish: String,
    public val itemNameArabic: String,
    public val productNameEnglish: String? = null,
    public val productNameArabic: String? = null,
    public val unitCodesByUnitId: Map<DomainId, String> = emptyMap(),
    public val variants: List<LocalImmutableDocumentVariantV1> = emptyList(),
    public val returnPromise: CatalogPublicationReturnPromiseSummary? = null,
)

/**
 * Port implemented by `adapters/catalog-store` to read ONLY the exact append-only (revision 1)
 * signed catalog publication referenced at sale/order time using the canonical catalog codec.
 * Never consults the mutable current `local.catalog.sku` record.
 */
public interface CatalogPublicationSummaryPort {
    public suspend fun readImmutablePublishedSku(
        view: CommandReadView,
        publicationId: DomainId,
        expectedSkuId: DomainId,
    ): CatalogPublicationSummary?
}

public object UnavailableCatalogPublicationSummaryPort : CatalogPublicationSummaryPort {
    override public suspend fun readImmutablePublishedSku(
        view: CommandReadView,
        publicationId: DomainId,
        expectedSkuId: DomainId,
    ): CatalogPublicationSummary? = null
}

/** Master-enforced immutable document reader for UNPAID_CHECK, PAID_RECEIPT, and REFUND_DOCUMENT. */
public class LocalImmutableDocumentReadHandler(
    private val catalogPublications: CatalogPublicationSummaryPort = UnavailableCatalogPublicationSummaryPort,
) : MasterReadHandler {
    override public val key: ReadKey = LocalImmutableDocumentCodec.DOCUMENT_QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalImmutableDocumentQueryV1.serializer(), 1_024),
            LocalImmutableDocumentQueryV1.serializer(), 1_024)
    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalImmutableDocumentQueryV1.serializer(), 1_024)
        val (action, targetId, reason) = when (query) {
            is LocalImmutableDocumentQueryV1.UnpaidCheck -> Triple(SecurityAction.ORDER_READ, query.orderId, "document.read.unpaid_check")
            is LocalImmutableDocumentQueryV1.PaidReceipt -> Triple(SecurityAction.RETURN_RECEIPT_LOOKUP, query.saleId, "document.read.paid_receipt")
            is LocalImmutableDocumentQueryV1.RefundDocument -> Triple(SecurityAction.RETURN_RECEIPT_LOOKUP, query.returnId, "document.read.refund")
        }
        val binding = ActionBinding(targetId, Revision(0), context.semanticDigest, null, reason)
        val required = listOf(
            AuthorizationRequirement(
                Permission(action, PermissionVerb.PERFORM),
                context.scope,
                binding,
                owner = if (action.ownerPrivate) OwnerConstraint.OwnerPrivate(context.actorId)
                    else OwnerConstraint.Unrestricted,
            ),
        )

        val result: LocalImmutableDocumentReadResultV1 = when (query) {
            is LocalImmutableDocumentQueryV1.UnpaidCheck -> {
                if (localSalesSourcePresent(view, LocalSalesStoreProfile.key(LocalSalesStoreProfile.ORDER_KIND, query.orderId),
                        listOf(LocalSalesStoreProfile.unique("order", query.orderId)))) {
                    val orderCut = readOrder(view, query.orderId)
                    val order = orderCut.order.value
                    if (order.ownerId != context.actorId) {
                        LocalImmutableDocumentReadResultV1.NotAvailable
                    } else {
                        val quote = order.quote
                        val enrichedLines = enrichRetailDocumentLines(
                            view = view,
                            catalogPublications = catalogPublications,
                            quoteLines = quote.lines,
                            priceSources = orderCut.priceSources?.value?.sources.orEmpty(),
                            returnPolicyCapture = orderCut.returnPolicyCapture?.value,
                        )
                        LocalImmutableDocumentReadResultV1.Document(
                            LocalImmutableDocumentViewV1(
                                kind = LocalDocumentKindV1.UNPAID_CHECK,
                                documentId = order.id,
                                documentNumber = documentNumber(LocalDocumentKindV1.UNPAID_CHECK, order.id),
                                organizationId = view.scope.organizationId,
                                companyId = view.scope.companyId,
                                branchId = view.scope.branchId,
                                originalCreatorId = order.originalCreatorId,
                                collectorId = null,
                                cashSessionId = null,
                                relatedOrderId = order.id,
                                beforeDiscountPayable = quote.beforeDiscountPayable,
                                advertisedDiscount = quote.advertisedDiscount,
                                totalPayable = quote.payable,
                                lines = enrichedLines,
                                components = quote.components.map { LocalDocumentComponentViewV1(it.key, it.kind.name, it.posted) },
                                payments = emptyList(),
                                returnPolicySourceId = order.returnPolicySourceReference?.id,
                                legacyFinalizeProfile = false,
                                fiscalStatus = LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY,
                                reprintCount = 0L,
                            ),
                        )
                    }
                } else {
                    readFoodUnpaidCheckDocument(view, catalogPublications, query.orderId, context.actorId)
                        ?: LocalImmutableDocumentReadResultV1.NotAvailable
                }
            }
            is LocalImmutableDocumentQueryV1.PaidReceipt -> {
                if (returnSaleSourcePresent(view, query.saleId)) {
                    // Read the immutable original PaidSale source directly, independent of remaining entitlement.
                    val saleCut = readReturnSaleSource(view, query.saleId)
                    val sale: PaidSale = saleCut.sale.value
                    val legacyProfile = saleCut.priceSources?.value?.normalizedStock != true
                    val reprints = readReprintHead(view, query.saleId)?.value?.reprintIds?.size?.toLong() ?: 0L
                    val quote = sale.quote
                    val enrichedLines = enrichRetailDocumentLines(
                        view = view,
                        catalogPublications = catalogPublications,
                        quoteLines = quote.lines,
                        priceSources = saleCut.priceSources?.value?.sources.orEmpty(),
                        returnPolicyCapture = saleCut.returnPolicyCapture?.value,
                    )
                    LocalImmutableDocumentReadResultV1.Document(
                        LocalImmutableDocumentViewV1(
                            kind = LocalDocumentKindV1.PAID_RECEIPT,
                            documentId = sale.id,
                            documentNumber = documentNumber(LocalDocumentKindV1.PAID_RECEIPT, sale.id),
                            organizationId = view.scope.organizationId,
                            companyId = view.scope.companyId,
                            branchId = view.scope.branchId,
                            originalCreatorId = sale.originalCreatorId,
                            collectorId = sale.collectorId,
                            cashSessionId = sale.collectingSessionId,
                            relatedOrderId = sale.orderId,
                            relatedSaleId = sale.id,
                            beforeDiscountPayable = quote.beforeDiscountPayable,
                            advertisedDiscount = quote.advertisedDiscount,
                            totalPayable = quote.payable,
                            lines = enrichedLines,
                            components = quote.components.map { LocalDocumentComponentViewV1(it.key, it.kind.name, it.posted) },
                            payments = sale.payments.map { p ->
                                LocalImmutableDocumentPaymentV1(
                                    attemptId = p.attemptId,
                                    tender = tenderView(p.tender),
                                    amount = p.amount,
                                    cashReceived = p.cashReceived,
                                    changeGiven = p.changeGiven,
                                    collectorId = p.collectorId,
                                    cashSessionId = p.cashSessionId,
                                )
                            },
                            returnPolicySourceId = sale.returnPolicySourceReference?.id,
                            legacyFinalizeProfile = legacyProfile,
                            fiscalStatus = LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY,
                            reprintCount = reprints,
                        ),
                    )
                } else {
                    readFoodPaidReceiptDocument(view, catalogPublications, query.saleId)
                        ?: LocalImmutableDocumentReadResultV1.NotAvailable
                }
            }
            is LocalImmutableDocumentQueryV1.RefundDocument -> {
                if (!localSalesSourcePresent(view, LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_KIND, query.returnId),
                        listOf(LocalSalesStoreProfile.unique("accepted_return", query.returnId)))) {
                    readFoodRefundDocument(view, catalogPublications, query.returnId)
                        ?: LocalImmutableDocumentReadResultV1.NotAvailable
                } else {
                    val accepted = readAcceptedReturn(view, query.saleId, query.claimId, query.returnId).accepted.value
                    val saleCut = readReturnSaleSource(view, query.saleId)
                    val sale = saleCut.sale.value
                    val legacyProfile = saleCut.priceSources?.value?.normalizedStock != true
                    val origLine = sale.quote.lines.singleOrNull { it.portionId == accepted.portionId }
                    val enrichedOrigLines = if (origLine != null) {
                        enrichRetailDocumentLines(
                            view = view,
                            catalogPublications = catalogPublications,
                            quoteLines = listOf(origLine),
                            priceSources = saleCut.priceSources?.value?.sources.orEmpty(),
                            returnPolicyCapture = saleCut.returnPolicyCapture?.value,
                        ).map { line ->
                            line.copy(quantity = accepted.quantity, payable = accepted.originalPayable)
                        }
                    } else emptyList()
                    val reprints = readReprintHead(view, query.returnId)?.value?.reprintIds?.size?.toLong() ?: 0L
                    val zero = Money(accepted.originalPayable.currency, 0L)
                    LocalImmutableDocumentReadResultV1.Document(
                        LocalImmutableDocumentViewV1(
                            kind = LocalDocumentKindV1.REFUND_DOCUMENT,
                            documentId = accepted.id,
                            documentNumber = documentNumber(LocalDocumentKindV1.REFUND_DOCUMENT, accepted.id),
                            organizationId = view.scope.organizationId,
                            companyId = view.scope.companyId,
                            branchId = view.scope.branchId,
                            originalCreatorId = sale.originalCreatorId,
                            collectorId = sale.collectorId,
                            cashSessionId = sale.collectingSessionId,
                            relatedOrderId = sale.orderId,
                            relatedSaleId = accepted.saleId,
                            relatedClaimId = accepted.claimId,
                            beforeDiscountPayable = accepted.originalPayable,
                            advertisedDiscount = zero,
                            totalPayable = accepted.originalPayable,
                            lines = enrichedOrigLines,
                            components = accepted.components.map { LocalDocumentComponentViewV1(it.key, it.kind.name, it.amount) },
                            payments = accepted.attempts.mapNotNull { attempt ->
                                attempt.refund?.let { r ->
                                    LocalImmutableDocumentPaymentV1(
                                        attemptId = attempt.id,
                                        tender = tenderView(r.tender),
                                        amount = r.amount,
                                        cashReceived = null,
                                        changeGiven = null,
                                        collectorId = r.payingActorId,
                                        cashSessionId = r.payingCashSessionId,
                                    )
                                }
                            },
                            returnPolicySourceId = sale.returnPolicySourceReference?.id,
                            legacyFinalizeProfile = legacyProfile,
                            fiscalStatus = LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY,
                            reprintCount = reprints,
                        ),
                    )
                }
            }
        }

        val paginatedResult: LocalImmutableDocumentReadResultV1 = when (result) {
            LocalImmutableDocumentReadResultV1.NotAvailable -> result
            is LocalImmutableDocumentReadResultV1.Document ->
                LocalImmutableDocumentReadResultV1.Document(
                    paginateImmutableDocument(result.document, query.lineOffset, query.lineLimit),
                )
        }

        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(paginatedResult, LocalImmutableDocumentReadResultV1.serializer(), 65_536)
            }
        }
    }
}

/** Master-enforced marked reprint command handler; writes ONLY reprint audit records, never money/stock. */
public class LocalDocumentReprintHandler : MasterCommandHandler, LocalMasterRpcRetainedResultAccessProvider {
    override public val key: CommandKey = LocalImmutableDocumentCodec.REPRINT_COMMAND
    override public val writableKinds: Set<String> = setOf(LocalImmutableDocumentCodec.REPRINT_KIND, LocalImmutableDocumentCodec.REPRINT_HEAD_KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalImmutableDocumentCodec.normalizeReprint(input)
    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { LocalImmutableDocumentCodec.normalizeReprint(normalized) == normalized }.getOrDefault(false)

    override public fun rpcRetainedResultRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(supportsRpcWorkflow(profile, normalized) && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalImmutableDocumentCodec.decodeReprint(normalized)
        return listOf(reprintAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest))
    }

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalImmutableDocumentCodec.decodeReprint(normalized)
        val existingReprint: LocalSalesRow<LocalDocumentReprintViewV1>?
        val docId: DomainId?
        val head: LocalSalesRow<DocumentReprintHeadV1>?
        val targetExists: Boolean
        try {
            existingReprint = readReprintRecord(view, request.reprintId)
            docId = when (request) {
                is LocalDocumentReprintRequestV1.Begin -> request.documentId
                is LocalDocumentReprintRequestV1.RecordOutcome -> existingReprint?.value?.documentId
            }
            head = docId?.let { readReprintHead(view, it) }
            targetExists = if (request is LocalDocumentReprintRequestV1.Begin) reprintTargetExists(view, request) else true
        } catch (_: LocalSalesSourceUnavailable) {
            val req = reprintAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest, context.originalActorId)
            val res = reprintResources(request.reprintId, (request as? LocalDocumentReprintRequestV1.Begin)?.documentId, context.originalActorId)
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = res
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    ProposedOutcome.Reject("sales.document-reprint.refused",
                        LocalImmutableDocumentCodec.reprintResult(LocalDocumentReprintResultV1.Refused(
                            if (request is LocalDocumentReprintRequestV1.Begin) LocalDocumentReprintRefusalV1.DOCUMENT_NOT_FOUND
                            else LocalDocumentReprintRefusalV1.REPRINT_NOT_FOUND,
                        )))
            }
        }
        val ownerActorId = if (request is LocalDocumentReprintRequestV1.RecordOutcome)
            existingReprint?.value?.requestedByActorId ?: context.originalActorId else null
        val req = reprintAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest, ownerActorId)
        val res = reprintResources(request.reprintId, docId, context.originalActorId)
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = res
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return proposeDocumentReprint(context.scope, context.originalActorId, context.operationId,
                    request, existingReprint, head, targetExists, recordedAt)
            }
        }
    }
}

/** Master-enforced reader for all marked reprints of an immutable document. */
public class LocalDocumentReprintReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalImmutableDocumentCodec.REPRINT_QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalDocumentReprintQueryV1.serializer(), 1_024),
            LocalDocumentReprintQueryV1.serializer(), 1_024)
    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            runCatching { normalize(normalized) == normalized }.getOrDefault(false)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalDocumentReprintQueryV1.serializer(), 1_024)
        val head = readReprintHead(view, query.documentId)?.value
        val allIds = if (head != null && head.documentKind == query.documentKind) head.reprintIds else emptyList()
        val total = allIds.size
        val start = query.offset.coerceAtMost(total)
        val maxEnd = (start + query.limit).coerceAtMost(total)
        val selectedReprints = mutableListOf<LocalDocumentReprintViewV1>()
        var end = start
        for (idx in start until maxEnd) {
            val rec = readReprintRecord(view, allIds[idx])?.value
            if (rec == null) {
                end = idx + 1
                continue
            }
            val candidate = selectedReprints + rec
            val candidateNext = if (idx + 1 < total) idx + 1 else null
            val candidatePage = LocalDocumentReprintPageV1(
                documentKind = query.documentKind,
                documentId = query.documentId,
                totalReprints = total.toLong(),
                reprints = candidate,
                offset = start,
                nextOffset = candidateNext,
            )
            val encodedSize = runCatching {
                localSalesEncode(candidatePage, LocalDocumentReprintPageV1.serializer(), 65_536).size
            }.getOrNull()
            if ((encodedSize == null || encodedSize > MAX_REPRINT_PAGE_TARGET_BYTES) && selectedReprints.isNotEmpty()) {
                break
            }
            selectedReprints += rec
            end = idx + 1
        }
        val nextOffset = if (end < total) end else null
        val binding = ActionBinding(query.documentId, Revision(0), context.semanticDigest, null, "document.reprint.read")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.RETURN_RECEIPT_LOOKUP, PermissionVerb.PERFORM), context.scope, binding))
        val page = LocalDocumentReprintPageV1(
            documentKind = query.documentKind,
            documentId = query.documentId,
            totalReprints = total.toLong(),
            reprints = selectedReprints,
            offset = start,
            nextOffset = nextOffset,
        )
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(page, LocalDocumentReprintPageV1.serializer(), 65_536)
            }
        }
    }
}

private suspend fun enrichRetailDocumentLines(
    view: CommandReadView,
    catalogPublications: CatalogPublicationSummaryPort,
    quoteLines: List<com.ukkera.pos.pricing.PricedLineSnapshot>,
    priceSources: List<LocalSalesPriceSourceV2>,
    returnPolicyCapture: LocalSalesReturnPolicyCaptureV2?,
): List<LocalImmutableDocumentLineV1> {
    val priceSourceByPortion = priceSources.associateBy { it.portionId }
    val policyPortionByPortion = returnPolicyCapture?.input?.portions.orEmpty().associateBy { it.portionId }
    val policyPubById = returnPolicyCapture?.input?.publications.orEmpty().associateBy { it.publicationId }
    val pubCache = HashMap<DomainId, CatalogPublicationSummary?>()

    suspend fun publishedSku(publicationId: DomainId, skuId: DomainId): CatalogPublicationSummary? =
        if (pubCache.containsKey(publicationId)) pubCache[publicationId]
        else catalogPublications.readImmutablePublishedSku(view, publicationId, skuId).also { pubCache[publicationId] = it }

    return quoteLines.map { line ->
        val source = priceSourceByPortion[line.portionId]
        val pub = source?.let { publishedSku(it.companyPublicationId, it.skuId) }
        val policyPortion = policyPortionByPortion[line.portionId]
        val policyPub = policyPortion?.let { policyPubById[it.publicationId] }
        val termsPub = if (policyPub != null && policyPub.publicationId != source?.companyPublicationId) {
            publishedSku(policyPub.publicationId, policyPub.skuId)
        } else pub
        val terms: LocalImmutableDocumentLineTermsV1? = when {
            policyPub != null && policyPub.state == LocalSalesReturnPromiseStateV2.SIGNED_PRESENT && policyPub.promise != null -> {
                val p = policyPub.promise
                val matchedText = termsPub?.returnPromise?.takeIf {
                    it.policyId == p.policyId && it.policyRevision == p.policyRevision && it.categoryCode == p.categoryCode
                }
                LocalImmutableDocumentLineTermsV1(
                    state = policyPub.state.name,
                    policyId = p.policyId,
                    policyRevision = p.policyRevision,
                    categoryCode = p.categoryCode,
                    englishTerms = matchedText?.englishTerms,
                    arabicTerms = matchedText?.arabicTerms,
                    changeOfMindReceiptWindowDays = p.changeOfMindReceiptWindowDays,
                    defectiveReceiptWindowDays = p.defectiveReceiptWindowDays,
                    defectiveResolutionDays = p.defectiveResolutionDays,
                )
            }
            policyPub != null && policyPub.state == LocalSalesReturnPromiseStateV2.SIGNED_ABSENT ->
                LocalImmutableDocumentLineTermsV1(state = policyPub.state.name)
            pub?.returnPromise != null -> {
                val rp = pub.returnPromise
                LocalImmutableDocumentLineTermsV1(
                    state = LocalSalesReturnPromiseStateV2.SIGNED_PRESENT.name,
                    policyId = rp.policyId,
                    policyRevision = rp.policyRevision,
                    categoryCode = rp.categoryCode,
                    englishTerms = rp.englishTerms,
                    arabicTerms = rp.arabicTerms,
                    changeOfMindReceiptWindowDays = rp.changeOfMindReceiptWindowDays,
                    defectiveReceiptWindowDays = rp.defectiveReceiptWindowDays,
                    defectiveResolutionDays = rp.defectiveResolutionDays,
                )
            }
            else -> null
        }
        LocalImmutableDocumentLineV1(
            lineId = line.lineId,
            portionId = line.portionId,
            quantity = line.quantity,
            payable = line.payable,
            skuId = source?.skuId,
            itemCode = pub?.code,
            itemNameEnglish = pub?.itemNameEnglish,
            itemNameArabic = pub?.itemNameArabic,
            productNameEnglish = pub?.productNameEnglish,
            productNameArabic = pub?.productNameArabic,
            unitCode = pub?.unitCodesByUnitId?.get(line.quantity.unitId),
            variants = pub?.variants.orEmpty(),
            terms = terms,
        )
    }
}

private suspend fun enrichFoodDocumentLines(
    view: CommandReadView,
    catalogPublications: CatalogPublicationSummaryPort,
    order: FoodBodyV1.Order,
    quotes: List<PricingSnapshot>,
    batchPriceSources: Map<DomainId, LocalSalesPriceSourceV2>,
): List<LocalImmutableDocumentLineV1> {
    val portionsById = HashMap<DomainId, FoodBodyV1>()
    for (portionId in order.portionIds) {
        val observed = foodObserveRow(view, LocalFoodProfileV1.PORTION, portionId) ?: continue
        portionsById[portionId] = observed.envelope.body
    }
    val pubCache = HashMap<DomainId, CatalogPublicationSummary?>()
    suspend fun publishedSku(publicationId: DomainId, skuId: DomainId): CatalogPublicationSummary? =
        if (pubCache.containsKey(publicationId)) pubCache[publicationId]
        else catalogPublications.readImmutablePublishedSku(view, publicationId, skuId).also { pubCache[publicationId] = it }

    val lines = ArrayList<LocalImmutableDocumentLineV1>()
    for (quote in quotes) {
        for (line in quote.lines) {
            val portionBody = portionsById[line.portionId]
            val source = batchPriceSources[line.portionId]
            val pub = source?.let { publishedSku(it.companyPublicationId, it.skuId) }
            val selection: LocalFoodPortionSelectionV1? = when (portionBody) {
                is FoodBodyV1.Portion -> portionBody.selection
                is FoodBodyV1.QuotedPortion -> portionBody.selection
                else -> null
            }
            val description: String? = when (portionBody) {
                is FoodBodyV1.Portion -> portionBody.recipe.description
                is FoodBodyV1.QuotedPortion -> {
                    val qRow = foodObserveRow(view, FoodQuotationStorageV1.RECIPE_QUOTATION, portionBody.quotationId)
                    (qRow?.envelope?.body as? FoodBodyV1.RecipeQuotation)?.quotation?.description
                }
                else -> null
            }
            val splitDesc = description?.split(" / ")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val descEn = splitDesc.firstOrNull()
            val descAr = if (splitDesc.size >= 2) splitDesc[1] else descEn
            lines += LocalImmutableDocumentLineV1(
                lineId = line.lineId,
                portionId = line.portionId,
                quantity = line.quantity,
                payable = line.payable,
                skuId = source?.skuId ?: (portionBody as? FoodBodyV1.Portion)?.recipe?.outputSkuId,
                itemCode = pub?.code,
                itemNameEnglish = pub?.itemNameEnglish ?: descEn,
                itemNameArabic = pub?.itemNameArabic ?: descAr,
                productNameEnglish = pub?.productNameEnglish,
                productNameArabic = pub?.productNameArabic,
                unitCode = pub?.unitCodesByUnitId?.get(line.quantity.unitId),
                variants = pub?.variants.orEmpty(),
                choiceId = selection?.choiceId,
                modifiers = selection?.modifierIds?.map { it.value }.orEmpty(),
                itemNote = selection?.itemNote?.takeIf { it.isNotBlank() },
            )
        }
    }
    return lines
}

private suspend fun readFoodUnpaidCheckDocument(
    view: CommandReadView,
    catalogPublications: CatalogPublicationSummaryPort,
    orderId: DomainId,
    actorId: DomainId,
): LocalImmutableDocumentReadResultV1.Document? {
    val observed = foodObserveRow(view, LocalFoodProfileV1.ORDER, orderId) ?: return null
    val order = observed.envelope.body as? FoodBodyV1.Order ?: return null
    if (order.ownerId != actorId) return null
    val quotes = ArrayList<PricingSnapshot>()
    val priceSources = HashMap<DomainId, LocalSalesPriceSourceV2>()
    for (batchId in order.batchIds) {
        val batchRow = foodObserveRow(view, LocalFoodProfileV1.PRICE_BATCH, batchId) ?: continue
        val batch = batchRow.envelope.body as? FoodBodyV1.PriceBatch ?: continue
        val quote = StoredPricingSnapshotCodec.decode(batch.quote)
        quotes += quote
        for (src in batch.sources) priceSources[src.portionId] = src
    }
    val preparations = order.portionIds.mapNotNull { portionId ->
        foodObserveRow(view, LocalFoodProfileV1.PORTION, portionId)?.let { foodStoredPortionPreparation(it.envelope) }
    }
    val cur = order.originalQuotedTotal.currency
    val currentUnpaid = if (preparations.size == order.portionIds.size && quotes.isNotEmpty()) {
        runCatching {
            FoodCurrentUnpaidPayable.projectIncludingPrepared(
                quotes,
                preparations,
                order.originalQuotedTotal,
                order.financialCollectionId,
                order.closedByOperationId,
            )
        }.getOrNull()
    } else null
    val allCancelledBeforeStart = order.financialCollectionId == null &&
        preparations.size == order.portionIds.size &&
        preparations.isNotEmpty() &&
        preparations.all { it.status == FoodPreparationStatus.CANCELLED_BEFORE_START }

    val lockedCollection = order.financialCollectionId?.let { colId ->
        foodFinancialObserve(view, LocalFoodFinancialProfileV1.COLLECTION, colId)?.second?.let(::foodFinancialCollection)
    }
    if (lockedCollection != null) {
        val lockedQuotes = lockedCollection.quote.batches.map { it.quote }
        var beforeDisc = 0L
        var advDisc = 0L
        val lockedComponents = ArrayList<LocalDocumentComponentViewV1>()
        for (batch in lockedCollection.quote.batches) {
            beforeDisc += batch.quote.beforeDiscountPayable.minor
            advDisc += batch.quote.advertisedDiscount.minor
            for (c in batch.quote.components) {
                lockedComponents += LocalDocumentComponentViewV1(c.key, c.kind.name, c.posted)
            }
        }
        val lockedLines = enrichFoodDocumentLines(view, catalogPublications, order, lockedQuotes, priceSources)
        return LocalImmutableDocumentReadResultV1.Document(
            LocalImmutableDocumentViewV1(
                kind = LocalDocumentKindV1.UNPAID_CHECK,
                documentId = orderId,
                documentNumber = documentNumber(LocalDocumentKindV1.UNPAID_CHECK, orderId),
                organizationId = view.scope.organizationId,
                companyId = view.scope.companyId,
                branchId = view.scope.branchId,
                originalCreatorId = order.creatorId,
                collectorId = lockedCollection.collectorId,
                cashSessionId = lockedCollection.cashSessionId,
                relatedOrderId = orderId,
                beforeDiscountPayable = Money(lockedCollection.quote.payable.currency, beforeDisc),
                advertisedDiscount = Money(lockedCollection.quote.payable.currency, advDisc),
                totalPayable = lockedCollection.quote.payable,
                lines = lockedLines,
                components = lockedComponents,
                payments = emptyList(),
                returnPolicySourceId = null,
                legacyFinalizeProfile = false,
                fiscalStatus = LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY,
                reprintCount = 0L,
            ),
        )
    }

    var beforeDiscount = 0L
    var advertisedDiscount = 0L
    var totalPayable = 0L
    val components = ArrayList<LocalDocumentComponentViewV1>()
    val allLines = enrichFoodDocumentLines(view, catalogPublications, order, quotes, priceSources)
    val lines: List<LocalImmutableDocumentLineV1>
    val hasCancelledBeforeStart = preparations.size == order.portionIds.size &&
        preparations.any { it.status == FoodPreparationStatus.CANCELLED_BEFORE_START }

    if (currentUnpaid != null || allCancelledBeforeStart || hasCancelledBeforeStart) {
        val activeIds = preparations
            .filter { it.status != FoodPreparationStatus.CANCELLED_BEFORE_START }
            .map { it.portionId }
            .toSet()
        for (quote in quotes) {
            for (c in quote.components) {
                if (c.portionId in activeIds) {
                    components += LocalDocumentComponentViewV1(c.key, c.kind.name, c.posted)
                }
            }
        }
        lines = allLines.filter { it.portionId in activeIds }
        totalPayable = currentUnpaid?.minor ?: lines.sumOf { it.payable.minor }
        beforeDiscount = totalPayable
        advertisedDiscount = 0L
    } else {
        for (quote in quotes) {
            beforeDiscount += quote.beforeDiscountPayable.minor
            advertisedDiscount += quote.advertisedDiscount.minor
            totalPayable += quote.payable.minor
            for (c in quote.components) {
                components += LocalDocumentComponentViewV1(c.key, c.kind.name, c.posted)
            }
        }
        lines = allLines
    }
    return LocalImmutableDocumentReadResultV1.Document(
        LocalImmutableDocumentViewV1(
            kind = LocalDocumentKindV1.UNPAID_CHECK,
            documentId = orderId,
            documentNumber = documentNumber(LocalDocumentKindV1.UNPAID_CHECK, orderId),
            organizationId = view.scope.organizationId,
            companyId = view.scope.companyId,
            branchId = view.scope.branchId,
            originalCreatorId = order.creatorId,
            collectorId = null,
            cashSessionId = null,
            relatedOrderId = orderId,
            beforeDiscountPayable = Money(cur, beforeDiscount),
            advertisedDiscount = Money(cur, advertisedDiscount),
            totalPayable = Money(cur, totalPayable),
            lines = lines,
            components = components,
            payments = emptyList(),
            returnPolicySourceId = null,
            legacyFinalizeProfile = false,
            fiscalStatus = LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY,
            reprintCount = 0L,
        ),
    )
}

private suspend fun readFoodPaidReceiptDocument(
    view: CommandReadView,
    catalogPublications: CatalogPublicationSummaryPort,
    saleId: DomainId,
): LocalImmutableDocumentReadResultV1.Document? {
    val observed = foodFinancialObserve(view, LocalFoodFinancialProfileV1.SALE, saleId) ?: return null
    val foodSale = foodFinancialSale(observed.second)
    val orderRow = foodObserveRow(view, LocalFoodProfileV1.ORDER, foodSale.orderId) ?: return null
    val order = orderRow.envelope.body as? FoodBodyV1.Order ?: return null
    val quotes = foodSale.quote.batches.map { it.quote }
    val priceSources = HashMap<DomainId, LocalSalesPriceSourceV2>()
    for (batchId in order.batchIds) {
        val batchRow = foodObserveRow(view, LocalFoodProfileV1.PRICE_BATCH, batchId) ?: continue
        val batch = batchRow.envelope.body as? FoodBodyV1.PriceBatch ?: continue
        for (src in batch.sources) priceSources[src.portionId] = src
    }
    val cur = foodSale.quote.payable.currency
    var beforeDiscount = 0L
    var advertisedDiscount = 0L
    val components = ArrayList<LocalDocumentComponentViewV1>()
    for (batch in foodSale.quote.batches) {
        beforeDiscount += batch.quote.beforeDiscountPayable.minor
        advertisedDiscount += batch.quote.advertisedDiscount.minor
        for (c in batch.quote.components) {
            components += LocalDocumentComponentViewV1(c.key, c.kind.name, c.posted)
        }
    }
    val lines = enrichFoodDocumentLines(view, catalogPublications, order, quotes, priceSources)
    val reprints = readReprintHead(view, saleId)?.value?.reprintIds?.size?.toLong() ?: 0L
    return LocalImmutableDocumentReadResultV1.Document(
        LocalImmutableDocumentViewV1(
            kind = LocalDocumentKindV1.PAID_RECEIPT,
            documentId = foodSale.id,
            documentNumber = documentNumber(LocalDocumentKindV1.PAID_RECEIPT, foodSale.id),
            organizationId = view.scope.organizationId,
            companyId = view.scope.companyId,
            branchId = view.scope.branchId,
            originalCreatorId = order.creatorId,
            collectorId = foodSale.collection.collectorId,
            cashSessionId = foodSale.collection.cashSessionId,
            relatedOrderId = foodSale.orderId,
            relatedSaleId = foodSale.id,
            beforeDiscountPayable = Money(cur, beforeDiscount),
            advertisedDiscount = Money(cur, advertisedDiscount),
            totalPayable = foodSale.quote.payable,
            lines = lines,
            components = components,
            payments = foodSale.payments.map { p ->
                LocalImmutableDocumentPaymentV1(
                    attemptId = p.attemptId,
                    tender = tenderView(p.tender),
                    amount = p.amount,
                    cashReceived = p.cashReceived,
                    changeGiven = p.changeGiven,
                    collectorId = p.collectorId,
                    cashSessionId = p.cashSessionId,
                )
            },
            returnPolicySourceId = null,
            legacyFinalizeProfile = false,
            fiscalStatus = LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY,
            reprintCount = reprints,
        ),
    )
}

private suspend fun readFoodRefundDocument(
    view: CommandReadView,
    catalogPublications: CatalogPublicationSummaryPort,
    refundId: DomainId,
): LocalImmutableDocumentReadResultV1.Document? {
    val observed = foodFinancialObserve(view, LocalFoodFinancialProfileV1.REFUND, refundId) ?: return null
    val foodRefund = foodFinancialRefund(observed.second)
    val orderRow = foodObserveRow(view, LocalFoodProfileV1.ORDER, foodRefund.orderId) ?: return null
    val order = orderRow.envelope.body as? FoodBodyV1.Order ?: return null
    val collection = foodRefund.originalCollection
    val quotes = collection.quote.batches.map { it.quote }
    val priceSources = HashMap<DomainId, LocalSalesPriceSourceV2>()
    for (batchId in order.batchIds) {
        val batchRow = foodObserveRow(view, LocalFoodProfileV1.PRICE_BATCH, batchId) ?: continue
        val batch = batchRow.envelope.body as? FoodBodyV1.PriceBatch ?: continue
        for (src in batch.sources) priceSources[src.portionId] = src
    }
    val cur = foodRefund.amount.currency
    val zero = Money(cur, 0L)
    val components = ArrayList<LocalDocumentComponentViewV1>()
    for (batch in collection.quote.batches) {
        for (c in batch.quote.components) {
            components += LocalDocumentComponentViewV1(c.key, c.kind.name, c.posted)
        }
    }
    val lines = enrichFoodDocumentLines(view, catalogPublications, order, quotes, priceSources)
    val reprints = readReprintHead(view, refundId)?.value?.reprintIds?.size?.toLong() ?: 0L
    return LocalImmutableDocumentReadResultV1.Document(
        LocalImmutableDocumentViewV1(
            kind = LocalDocumentKindV1.REFUND_DOCUMENT,
            documentId = foodRefund.id,
            documentNumber = documentNumber(LocalDocumentKindV1.REFUND_DOCUMENT, foodRefund.id),
            organizationId = view.scope.organizationId,
            companyId = view.scope.companyId,
            branchId = view.scope.branchId,
            originalCreatorId = order.creatorId,
            collectorId = collection.collectorId,
            cashSessionId = collection.cashSessionId,
            relatedOrderId = foodRefund.orderId,
            relatedSaleId = foodRefund.saleId,
            beforeDiscountPayable = foodRefund.amount,
            advertisedDiscount = zero,
            totalPayable = foodRefund.amount,
            lines = lines,
            components = components,
            payments = foodRefund.attempts.mapNotNull { attempt ->
                attempt.refund?.let { r ->
                    LocalImmutableDocumentPaymentV1(
                        attemptId = attempt.id,
                        tender = tenderView(r.tender),
                        amount = r.amount,
                        cashReceived = null,
                        changeGiven = null,
                        collectorId = r.payingActorId,
                        cashSessionId = r.payingCashSessionId,
                    )
                }
            },
            returnPolicySourceId = null,
            legacyFinalizeProfile = false,
            fiscalStatus = LocalDocumentFiscalStatusV1.NOT_SUBMITTED_LOCAL_ONLY,
            reprintCount = reprints,
        ),
    )
}

private const val MAX_DOCUMENT_PAGE_TARGET_BYTES: Int = 46_000
private const val MAX_REPRINT_PAGE_TARGET_BYTES: Int = 16_000

/**
 * Deduplicates signed return terms into [LocalImmutableDocumentViewV1.termsCatalog] and slices
 * document lines at the Master so every read reply fits strictly inside the 65,536-byte wire ceiling,
 * even when multiple portions carry maximum-length bilingual signed terms.
 */
private fun paginateImmutableDocument(
    doc: LocalImmutableDocumentViewV1,
    lineOffset: Int,
    lineLimit: Int?,
): LocalImmutableDocumentViewV1 {
    val allLines = doc.lines
    val pageComponents = if (lineOffset > 0) emptyList() else doc.components
    val pagePayments = if (lineOffset > 0) emptyList() else doc.payments
    if (allLines.isEmpty() || lineOffset >= allLines.size) {
        return doc.copy(
            lines = emptyList(),
            components = pageComponents,
            payments = pagePayments,
            termsCatalog = emptyList(),
            totalLineCount = allLines.size,
            lineOffset = lineOffset,
            nextLineOffset = null,
        )
    }
    val maxEnd = if (lineLimit == null) allLines.size else minOf(allLines.size, lineOffset + lineLimit)
    val selectedLines = mutableListOf<LocalImmutableDocumentLineV1>()
    val catalog = mutableListOf<LocalImmutableDocumentLineTermsV1>()
    val indexByTerms = LinkedHashMap<LocalImmutableDocumentLineTermsV1, Int>()
    var end = lineOffset

    for (idx in lineOffset until maxEnd) {
        val raw = allLines[idx]
        val resolvedTerms = raw.terms ?: raw.termsIndex?.let { doc.termsCatalog.getOrNull(it) }
        val addedNewTerm: Boolean
        val termIdx: Int?
        if (resolvedTerms != null) {
            val existing = indexByTerms[resolvedTerms]
            if (existing != null) {
                termIdx = existing
                addedNewTerm = false
            } else {
                termIdx = catalog.size
                catalog += resolvedTerms
                indexByTerms[resolvedTerms] = termIdx
                addedNewTerm = true
            }
        } else {
            termIdx = null
            addedNewTerm = false
        }
        val compactLine = raw.copy(terms = null, termsIndex = termIdx)
        val candidateLines = selectedLines + compactLine
        val candidateNext = if (idx + 1 < allLines.size) idx + 1 else null
        val candidateDoc = doc.copy(
            lines = candidateLines,
            components = pageComponents,
            payments = pagePayments,
            termsCatalog = catalog.toList(),
            totalLineCount = allLines.size,
            lineOffset = lineOffset,
            nextLineOffset = candidateNext,
        )
        val encodedSize = runCatching {
            localSalesEncode(
                LocalImmutableDocumentReadResultV1.Document(candidateDoc),
                LocalImmutableDocumentReadResultV1.serializer(),
                65_536,
            ).size
        }.getOrNull()

        if (encodedSize == null || (encodedSize > MAX_DOCUMENT_PAGE_TARGET_BYTES && selectedLines.isNotEmpty())) {
            if (addedNewTerm) {
                val removed = catalog.removeAt(catalog.lastIndex)
                indexByTerms.remove(removed)
            }
            if (selectedLines.isEmpty()) {
                // Should never happen for valid <= 4096-char bilingual terms (~28 KiB), fail closed if exceeded.
                throw IllegalArgumentException("Single immutable document line exceeds 65,536-byte wire ceiling")
            }
            break
        }
        selectedLines += compactLine
        end = idx + 1
    }

    return doc.copy(
        lines = selectedLines,
        components = pageComponents,
        payments = pagePayments,
        termsCatalog = catalog,
        totalLineCount = allLines.size,
        lineOffset = lineOffset,
        nextLineOffset = if (end < allLines.size) end else null,
    )
}
