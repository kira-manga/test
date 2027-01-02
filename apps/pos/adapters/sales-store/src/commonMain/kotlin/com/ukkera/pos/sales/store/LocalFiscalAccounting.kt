package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Local fiscal documents, correction links, asynchronous submission truth, and traceable
 * operational accounting export (LF-FISCAL-01/02, #34, #185–#187).
 *
 * - Synthetic mapping profiles are marked explicitly (`syntheticProfile = true`); real launch
 *   statutory classifications (Q05) and named accounting connectors (Q07) remain owner-supplied.
 * - Pending, rejected, unknown, and confirmed fiscal states stay strictly distinct; never fabricates
 *   legal acceptance or rewrites an original committed sale.
 * - Accounting export requires current Master BRANCH_REPORT PERFORM + EXPORT grants on every call.
 */
@Serializable
public enum class LocalFiscalDocumentKindV1 {
    SALE_RECEIPT,
    RETURN_CREDIT_NOTE,
    DEPOSIT_LIABILITY_EVENT,
    TIP_CUSTODY_EVENT,
    SUPPLIED_UNPAID_INVOICE,
    SUPPLIER_SETTLEMENT_EVENT,
}

@Serializable
public enum class LocalFiscalSubmissionStateV1 {
    QUEUED_LOCAL,
    SUBMITTED_PENDING_CONFIRMATION,
    REJECTED_RETRYABLE,
    REJECTED_TERMINAL,
    OUTCOME_UNKNOWN,
    ACCEPTED_CONFIRMED,
}

@Serializable
public sealed interface LocalFiscalDocumentRequestV1 {
    public val fiscalDocumentId: DomainId

    @Serializable @SerialName("QUEUE_ORIGINAL")
    public data class QueueOriginal(
        override val fiscalDocumentId: DomainId,
        public val kind: LocalFiscalDocumentKindV1,
        public val sourceDocumentId: DomainId,
        /** Links credit notes / corrections back to an original fiscal/sale document without rewriting it. */
        public val referenceDocumentId: DomainId? = null,
        public val debitAccountCode: String,
        public val creditAccountCode: String,
        public val taxClassificationCode: String,
        public val netAmount: Money,
        public val taxAmount: Money,
        public val totalAmount: Money,
        /** Explicit synthetic-profile marker until owner-supplied statutory mapping is activated. */
        public val syntheticProfile: Boolean = true,
    ) : LocalFiscalDocumentRequestV1 {
        init {
            require(debitAccountCode.length in 1..32 && creditAccountCode.length in 1..32 && taxClassificationCode.length in 1..32)
            require(netAmount.currency == taxAmount.currency && netAmount.currency == totalAmount.currency)
            require(checkedAddNonNegative(netAmount.minor, taxAmount.minor) == totalAmount.minor)
            require(kind != LocalFiscalDocumentKindV1.RETURN_CREDIT_NOTE || referenceDocumentId != null)
        }
    }

    @Serializable @SerialName("RECORD_ATTEMPT")
    public data class RecordAttempt(
        override val fiscalDocumentId: DomainId,
        public val expectedRevision: Revision,
        public val attemptId: DomainId,
        public val nextState: LocalFiscalSubmissionStateV1,
        public val externalReference: String? = null,
        public val rejectionCode: String? = null,
    ) : LocalFiscalDocumentRequestV1 {
        init {
            require(nextState != LocalFiscalSubmissionStateV1.QUEUED_LOCAL)
            require(nextState != LocalFiscalSubmissionStateV1.ACCEPTED_CONFIRMED || !externalReference.isNullOrBlank())
            require(externalReference == null || externalReference.length in 1..64 && externalReference.none { it.isISOControl() })
            require(rejectionCode == null || rejectionCode.length in 1..64 && rejectionCode.none { it.isISOControl() })
        }
    }
}

@Serializable
public data class LocalFiscalDocumentViewV1(
    public val fiscalDocumentId: DomainId,
    public val revision: Revision,
    public val fiscalNumber: String,
    public val sequenceNumber: Long,
    public val kind: LocalFiscalDocumentKindV1,
    public val sourceDocumentId: DomainId,
    public val referenceDocumentId: DomainId? = null,
    public val debitAccountCode: String,
    public val creditAccountCode: String,
    public val taxClassificationCode: String,
    public val netAmount: Money,
    public val taxAmount: Money,
    public val totalAmount: Money,
    public val syntheticProfile: Boolean,
    public val state: LocalFiscalSubmissionStateV1,
    public val attemptCount: Int = 0,
    public val lastAttemptId: DomainId? = null,
    public val externalReference: String? = null,
    public val lastRejectionCode: String? = null,
    public val queuedByActorId: DomainId,
    public val queuedOperationId: OperationId,
    public val queuedAt: UtcInstant,
    public val lastUpdatedAt: UtcInstant,
)

@Serializable
public enum class LocalFiscalDocumentRefusalV1 {
    FISCAL_ID_EXISTS,
    DUPLICATE_SOURCE_DOCUMENT,
    NOT_FOUND,
    STALE_REVISION,
    DUPLICATE_ATTEMPT,
    STATE_ALREADY_TERMINAL,
}

@Serializable
public sealed interface LocalFiscalDocumentResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val document: LocalFiscalDocumentViewV1) : LocalFiscalDocumentResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalFiscalDocumentRefusalV1) : LocalFiscalDocumentResultV1
}

@Serializable
public data class LocalAccountingExportQueryV1(
    public val after: DomainId? = null,
    public val limit: Int = 50,
    public val delivery: LocalBranchReportDeliveryV1 = LocalBranchReportDeliveryV1.VIEW,
) {
    init { require(limit in 1..100) }
}

@Serializable
public data class LocalAccountingEntryViewV1(
    public val fiscalDocumentId: DomainId,
    public val fiscalNumber: String,
    public val kind: LocalFiscalDocumentKindV1,
    public val sourceDocumentId: DomainId,
    public val referenceDocumentId: DomainId? = null,
    public val debitAccountCode: String,
    public val creditAccountCode: String,
    public val taxClassificationCode: String,
    public val netAmount: Money,
    public val taxAmount: Money,
    public val totalAmount: Money,
    public val fiscalState: LocalFiscalSubmissionStateV1,
    public val syntheticMappingProfile: Boolean,
)

@Serializable
public data class LocalAccountingExportPageV1(
    public val branchId: DomainId,
    public val delivery: LocalBranchReportDeliveryV1,
    public val observedAt: UtcInstant,
    public val entries: List<LocalAccountingEntryViewV1>,
    public val nextAfter: DomainId? = null,
)

public object LocalFiscalDocumentCodec {
    public val COMMAND: CommandKey = CommandKey("sales.fiscal-document.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.accounting-export.read", 1)
    public const val KIND: String = "sales.fiscal-document"
    public const val SEQUENCE_KIND: String = "sales.fiscal-sequence"
    public const val SCHEMA: String = "sales.fiscal-document/v1"
    public const val SEQUENCE_SCHEMA: String = "sales.fiscal-sequence/v1"
    public const val SOURCE_NAMESPACE: String = "sales.fiscal_source"
    public const val ATTEMPT_NAMESPACE: String = "sales.fiscal_attempt"

    public fun command(operationId: OperationId, request: LocalFiscalDocumentRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalFiscalDocumentRequestV1): StoredBytes =
        localSalesEncode(request, LocalFiscalDocumentRequestV1.serializer(), 4_096)
    public fun decode(body: StoredBytes): LocalFiscalDocumentRequestV1 =
        localSalesDecode(body, LocalFiscalDocumentRequestV1.serializer(), 4_096)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun decodeResult(body: StoredBytes): LocalFiscalDocumentResultV1 =
        localSalesDecode(body, LocalFiscalDocumentResultV1.serializer(), 16_384)
    public fun readExport(query: LocalAccountingExportQueryV1 = LocalAccountingExportQueryV1()): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(query, LocalAccountingExportQueryV1.serializer(), 1_024))
    public fun decodeExportPage(body: StoredBytes): LocalAccountingExportPageV1 =
        localSalesDecode(body, LocalAccountingExportPageV1.serializer(), 65_536)

    internal fun result(value: LocalFiscalDocumentResultV1): StoredBytes =
        localSalesEncode(value, LocalFiscalDocumentResultV1.serializer(), 16_384)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun sequenceKey(branchId: DomainId): AggregateKey = LocalSalesStoreProfile.key(SEQUENCE_KIND, branchId)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("fiscal_doc", id)
    internal fun sourceClaim(kind: LocalFiscalDocumentKindV1, sourceId: DomainId): ClaimKey =
        ClaimKey(SOURCE_NAMESPACE, "${kind.name}/${sourceId.value}")
    internal fun attemptClaim(attemptId: DomainId): ClaimKey = ClaimKey(ATTEMPT_NAMESPACE, attemptId.value)
}

@Serializable
internal data class FiscalDocumentRecordV1(val scope: LocalSalesScope, val view: LocalFiscalDocumentViewV1)

@Serializable
internal data class FiscalSequenceRecordV1(val scope: LocalSalesScope, val revision: Revision, val lastSequence: Long)

internal suspend fun readFiscalDocument(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalFiscalDocumentViewV1>? =
    readFiscalDocumentFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readFiscalDocument(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalFiscalDocumentViewV1>? =
    readFiscalDocumentFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readFiscalDocumentFrom(
    scope: BranchScope,
    id: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claimLookup: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalFiscalDocumentViewV1>? {
    val row = aggregate(LocalFiscalDocumentCodec.key(id))
    val claim = claimLookup(LocalFiscalDocumentCodec.idClaim(id))
    if (row == null) {
        requireLocalSalesSource(claim == null)
        return null
    }
    requireLocalSalesSource(row.schema == LocalFiscalDocumentCodec.SCHEMA && claim == id)
    val record = decodeLocalSalesSource(row.payload, FiscalDocumentRecordV1.serializer(), 16_384)
    requireLocalSalesSource(record.scope.value() == scope && record.view.fiscalDocumentId == id &&
        record.view.revision == row.domainRevision())
    return LocalSalesRow(row, record.view)
}

internal suspend fun readFiscalSequence(view: BusinessFactRead, branchId: DomainId): LocalSalesRow<FiscalSequenceRecordV1>? =
    readFiscalSequenceFrom(view.scope, branchId) { view.aggregate(it) }

internal suspend fun readFiscalSequence(command: RuntimeHistoricalCommand, branchId: DomainId): LocalSalesRow<FiscalSequenceRecordV1>? =
    readFiscalSequenceFrom(command.scope, branchId) { command.aggregateSource(it)?.row }

private suspend fun readFiscalSequenceFrom(
    scope: BranchScope,
    branchId: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
): LocalSalesRow<FiscalSequenceRecordV1>? {
    val row = aggregate(LocalFiscalDocumentCodec.sequenceKey(branchId)) ?: return null
    requireLocalSalesSource(row.schema == LocalFiscalDocumentCodec.SEQUENCE_SCHEMA)
    val record = decodeLocalSalesSource(row.payload, FiscalSequenceRecordV1.serializer(), 1_024)
    requireLocalSalesSource(record.scope.value() == scope && record.revision == row.domainRevision() && record.lastSequence >= 1L)
    return LocalSalesRow(row, record)
}

internal fun fiscalAuthorizationRequirement(
    scope: BranchScope,
    request: LocalFiscalDocumentRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement {
    val (rev, reason) = when (request) {
        is LocalFiscalDocumentRequestV1.QueueOriginal -> Revision(0) to "fiscal.document.queue"
        is LocalFiscalDocumentRequestV1.RecordAttempt -> request.expectedRevision to "fiscal.document.attempt"
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.fiscalDocumentId, rev, semanticDigest, operationId, reason),
    )
}

internal fun fiscalResources(scope: BranchScope, fiscalDocId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> =
    setOf(
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, scope.branchId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, fiscalDocId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
    )

internal fun proposeFiscalDocument(
    scope: BranchScope,
    actorId: DomainId,
    operationId: OperationId,
    request: LocalFiscalDocumentRequestV1,
    current: LocalSalesRow<LocalFiscalDocumentViewV1>?,
    sequence: LocalSalesRow<FiscalSequenceRecordV1>?,
    existingSourceOwner: DomainId?,
    existingAttemptOwner: DomainId?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalFiscalDocumentRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject("sales.fiscal-document.refused",
            LocalFiscalDocumentCodec.result(LocalFiscalDocumentResultV1.Refused(reason)))
    fun docWrite(view: LocalFiscalDocumentViewV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalFiscalDocumentCodec.key(view.fiscalDocumentId),
            before?.revision,
            LocalFiscalDocumentCodec.SCHEMA,
            localSalesEncode(FiscalDocumentRecordV1(LocalSalesScope.from(scope), view), FiscalDocumentRecordV1.serializer(), 16_384),
        )
    fun seqWrite(nextSeq: FiscalSequenceRecordV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalFiscalDocumentCodec.sequenceKey(scope.branchId),
            before?.revision,
            LocalFiscalDocumentCodec.SEQUENCE_SCHEMA,
            localSalesEncode(nextSeq, FiscalSequenceRecordV1.serializer(), 1_024),
        )

    return when (request) {
        is LocalFiscalDocumentRequestV1.QueueOriginal -> when {
            current != null -> refuse(LocalFiscalDocumentRefusalV1.FISCAL_ID_EXISTS)
            existingSourceOwner != null -> refuse(LocalFiscalDocumentRefusalV1.DUPLICATE_SOURCE_DOCUMENT)
            else -> {
                val nextNum = (sequence?.value?.lastSequence ?: 0L) + 1L
                val fiscalNo = "FISC-${nextNum.toString().padStart(6, '0')}"
                val created = LocalFiscalDocumentViewV1(
                    fiscalDocumentId = request.fiscalDocumentId,
                    revision = Revision(0),
                    fiscalNumber = fiscalNo,
                    sequenceNumber = nextNum,
                    kind = request.kind,
                    sourceDocumentId = request.sourceDocumentId,
                    referenceDocumentId = request.referenceDocumentId,
                    debitAccountCode = request.debitAccountCode,
                    creditAccountCode = request.creditAccountCode,
                    taxClassificationCode = request.taxClassificationCode,
                    netAmount = request.netAmount,
                    taxAmount = request.taxAmount,
                    totalAmount = request.totalAmount,
                    syntheticProfile = request.syntheticProfile,
                    state = LocalFiscalSubmissionStateV1.QUEUED_LOCAL,
                    queuedByActorId = actorId,
                    queuedOperationId = operationId,
                    queuedAt = recordedAt,
                    lastUpdatedAt = recordedAt,
                )
                val nextSeq = FiscalSequenceRecordV1(
                    LocalSalesScope.from(scope),
                    sequence?.value?.revision?.next() ?: Revision(0),
                    nextNum,
                )
                ProposedOutcome.Apply(
                    LocalFiscalDocumentCodec.result(LocalFiscalDocumentResultV1.Recorded(created)),
                    listOf(docWrite(created, null), seqWrite(nextSeq, sequence?.stored)),
                    listOf(
                        ClaimChange.Acquire(LocalFiscalDocumentCodec.idClaim(created.fiscalDocumentId), created.fiscalDocumentId),
                        ClaimChange.Acquire(LocalFiscalDocumentCodec.sourceClaim(request.kind, request.sourceDocumentId), created.fiscalDocumentId),
                    ),
                )
            }
        }
        is LocalFiscalDocumentRequestV1.RecordAttempt -> when {
            current == null -> refuse(LocalFiscalDocumentRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalFiscalDocumentRefusalV1.STALE_REVISION)
            current.value.state in setOf(LocalFiscalSubmissionStateV1.ACCEPTED_CONFIRMED, LocalFiscalSubmissionStateV1.REJECTED_TERMINAL) ->
                refuse(LocalFiscalDocumentRefusalV1.STATE_ALREADY_TERMINAL)
            existingAttemptOwner != null -> refuse(LocalFiscalDocumentRefusalV1.DUPLICATE_ATTEMPT)
            else -> {
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    state = request.nextState,
                    attemptCount = current.value.attemptCount + 1,
                    lastAttemptId = request.attemptId,
                    externalReference = request.externalReference ?: current.value.externalReference,
                    lastRejectionCode = request.rejectionCode,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalFiscalDocumentCodec.result(LocalFiscalDocumentResultV1.Recorded(updated)),
                    listOf(docWrite(updated, current.stored)),
                    listOf(ClaimChange.Acquire(LocalFiscalDocumentCodec.attemptClaim(request.attemptId), updated.fiscalDocumentId)),
                )
            }
        }
    }
}

public class LocalFiscalDocumentHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalFiscalDocumentCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalFiscalDocumentCodec.KIND, LocalFiscalDocumentCodec.SEQUENCE_KIND)
    override public val claimNamespaces: Set<String> = setOf(
        LocalSalesStoreProfile.UNIQUE_NAMESPACE, LocalFiscalDocumentCodec.SOURCE_NAMESPACE, LocalFiscalDocumentCodec.ATTEMPT_NAMESPACE,
    )
    override public fun normalize(input: StoredBytes): StoredBytes = LocalFiscalDocumentCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalFiscalDocumentCodec.decode(normalized)
        val req = fiscalAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val res = fiscalResources(context.scope, request.fiscalDocumentId, context.originalActorId)
        fun refuseOutcome(reason: LocalFiscalDocumentRefusalV1): ProposedOutcome.Reject =
            ProposedOutcome.Reject("sales.fiscal-document.refused",
                LocalFiscalDocumentCodec.result(LocalFiscalDocumentResultV1.Refused(reason)))
        val current: LocalSalesRow<LocalFiscalDocumentViewV1>?
        val seq: LocalSalesRow<FiscalSequenceRecordV1>?
        try {
            current = readFiscalDocument(view, request.fiscalDocumentId)
            seq = if (request is LocalFiscalDocumentRequestV1.QueueOriginal) readFiscalSequence(view, context.scope.branchId) else null
        } catch (_: LocalSalesSourceUnavailable) {
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = res
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    refuseOutcome(LocalFiscalDocumentRefusalV1.NOT_FOUND)
            }
        }
        val sourceOwner = if (request is LocalFiscalDocumentRequestV1.QueueOriginal)
            view.claim(LocalFiscalDocumentCodec.sourceClaim(request.kind, request.sourceDocumentId)) else null
        val attemptOwner = if (request is LocalFiscalDocumentRequestV1.RecordAttempt)
            view.claim(LocalFiscalDocumentCodec.attemptClaim(request.attemptId)) else null
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = res
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return try {
                    proposeFiscalDocument(context.scope, context.originalActorId, context.operationId,
                        request, current, seq, sourceOwner, attemptOwner, recordedAt)
                } catch (_: LocalSalesWireCapacityExceeded) {
                    refuseOutcome(LocalFiscalDocumentRefusalV1.STATE_ALREADY_TERMINAL)
                } catch (_: LocalSalesCapacityExceeded) {
                    refuseOutcome(LocalFiscalDocumentRefusalV1.STATE_ALREADY_TERMINAL)
                } catch (_: ArithmeticException) {
                    refuseOutcome(LocalFiscalDocumentRefusalV1.STATE_ALREADY_TERMINAL)
                }
            }
        }
    }
}

public class LocalAccountingExportReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalFiscalDocumentCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalAccountingExportQueryV1.serializer(), 1_024),
            LocalAccountingExportQueryV1.serializer(), 1_024)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalAccountingExportQueryV1.serializer(), 1_024)
        val page = view.aggregateKeys(LocalFiscalDocumentCodec.KIND, query.after, query.limit)
        val allEntries = page.keys.mapNotNull { k ->
            readFiscalDocument(view, k.id)?.value?.let { doc ->
                LocalAccountingEntryViewV1(
                    fiscalDocumentId = doc.fiscalDocumentId,
                    fiscalNumber = doc.fiscalNumber,
                    kind = doc.kind,
                    sourceDocumentId = doc.sourceDocumentId,
                    referenceDocumentId = doc.referenceDocumentId,
                    debitAccountCode = doc.debitAccountCode,
                    creditAccountCode = doc.creditAccountCode,
                    taxClassificationCode = doc.taxClassificationCode,
                    netAmount = doc.netAmount,
                    taxAmount = doc.taxAmount,
                    totalAmount = doc.totalAmount,
                    fiscalState = doc.state,
                    syntheticMappingProfile = doc.syntheticProfile,
                )
            }
        }
        val binding = ActionBinding(view.scope.branchId, Revision(0), context.semanticDigest, null, "accounting.export.read")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM), context.scope, binding)) +
            if (query.delivery == LocalBranchReportDeliveryV1.EXPORT)
                listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.EXPORT), context.scope, binding))
            else emptyList()
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == required.size && authorizations.zip(required).all { (p, r) ->
                    p.principalKind == PrincipalKind.LOCAL_EMPLOYEE && p.isBoundTo(r, context.actorId)
                })
                // Trim to fit the 65,536-byte wire cap without quadratic full-page re-serialization.
                val maxBytes = 65_536
                val overheadBytes = localSalesEncode(
                    LocalAccountingExportPageV1(view.scope.branchId, query.delivery, observedAt, emptyList(), page.nextAfter ?: view.scope.branchId),
                    LocalAccountingExportPageV1.serializer(),
                    maxBytes,
                ).size
                var usedBytes = overheadBytes
                val kept = ArrayList<LocalAccountingEntryViewV1>(allEntries.size)
                var trimmed = false
                for (entry in allEntries) {
                    val entryBytes = localSalesEncode(entry, LocalAccountingEntryViewV1.serializer(), maxBytes).size + 1
                    if (kept.isNotEmpty() && usedBytes + entryBytes > maxBytes) {
                        trimmed = true
                        break
                    }
                    kept += entry
                    usedBytes += entryBytes
                }
                val effectiveNextAfter = if (trimmed) kept.last().fiscalDocumentId else page.nextAfter
                return localSalesEncode(
                    LocalAccountingExportPageV1(view.scope.branchId, query.delivery, observedAt, kept, effectiveNextAfter),
                    LocalAccountingExportPageV1.serializer(), maxBytes,
                )
            }
        }
    }
}
