package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Bounded durable independent asynchronous destination queues (LF-RES-04, #35, #188).
 *
 * - Each destination (LOCAL_PRINTER, KDS_TICKET, STANDBY_REPLICATION, FISCAL_SUBMISSION, CENTRAL_SYNC_HELD)
 *   owns its own independent sequence cursor, contiguous ACK cursor, retry counters, and bounded
 *   backpressure depth.
 * - Outage, retry, or backpressure on one destination NEVER blocks another destination and NEVER
 *   gates or reverses committed sale/refund success.
 * - No short TTL ever discards committed financial work (`financialRetentionProtected = true`).
 */
@Serializable
public enum class LocalOutboxDestinationV1 {
    LOCAL_PRINTER,
    KDS_TICKET,
    STANDBY_REPLICATION,
    FISCAL_SUBMISSION,
    CENTRAL_SYNC_HELD,
}

@Serializable
public enum class LocalDestinationJobStateV1 {
    QUEUED,
    FAILED_RETRYABLE,
    OUTCOME_UNKNOWN,
    ACKED,
}

@Serializable
public sealed interface LocalDestinationQueueRequestV1 {
    public val jobId: DomainId

    @Serializable @SerialName("ENQUEUE")
    public data class Enqueue(
        override val jobId: DomainId,
        public val destination: LocalOutboxDestinationV1,
        public val sourceDocumentId: DomainId,
        public val idempotencyKey: String,
        public val payloadDigest: PayloadDigest,
        /** Financial work is never discarded by short retry/age TTL. */
        public val financialWork: Boolean = true,
        /** Explicit per-destination pending backpressure ceiling (bounded queue). */
        public val maxPendingDepth: Int = 500,
    ) : LocalDestinationQueueRequestV1 {
        init {
            require(idempotencyKey.length in 1..96 && idempotencyKey.none { it.isISOControl() })
            require(maxPendingDepth in 1..10_000)
        }
    }

    @Serializable @SerialName("RECORD_DELIVERY")
    public data class RecordDelivery(
        override val jobId: DomainId,
        public val expectedRevision: Revision,
        public val outcome: LocalDestinationJobStateV1,
        public val diagnosticCode: String? = null,
    ) : LocalDestinationQueueRequestV1 {
        init {
            require(outcome != LocalDestinationJobStateV1.QUEUED)
            require(diagnosticCode == null || diagnosticCode.length in 1..64 && diagnosticCode.none { it.isISOControl() })
        }
    }
}

@Serializable
public data class LocalDestinationJobViewV1(
    public val jobId: DomainId,
    public val revision: Revision,
    public val destination: LocalOutboxDestinationV1,
    public val sequenceNumber: Long,
    public val sourceDocumentId: DomainId,
    public val idempotencyKey: String,
    public val payloadDigest: PayloadDigest,
    public val financialWork: Boolean,
    public val state: LocalDestinationJobStateV1,
    public val attemptCount: Int = 0,
    public val lastDiagnosticCode: String? = null,
    public val enqueuedAt: UtcInstant,
    public val lastUpdatedAt: UtcInstant,
)

@Serializable
public data class LocalDestinationCursorViewV1(
    public val destination: LocalOutboxDestinationV1,
    public val lastEnqueuedSequence: Long,
    /** Highest sequence N such that all sequences 1..N for this destination are ACKED. */
    public val contiguousAckedSequence: Long,
    public val pendingCount: Int,
    public val unknownCount: Int,
)

@Serializable
public enum class LocalDestinationQueueRefusalV1 {
    JOB_ID_EXISTS,
    DUPLICATE_IDEMPOTENCY_KEY,
    QUEUE_BACKPRESSURE_LIMIT,
    NOT_FOUND,
    STALE_REVISION,
    ALREADY_ACKED,
}

@Serializable
public sealed interface LocalDestinationQueueResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(
        public val job: LocalDestinationJobViewV1,
        public val cursor: LocalDestinationCursorViewV1,
    ) : LocalDestinationQueueResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalDestinationQueueRefusalV1) : LocalDestinationQueueResultV1
}

@Serializable
public data class LocalDestinationQueueQueryV1(
    public val destination: LocalOutboxDestinationV1,
)

@Serializable
public data class LocalDestinationQueueStatusV1(
    public val cursor: LocalDestinationCursorViewV1,
    public val jobs: List<LocalDestinationJobViewV1>,
)

public object LocalDestinationQueueCodec {
    public val COMMAND: CommandKey = CommandKey("sales.destination-queue.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.destination-queue.read", 1)
    public const val JOB_KIND: String = "sales.destination-job"
    public const val CURSOR_KIND: String = "sales.destination-cursor"
    public const val JOB_SCHEMA: String = "sales.destination-job/v1"
    public const val CURSOR_SCHEMA: String = "sales.destination-cursor/v1"
    public const val IDEMPOTENCY_NAMESPACE: String = "sales.dest_job_idem"

    public fun command(operationId: OperationId, request: LocalDestinationQueueRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalDestinationQueueRequestV1): StoredBytes =
        localSalesEncode(request, LocalDestinationQueueRequestV1.serializer(), 4_096)
    public fun decode(body: StoredBytes): LocalDestinationQueueRequestV1 =
        localSalesDecode(body, LocalDestinationQueueRequestV1.serializer(), 4_096)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun decodeResult(body: StoredBytes): LocalDestinationQueueResultV1 =
        localSalesDecode(body, LocalDestinationQueueResultV1.serializer(), 16_384)
    public fun read(destination: LocalOutboxDestinationV1): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(LocalDestinationQueueQueryV1(destination), LocalDestinationQueueQueryV1.serializer(), 512))
    public fun decodeStatus(body: StoredBytes): LocalDestinationQueueStatusV1 =
        localSalesDecode(body, LocalDestinationQueueStatusV1.serializer(), 65_536)

    internal fun result(value: LocalDestinationQueueResultV1): StoredBytes =
        localSalesEncode(value, LocalDestinationQueueResultV1.serializer(), 16_384)
    internal fun jobKey(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(JOB_KIND, id)
    internal fun cursorId(destination: LocalOutboxDestinationV1): DomainId = DomainId(
        when (destination) {
            LocalOutboxDestinationV1.LOCAL_PRINTER -> "00000000-0000-4000-8000-000000000101"
            LocalOutboxDestinationV1.KDS_TICKET -> "00000000-0000-4000-8000-000000000102"
            LocalOutboxDestinationV1.STANDBY_REPLICATION -> "00000000-0000-4000-8000-000000000103"
            LocalOutboxDestinationV1.FISCAL_SUBMISSION -> "00000000-0000-4000-8000-000000000104"
            LocalOutboxDestinationV1.CENTRAL_SYNC_HELD -> "00000000-0000-4000-8000-000000000105"
        },
    )
    internal fun cursorKey(destination: LocalOutboxDestinationV1): AggregateKey =
        LocalSalesStoreProfile.key(CURSOR_KIND, cursorId(destination))
    internal fun jobClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("dest_job", id)
    internal fun idempotencyClaim(destination: LocalOutboxDestinationV1, key: String): ClaimKey =
        ClaimKey(IDEMPOTENCY_NAMESPACE, "${destination.name}/$key")
}

@Serializable
internal data class DestinationJobRecordV1(val scope: LocalSalesScope, val view: LocalDestinationJobViewV1)

@Serializable
internal data class DestinationCursorEntryV1(val sequenceNumber: Long, val jobId: DomainId, val state: LocalDestinationJobStateV1)

@Serializable
internal data class DestinationCursorRecordV1(
    val scope: LocalSalesScope,
    val destination: LocalOutboxDestinationV1,
    val revision: Revision,
    val lastEnqueuedSequence: Long,
    val contiguousAckedSequence: Long,
    /** Bounded unacked/recent entries for exact contiguous ACK calculation. */
    val entries: List<DestinationCursorEntryV1>,
) {
    fun toView(): LocalDestinationCursorViewV1 = LocalDestinationCursorViewV1(
        destination = destination,
        lastEnqueuedSequence = lastEnqueuedSequence,
        contiguousAckedSequence = contiguousAckedSequence,
        pendingCount = entries.count { it.state != LocalDestinationJobStateV1.ACKED },
        unknownCount = entries.count { it.state == LocalDestinationJobStateV1.OUTCOME_UNKNOWN },
    )
}

internal suspend fun readDestinationJob(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalDestinationJobViewV1>? =
    readDestinationJobFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readDestinationJob(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalDestinationJobViewV1>? =
    readDestinationJobFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readDestinationJobFrom(
    scope: BranchScope,
    id: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claimLookup: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalDestinationJobViewV1>? {
    val row = aggregate(LocalDestinationQueueCodec.jobKey(id))
    val claim = claimLookup(LocalDestinationQueueCodec.jobClaim(id))
    if (row == null) {
        requireLocalSalesSource(claim == null)
        return null
    }
    requireLocalSalesSource(row.schema == LocalDestinationQueueCodec.JOB_SCHEMA && claim == id)
    val record = decodeLocalSalesSource(row.payload, DestinationJobRecordV1.serializer(), 16_384)
    requireLocalSalesSource(record.scope.value() == scope && record.view.jobId == id && record.view.revision == row.domainRevision())
    return LocalSalesRow(row, record.view)
}

internal suspend fun readDestinationCursor(view: BusinessFactRead, destination: LocalOutboxDestinationV1): LocalSalesRow<DestinationCursorRecordV1>? =
    readDestinationCursorFrom(view.scope, destination) { view.aggregate(it) }

internal suspend fun readDestinationCursor(command: RuntimeHistoricalCommand, destination: LocalOutboxDestinationV1): LocalSalesRow<DestinationCursorRecordV1>? =
    readDestinationCursorFrom(command.scope, destination) { command.aggregateSource(it)?.row }

private suspend fun readDestinationCursorFrom(
    scope: BranchScope,
    destination: LocalOutboxDestinationV1,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
): LocalSalesRow<DestinationCursorRecordV1>? {
    val row = aggregate(LocalDestinationQueueCodec.cursorKey(destination)) ?: return null
    requireLocalSalesSource(row.schema == LocalDestinationQueueCodec.CURSOR_SCHEMA)
    val record = decodeLocalSalesSource(row.payload, DestinationCursorRecordV1.serializer(), 32_768)
    requireLocalSalesSource(record.scope.value() == scope && record.destination == destination && record.revision == row.domainRevision())
    return LocalSalesRow(row, record)
}

internal fun destinationQueueAuthorizationRequirement(
    scope: BranchScope,
    request: LocalDestinationQueueRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement {
    val (rev, reason) = when (request) {
        is LocalDestinationQueueRequestV1.Enqueue -> Revision(0) to "outbox.destination.enqueue"
        is LocalDestinationQueueRequestV1.RecordDelivery -> request.expectedRevision to "outbox.destination.delivery"
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.jobId, rev, semanticDigest, operationId, reason),
    )
}

internal fun destinationQueueResources(destination: LocalOutboxDestinationV1?, jobId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> = buildSet {
    destination?.let { add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, LocalDestinationQueueCodec.cursorId(it))) }
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, jobId))
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId))
}

internal fun proposeDestinationQueue(
    scope: BranchScope,
    request: LocalDestinationQueueRequestV1,
    existingJob: LocalSalesRow<LocalDestinationJobViewV1>?,
    cursor: LocalSalesRow<DestinationCursorRecordV1>?,
    existingIdemOwner: DomainId?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalDestinationQueueRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject("sales.destination-queue.refused",
            LocalDestinationQueueCodec.result(LocalDestinationQueueResultV1.Refused(reason)))
    fun jobWrite(view: LocalDestinationJobViewV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalDestinationQueueCodec.jobKey(view.jobId),
            before?.revision,
            LocalDestinationQueueCodec.JOB_SCHEMA,
            localSalesEncode(DestinationJobRecordV1(LocalSalesScope.from(scope), view), DestinationJobRecordV1.serializer(), 16_384),
        )
    fun cursorWrite(value: DestinationCursorRecordV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalDestinationQueueCodec.cursorKey(value.destination),
            before?.revision,
            LocalDestinationQueueCodec.CURSOR_SCHEMA,
            localSalesEncode(value, DestinationCursorRecordV1.serializer(), 32_768),
        )

    return try {
        when (request) {
            is LocalDestinationQueueRequestV1.Enqueue -> when {
                existingJob != null -> refuse(LocalDestinationQueueRefusalV1.JOB_ID_EXISTS)
                existingIdemOwner != null -> refuse(LocalDestinationQueueRefusalV1.DUPLICATE_IDEMPOTENCY_KEY)
                (cursor?.value?.entries?.count { it.state != LocalDestinationJobStateV1.ACKED } ?: 0) >= request.maxPendingDepth ->
                    refuse(LocalDestinationQueueRefusalV1.QUEUE_BACKPRESSURE_LIMIT)
                else -> {
                    val seq = (cursor?.value?.lastEnqueuedSequence ?: 0L) + 1L
                    val created = LocalDestinationJobViewV1(
                        jobId = request.jobId,
                        revision = Revision(0),
                        destination = request.destination,
                        sequenceNumber = seq,
                        sourceDocumentId = request.sourceDocumentId,
                        idempotencyKey = request.idempotencyKey,
                        payloadDigest = request.payloadDigest,
                        financialWork = request.financialWork,
                        state = LocalDestinationJobStateV1.QUEUED,
                        attemptCount = 0,
                        enqueuedAt = recordedAt,
                        lastUpdatedAt = recordedAt,
                    )
                    val nextEntries = (cursor?.value?.entries ?: emptyList()) +
                        DestinationCursorEntryV1(seq, request.jobId, LocalDestinationJobStateV1.QUEUED)
                    val nextCursor = DestinationCursorRecordV1(
                        scope = LocalSalesScope.from(scope),
                        destination = request.destination,
                        revision = cursor?.value?.revision?.next() ?: Revision(0),
                        lastEnqueuedSequence = seq,
                        contiguousAckedSequence = cursor?.value?.contiguousAckedSequence ?: 0L,
                        entries = nextEntries,
                    )
                    val cursorChange = try {
                        cursorWrite(nextCursor, cursor?.stored)
                    } catch (_: LocalSalesWireCapacityExceeded) {
                        return refuse(LocalDestinationQueueRefusalV1.QUEUE_BACKPRESSURE_LIMIT)
                    }
                    ProposedOutcome.Apply(
                        LocalDestinationQueueCodec.result(LocalDestinationQueueResultV1.Recorded(created, nextCursor.toView())),
                        listOf(jobWrite(created, null), cursorChange),
                        listOf(
                            ClaimChange.Acquire(LocalDestinationQueueCodec.jobClaim(created.jobId), created.jobId),
                            ClaimChange.Acquire(LocalDestinationQueueCodec.idempotencyClaim(request.destination, request.idempotencyKey), created.jobId),
                        ),
                    )
                }
            }
            is LocalDestinationQueueRequestV1.RecordDelivery -> when {
                existingJob == null || cursor == null -> refuse(LocalDestinationQueueRefusalV1.NOT_FOUND)
                existingJob.value.revision != request.expectedRevision -> refuse(LocalDestinationQueueRefusalV1.STALE_REVISION)
                existingJob.value.state == LocalDestinationJobStateV1.ACKED -> refuse(LocalDestinationQueueRefusalV1.ALREADY_ACKED)
                else -> {
                    val updated = existingJob.value.copy(
                        revision = existingJob.value.revision.next(),
                        state = request.outcome,
                        attemptCount = existingJob.value.attemptCount + 1,
                        lastDiagnosticCode = request.diagnosticCode,
                        lastUpdatedAt = recordedAt,
                    )
                    val updatedEntries = cursor.value.entries.map { entry ->
                        if (entry.jobId == updated.jobId) entry.copy(state = request.outcome) else entry
                    }.sortedBy { it.sequenceNumber }
                    var contiguous = cursor.value.contiguousAckedSequence
                    for (entry in updatedEntries) {
                        if (entry.sequenceNumber == contiguous + 1L && entry.state == LocalDestinationJobStateV1.ACKED) {
                            contiguous = entry.sequenceNumber
                        } else if (entry.sequenceNumber > contiguous) {
                            break
                        }
                    }
                    val retainedEntries = updatedEntries.filter { it.sequenceNumber > contiguous }
                    val nextCursor = cursor.value.copy(
                        revision = cursor.value.revision.next(),
                        contiguousAckedSequence = contiguous,
                        entries = retainedEntries,
                    )
                    ProposedOutcome.Apply(
                        LocalDestinationQueueCodec.result(LocalDestinationQueueResultV1.Recorded(updated, nextCursor.toView())),
                        listOf(jobWrite(updated, existingJob.stored), cursorWrite(nextCursor, cursor.stored)),
                        emptyList(),
                    )
                }
            }
        }
    } catch (_: LocalSalesWireCapacityExceeded) {
        refuse(LocalDestinationQueueRefusalV1.QUEUE_BACKPRESSURE_LIMIT)
    } catch (_: LocalSalesCapacityExceeded) {
        refuse(LocalDestinationQueueRefusalV1.QUEUE_BACKPRESSURE_LIMIT)
    }
}

public class LocalDestinationQueueHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalDestinationQueueCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalDestinationQueueCodec.JOB_KIND, LocalDestinationQueueCodec.CURSOR_KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE, LocalDestinationQueueCodec.IDEMPOTENCY_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalDestinationQueueCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalDestinationQueueCodec.decode(normalized)
        val req = destinationQueueAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val existingJob: LocalSalesRow<LocalDestinationJobViewV1>?
        val dest: LocalOutboxDestinationV1?
        val cursor: LocalSalesRow<DestinationCursorRecordV1>?
        try {
            existingJob = readDestinationJob(view, request.jobId)
            dest = when (request) {
                is LocalDestinationQueueRequestV1.Enqueue -> request.destination
                is LocalDestinationQueueRequestV1.RecordDelivery -> existingJob?.value?.destination
            }
            cursor = dest?.let { readDestinationCursor(view, it) }
        } catch (_: LocalSalesSourceUnavailable) {
            val res = destinationQueueResources((request as? LocalDestinationQueueRequestV1.Enqueue)?.destination, request.jobId, context.originalActorId)
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = res
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    ProposedOutcome.Reject("sales.destination-queue.refused",
                        LocalDestinationQueueCodec.result(LocalDestinationQueueResultV1.Refused(LocalDestinationQueueRefusalV1.NOT_FOUND)))
            }
        }
        val idemOwner = if (request is LocalDestinationQueueRequestV1.Enqueue)
            view.claim(LocalDestinationQueueCodec.idempotencyClaim(request.destination, request.idempotencyKey)) else null
        val res = destinationQueueResources(dest, request.jobId, context.originalActorId)
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = res
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return proposeDestinationQueue(context.scope, request, existingJob, cursor, idemOwner, recordedAt)
            }
        }
    }
}

public class LocalDestinationQueueReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalDestinationQueueCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalDestinationQueueQueryV1.serializer(), 512),
            LocalDestinationQueueQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalDestinationQueueQueryV1.serializer(), 512)
        val cursor = readDestinationCursor(view, query.destination)?.value
        val cursorView = cursor?.toView() ?: LocalDestinationCursorViewV1(query.destination, 0L, 0L, 0, 0)
        val jobs = cursor?.entries?.mapNotNull { readDestinationJob(view, it.jobId)?.value }.orEmpty()
        val binding = ActionBinding(LocalDestinationQueueCodec.cursorId(query.destination), Revision(0), context.semanticDigest, null, "outbox.destination.read")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM), context.scope, binding))
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(LocalDestinationQueueStatusV1(cursorView, jobs), LocalDestinationQueueStatusV1.serializer(), 65_536)
            }
        }
    }
}
