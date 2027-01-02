package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.CashSession
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.CashSessions
import com.ukkera.pos.sales.SalesSnapshotBinding
import com.ukkera.pos.sales.SalesSnapshotCodec
import com.ukkera.pos.sales.SalesSnapshotKind
import com.ukkera.pos.sales.salesAuthorizationRequirement
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Supplied-unpaid incidents, later collection without resale/reissue, and authorized write-off
 * (LF-FULFIL-04, PAY-14, #31, #176, #177).
 *
 * Example: 300 EGP supplied, 100 EGP collected -> retains 200 EGP supplied-unpaid incident,
 * NEVER recorded as employee drawer shortage or customer credit. Later collection belongs to
 * the current cash session without resale or stock reissue. Authorized write-off records
 * explicit reason + accounting/fiscal mapping with zero cash movement.
 */
@Serializable
public enum class LocalSuppliedUnpaidStateV1 { OPEN, PARTIALLY_COLLECTED, SETTLED_COLLECTED, WRITTEN_OFF }

@Serializable
public sealed interface LocalSuppliedUnpaidRequestV1 {
    public val incidentId: DomainId

    @Serializable @SerialName("RECORD_INCIDENT")
    public data class RecordIncident(
        override val incidentId: DomainId,
        public val sourceOrderId: DomainId,
        public val suppliedAmount: Money,
        public val initiallyCollectedAmount: Money,
        public val reason: String,
    ) : LocalSuppliedUnpaidRequestV1 {
        init {
            require(suppliedAmount.currency == initiallyCollectedAmount.currency)
            require(suppliedAmount.minor > 0L && initiallyCollectedAmount.minor >= 0L && initiallyCollectedAmount.minor < suppliedAmount.minor)
            require(reason.length in 1..128 && reason.none { it.isISOControl() })
        }
    }

    /** Later recovery payment on the existing supplied-unpaid incident; no resale or stock reissue. */
    @Serializable @SerialName("RECORD_LATER_COLLECTION")
    public data class RecordLaterCollection(
        override val incidentId: DomainId,
        public val expectedRevision: Revision,
        public val collectionId: DomainId,
        public val collectingSessionId: DomainId,
        public val amount: Money,
    ) : LocalSuppliedUnpaidRequestV1 {
        init { require(amount.minor > 0L) }
    }

    /** Supervisor-authorized write-off with explicit reason & accounting code; zero cash movement. */
    @Serializable @SerialName("WRITE_OFF")
    public data class WriteOff(
        override val incidentId: DomainId,
        public val expectedRevision: Revision,
        public val accountingWriteOffCode: String,
        public val reason: String,
    ) : LocalSuppliedUnpaidRequestV1 {
        init {
            require(accountingWriteOffCode.length in 1..32 && accountingWriteOffCode.none { it.isISOControl() })
            require(reason.length in 1..128 && reason.none { it.isISOControl() })
        }
    }
}

@Serializable
public data class LocalSuppliedUnpaidCollectionV1(
    public val collectionId: DomainId,
    public val collectingSessionId: DomainId,
    public val collectorActorId: DomainId,
    public val amount: Money,
    public val recordedAt: UtcInstant,
)

@Serializable
public data class LocalSuppliedUnpaidViewV1(
    public val incidentId: DomainId,
    public val revision: Revision,
    public val sourceOrderId: DomainId,
    public val suppliedAmount: Money,
    public val initiallyCollectedAmount: Money,
    public val laterCollectedTotal: Money,
    public val writtenOffAmount: Money,
    public val remainingUnpaidAmount: Money,
    public val state: LocalSuppliedUnpaidStateV1,
    /** Explicit invariant: supplied-unpaid incident is NEVER employee shortage or customer credit. */
    public val employeeShortageCreated: Boolean = false,
    public val resaleOrReissueCreated: Boolean = false,
    public val reason: String,
    public val collections: List<LocalSuppliedUnpaidCollectionV1> = emptyList(),
    public val writeOffAccountingCode: String? = null,
    public val writeOffReason: String? = null,
    public val writeOffActorId: DomainId? = null,
    public val recordedByActorId: DomainId,
    public val recordedAt: UtcInstant,
    public val lastUpdatedAt: UtcInstant,
)

@Serializable
public enum class LocalSuppliedUnpaidRefusalV1 {
    INCIDENT_ID_EXISTS,
    NOT_FOUND,
    STALE_REVISION,
    ALREADY_CLOSED,
    CURRENCY_MISMATCH,
    AMOUNT_EXCEEDS_REMAINING,
    DUPLICATE_COLLECTION,
    SESSION_NOT_FOUND,
    SESSION_NOT_OPEN,
    NOT_SESSION_CUSTODIAN,
    SELF_WRITE_OFF_FORBIDDEN,
}

@Serializable
public sealed interface LocalSuppliedUnpaidResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val incident: LocalSuppliedUnpaidViewV1) : LocalSuppliedUnpaidResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalSuppliedUnpaidRefusalV1) : LocalSuppliedUnpaidResultV1
}

@Serializable
public data class LocalSuppliedUnpaidQueryV1(public val incidentId: DomainId)

@Serializable
public sealed interface LocalSuppliedUnpaidReadResultV1 {
    @Serializable @SerialName("NOT_FOUND")
    public data object NotFound : LocalSuppliedUnpaidReadResultV1
    @Serializable @SerialName("FOUND")
    public data class Found(public val incident: LocalSuppliedUnpaidViewV1) : LocalSuppliedUnpaidReadResultV1
}

public object LocalSuppliedUnpaidCodec {
    public val COMMAND: CommandKey = CommandKey("sales.supplied-unpaid.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.supplied-unpaid.read", 1)
    public const val KIND: String = "sales.supplied-unpaid"
    public const val SCHEMA: String = "sales.supplied-unpaid/v1"

    public fun command(operationId: OperationId, request: LocalSuppliedUnpaidRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalSuppliedUnpaidRequestV1): StoredBytes =
        localSalesEncode(request, LocalSuppliedUnpaidRequestV1.serializer(), 4_096)
    public fun decode(body: StoredBytes): LocalSuppliedUnpaidRequestV1 =
        localSalesDecode(body, LocalSuppliedUnpaidRequestV1.serializer(), 4_096)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun decodeResult(body: StoredBytes): LocalSuppliedUnpaidResultV1 =
        localSalesDecode(body, LocalSuppliedUnpaidResultV1.serializer(), 16_384)
    public fun read(incidentId: DomainId): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(LocalSuppliedUnpaidQueryV1(incidentId), LocalSuppliedUnpaidQueryV1.serializer(), 512))
    public fun decodeRead(body: StoredBytes): LocalSuppliedUnpaidReadResultV1 =
        localSalesDecode(body, LocalSuppliedUnpaidReadResultV1.serializer(), 16_384)

    internal fun result(value: LocalSuppliedUnpaidResultV1): StoredBytes =
        localSalesEncode(value, LocalSuppliedUnpaidResultV1.serializer(), 16_384)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("supplied_unpaid", id)
}

@Serializable
internal data class SuppliedUnpaidRecordV1(val scope: LocalSalesScope, val view: LocalSuppliedUnpaidViewV1)

internal suspend fun readSuppliedUnpaid(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalSuppliedUnpaidViewV1>? =
    readSuppliedUnpaidFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readSuppliedUnpaid(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalSuppliedUnpaidViewV1>? =
    readSuppliedUnpaidFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readSuppliedUnpaidFrom(
    scope: BranchScope,
    id: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claimLookup: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalSuppliedUnpaidViewV1>? {
    val row = aggregate(LocalSuppliedUnpaidCodec.key(id))
    val claim = claimLookup(LocalSuppliedUnpaidCodec.idClaim(id))
    if (row == null) {
        requireLocalSalesSource(claim == null)
        return null
    }
    requireLocalSalesSource(row.schema == LocalSuppliedUnpaidCodec.SCHEMA && claim == id)
    val record = decodeLocalSalesSource(row.payload, SuppliedUnpaidRecordV1.serializer(), 16_384)
    requireLocalSalesSource(record.scope.value() == scope && record.view.incidentId == id && record.view.revision == row.domainRevision())
    return LocalSalesRow(row, record.view)
}

internal suspend fun readSuppliedUnpaidCashSession(
    view: BusinessFactRead,
    sessionId: DomainId,
): LocalSalesRow<CashSession>? =
    readSuppliedUnpaidCashSessionFrom(view.scope, sessionId, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readSuppliedUnpaidCashSession(
    command: RuntimeHistoricalCommand,
    sessionId: DomainId,
): LocalSalesRow<CashSession>? =
    readSuppliedUnpaidCashSessionFrom(command.scope, sessionId, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readSuppliedUnpaidCashSessionFrom(
    scope: BranchScope,
    sessionId: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claimLookup: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<CashSession>? {
    val row = aggregate(CashNonSaleStoreProfile.sessionKey(sessionId))
    val claim = claimLookup(LocalSalesStoreProfile.unique("cash_session", sessionId))
    if (row == null) {
        requireLocalSalesSource(claim == null)
        return null
    }
    requireLocalSalesSource(row.schema == CashNonSaleStoreProfile.SESSION_SCHEMA && claim == sessionId)
    val value = SalesSnapshotCodec.decodeCashSession(
        row.text(),
        SalesSnapshotBinding(SalesSnapshotKind.CASH_SESSION, scope, sessionId, row.domainRevision()),
    )
    return LocalSalesRow(row, value)
}

internal fun suppliedUnpaidAuthorizationRequirement(
    scope: BranchScope,
    request: LocalSuppliedUnpaidRequestV1,
    actorId: DomainId,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
    sessionCustodianId: DomainId? = null,
): AuthorizationRequirement = when (request) {
    is LocalSuppliedUnpaidRequestV1.RecordIncident -> salesAuthorizationRequirement(
        SecurityAction.ORDER_EDIT,
        scope,
        request.incidentId,
        Revision(0),
        operationId,
        semanticDigest,
        "unpaid.incident.record",
        actorId,
    )
    is LocalSuppliedUnpaidRequestV1.RecordLaterCollection -> salesAuthorizationRequirement(
        SecurityAction.CASH_MOVE,
        scope,
        request.incidentId,
        request.expectedRevision,
        operationId,
        semanticDigest,
        "unpaid.incident.collect",
        sessionCustodianId ?: actorId,
        request.amount,
    )
    is LocalSuppliedUnpaidRequestV1.WriteOff -> salesAuthorizationRequirement(
        SecurityAction.CASH_REVIEW,
        scope,
        request.incidentId,
        request.expectedRevision,
        operationId,
        semanticDigest,
        "unpaid.incident.writeoff",
        actorId,
    )
}

internal fun suppliedUnpaidResources(
    incidentId: DomainId,
    actorId: DomainId,
    collectingSessionId: DomainId? = null,
): Set<RecoveryResourceKey> = buildSet {
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, incidentId))
    add(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId))
    collectingSessionId?.let { add(cashResource(it)) }
}

internal fun proposeSuppliedUnpaid(
    scope: BranchScope,
    actorId: DomainId,
    operationId: OperationId,
    request: LocalSuppliedUnpaidRequestV1,
    current: LocalSalesRow<LocalSuppliedUnpaidViewV1>?,
    recordedAt: UtcInstant,
    collectingSession: LocalSalesRow<CashSession>? = null,
    cashSourceClaimed: Boolean = false,
): ProposedOutcome {
    fun refuse(reason: LocalSuppliedUnpaidRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject("sales.supplied-unpaid.refused",
            LocalSuppliedUnpaidCodec.result(LocalSuppliedUnpaidResultV1.Refused(reason)))
    fun write(next: LocalSuppliedUnpaidViewV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalSuppliedUnpaidCodec.key(next.incidentId),
            before?.revision,
            LocalSuppliedUnpaidCodec.SCHEMA,
            localSalesEncode(SuppliedUnpaidRecordV1(LocalSalesScope.from(scope), next), SuppliedUnpaidRecordV1.serializer(), 16_384),
        )

    return try { when (request) {
        is LocalSuppliedUnpaidRequestV1.RecordIncident -> when {
            current != null -> refuse(LocalSuppliedUnpaidRefusalV1.INCIDENT_ID_EXISTS)
            else -> {
                val cur = request.suppliedAmount.currency
                val rem = Money(cur, request.suppliedAmount.minor - request.initiallyCollectedAmount.minor)
                val created = LocalSuppliedUnpaidViewV1(
                    incidentId = request.incidentId,
                    revision = Revision(0),
                    sourceOrderId = request.sourceOrderId,
                    suppliedAmount = request.suppliedAmount,
                    initiallyCollectedAmount = request.initiallyCollectedAmount,
                    laterCollectedTotal = Money(cur, 0L),
                    writtenOffAmount = Money(cur, 0L),
                    remainingUnpaidAmount = rem,
                    state = LocalSuppliedUnpaidStateV1.OPEN,
                    employeeShortageCreated = false,
                    resaleOrReissueCreated = false,
                    reason = request.reason,
                    recordedByActorId = actorId,
                    recordedAt = recordedAt,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalSuppliedUnpaidCodec.result(LocalSuppliedUnpaidResultV1.Recorded(created)),
                    listOf(write(created, null)),
                    listOf(ClaimChange.Acquire(LocalSuppliedUnpaidCodec.idClaim(created.incidentId), created.incidentId)),
                )
            }
        }
        is LocalSuppliedUnpaidRequestV1.RecordLaterCollection -> when {
            current == null -> refuse(LocalSuppliedUnpaidRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalSuppliedUnpaidRefusalV1.STALE_REVISION)
            current.value.state in setOf(LocalSuppliedUnpaidStateV1.SETTLED_COLLECTED, LocalSuppliedUnpaidStateV1.WRITTEN_OFF) ->
                refuse(LocalSuppliedUnpaidRefusalV1.ALREADY_CLOSED)
            request.amount.currency != current.value.remainingUnpaidAmount.currency ->
                refuse(LocalSuppliedUnpaidRefusalV1.CURRENCY_MISMATCH)
            current.value.collections.any { it.collectionId == request.collectionId } || cashSourceClaimed ->
                refuse(LocalSuppliedUnpaidRefusalV1.DUPLICATE_COLLECTION)
            request.amount.minor > current.value.remainingUnpaidAmount.minor ->
                refuse(LocalSuppliedUnpaidRefusalV1.AMOUNT_EXCEEDS_REMAINING)
            collectingSession == null -> refuse(LocalSuppliedUnpaidRefusalV1.SESSION_NOT_FOUND)
            collectingSession.value.status != CashSessionStatus.OPEN -> refuse(LocalSuppliedUnpaidRefusalV1.SESSION_NOT_OPEN)
            collectingSession.value.custodianId != actorId -> refuse(LocalSuppliedUnpaidRefusalV1.NOT_SESSION_CUSTODIAN)
            collectingSession.value.expectedCash.currency != request.amount.currency ->
                refuse(LocalSuppliedUnpaidRefusalV1.CURRENCY_MISMATCH)
            else -> {
                val (afterSession, movement) = CashSessions.applySuppliedUnpaidCollection(
                    session = collectingSession.value,
                    actorId = actorId,
                    operationId = operationId,
                    sourceId = request.collectionId,
                    amount = request.amount,
                    recordedAt = recordedAt.value,
                    reason = "Supplied-unpaid recovery collection for incident ${request.incidentId.value}",
                )
                val cur = current.value.remainingUnpaidAmount.currency
                val newLater = Money(cur, current.value.laterCollectedTotal.minor + request.amount.minor)
                val newRem = Money(cur, current.value.remainingUnpaidAmount.minor - request.amount.minor)
                val nextState = if (newRem.minor == 0L) LocalSuppliedUnpaidStateV1.SETTLED_COLLECTED
                else LocalSuppliedUnpaidStateV1.PARTIALLY_COLLECTED
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    laterCollectedTotal = newLater,
                    remainingUnpaidAmount = newRem,
                    state = nextState,
                    collections = current.value.collections + LocalSuppliedUnpaidCollectionV1(
                        request.collectionId, request.collectingSessionId, actorId, request.amount, recordedAt,
                    ),
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalSuppliedUnpaidCodec.result(LocalSuppliedUnpaidResultV1.Recorded(updated)),
                    listOf(
                        write(updated, current.stored),
                        cashWrite(afterSession, collectingSession.stored),
                        cashMovementLiteralWrite(scope, operationId, actorId, movement, recordedAt),
                    ),
                    listOf(ClaimChange.Acquire(CashNonSaleStoreProfile.cashSourceClaim(request.collectionId), collectingSession.value.id)),
                )
            }
        }
        is LocalSuppliedUnpaidRequestV1.WriteOff -> when {
            current == null -> refuse(LocalSuppliedUnpaidRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalSuppliedUnpaidRefusalV1.STALE_REVISION)
            current.value.state in setOf(LocalSuppliedUnpaidStateV1.SETTLED_COLLECTED, LocalSuppliedUnpaidStateV1.WRITTEN_OFF) ->
                refuse(LocalSuppliedUnpaidRefusalV1.ALREADY_CLOSED)
            actorId == current.value.recordedByActorId ->
                refuse(LocalSuppliedUnpaidRefusalV1.SELF_WRITE_OFF_FORBIDDEN)
            else -> {
                val cur = current.value.remainingUnpaidAmount.currency
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    writtenOffAmount = current.value.remainingUnpaidAmount,
                    remainingUnpaidAmount = Money(cur, 0L),
                    state = LocalSuppliedUnpaidStateV1.WRITTEN_OFF,
                    writeOffAccountingCode = request.accountingWriteOffCode,
                    writeOffReason = request.reason,
                    writeOffActorId = actorId,
                    lastUpdatedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalSuppliedUnpaidCodec.result(LocalSuppliedUnpaidResultV1.Recorded(updated)),
                    listOf(write(updated, current.stored)),
                    emptyList(),
                )
            }
        }
    }
    } catch (_: LocalSalesWireCapacityExceeded) {
        refuse(LocalSuppliedUnpaidRefusalV1.ALREADY_CLOSED)
    } catch (_: LocalSalesCapacityExceeded) {
        refuse(LocalSuppliedUnpaidRefusalV1.ALREADY_CLOSED)
    } catch (_: com.ukkera.pos.sales.SalesRuleViolation) {
        refuse(LocalSuppliedUnpaidRefusalV1.SESSION_NOT_OPEN)
    } catch (_: ArithmeticException) {
        refuse(LocalSuppliedUnpaidRefusalV1.AMOUNT_EXCEEDS_REMAINING)
    }
}

public class LocalSuppliedUnpaidHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalSuppliedUnpaidCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(
        LocalSuppliedUnpaidCodec.KIND,
        CashNonSaleStoreProfile.SESSION_KIND,
        LocalSalesStoreProfile.MOVEMENT_KIND,
    )
    override public val claimNamespaces: Set<String> = setOf(
        LocalSalesStoreProfile.UNIQUE_NAMESPACE,
        CashNonSaleStoreProfile.CASH_SOURCE_NAMESPACE,
    )
    override public fun normalize(input: StoredBytes): StoredBytes = LocalSuppliedUnpaidCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalSuppliedUnpaidCodec.decode(normalized)
        val res = suppliedUnpaidResources(
            request.incidentId, context.originalActorId,
            (request as? LocalSuppliedUnpaidRequestV1.RecordLaterCollection)?.collectingSessionId,
        )
        val current: LocalSalesRow<LocalSuppliedUnpaidViewV1>?
        val collectingSession: LocalSalesRow<CashSession>?
        try {
            current = readSuppliedUnpaid(view, request.incidentId)
            collectingSession = if (request is LocalSuppliedUnpaidRequestV1.RecordLaterCollection) {
                readSuppliedUnpaidCashSession(view, request.collectingSessionId)
            } else null
        } catch (_: LocalSalesSourceUnavailable) {
            val req = suppliedUnpaidAuthorizationRequirement(
                context.scope, request, context.originalActorId, context.operationId, context.semanticDigest, null,
            )
            return object : PreparedMutation() {
                override val requirement: AuthorizationRequirement = req
                override val affectedResources: Set<RecoveryResourceKey> = res
                override val allowsActionApproval: Boolean = false
                override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                    ProposedOutcome.Reject("sales.supplied-unpaid.refused",
                        LocalSuppliedUnpaidCodec.result(LocalSuppliedUnpaidResultV1.Refused(LocalSuppliedUnpaidRefusalV1.NOT_FOUND)))
            }
        }
        val cashSourceClaimed = if (request is LocalSuppliedUnpaidRequestV1.RecordLaterCollection) {
            view.claim(CashNonSaleStoreProfile.cashSourceClaim(request.collectionId)) != null ||
                view.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.MOVEMENT_KIND, request.collectionId)) != null
        } else false
        val req = suppliedUnpaidAuthorizationRequirement(
            context.scope, request, context.originalActorId, context.operationId, context.semanticDigest,
            collectingSession?.value?.custodianId,
        )
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = res
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return proposeSuppliedUnpaid(
                    context.scope, context.originalActorId, context.operationId, request, current, recordedAt,
                    collectingSession, cashSourceClaimed,
                )
            }
        }
    }
}

public class LocalSuppliedUnpaidReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalSuppliedUnpaidCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalSuppliedUnpaidQueryV1.serializer(), 512),
            LocalSuppliedUnpaidQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalSuppliedUnpaidQueryV1.serializer(), 512)
        val found = readSuppliedUnpaid(view, query.incidentId)?.value
        val binding = ActionBinding(query.incidentId, Revision(0), context.semanticDigest, null, "unpaid.incident.read")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM), context.scope, binding))
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                val res = found?.let { LocalSuppliedUnpaidReadResultV1.Found(it) } ?: LocalSuppliedUnpaidReadResultV1.NotFound
                return localSalesEncode(res, LocalSuppliedUnpaidReadResultV1.serializer(), 16_384)
            }
        }
    }
}
