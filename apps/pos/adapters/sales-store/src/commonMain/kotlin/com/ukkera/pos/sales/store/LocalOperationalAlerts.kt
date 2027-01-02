package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Local operational alerts and honest acknowledgement (LF-REPORT-04, #180).
 * Local alerts operate fully offline with recipient, severity, threshold, quiet hours,
 * deduplication, and explicit acknowledgement/resolution. Sensitive previews remain OFF
 * by default. Acknowledgement and resolution NEVER alter money, stock, or obligations.
 */
@Serializable
public enum class LocalOperationalAlertCategoryV1 {
    STOCK_SHORTAGE,
    EXPIRY_WARNING,
    PREP_DELAY,
    PAYMENT_UNRESOLVED,
    REFUND_UNRESOLVED,
    CASH_VARIANCE,
    PURCHASE_DISCREPANCY,
    MASTER_UNAVAILABLE,
    STORAGE_CAPACITY,
}

@Serializable
public enum class LocalOperationalAlertSeverityV1 { INFO, WARNING, CRITICAL }

@Serializable
public enum class LocalOperationalAlertStatusV1 { OPEN, ACKNOWLEDGED, RESOLVED }

/** Quiet-hours window in UTC minutes-of-day (0..1439). Critical alerts bypass quiet hours when set. */
@Serializable
public data class LocalAlertQuietHoursV1(
    public val startMinuteUtc: Int,
    public val endMinuteUtc: Int,
    public val bypassForCritical: Boolean = true,
) {
    init {
        require(startMinuteUtc in 0..1439 && endMinuteUtc in 0..1439 && startMinuteUtc != endMinuteUtc)
    }
}

@Serializable
public sealed interface LocalOperationalAlertRequestV1 {
    public val alertId: DomainId

    @Serializable @SerialName("RAISE")
    public data class Raise(
        override val alertId: DomainId,
        public val category: LocalOperationalAlertCategoryV1,
        public val severity: LocalOperationalAlertSeverityV1,
        /** Stable key for active-alert deduplication (e.g., "cash_variance/<sessionId>"). */
        public val dedupKey: String,
        /** Safe typed code only; never raw customer contact, cost, margin, or private payment ref. */
        public val summaryCode: String,
        public val relatedDocumentId: DomainId? = null,
        public val recipientActorId: DomainId? = null,
        public val thresholdValue: Long? = null,
        public val observedValue: Long? = null,
        public val quietHours: LocalAlertQuietHoursV1? = null,
        /** Sensitive previews are strictly off by default (LF-REPORT-04). */
        public val sensitivePreviewEnabled: Boolean = false,
    ) : LocalOperationalAlertRequestV1 {
        init {
            require(dedupKey.length in 1..96 && dedupKey.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in setOf('.', '_', '-', '/', ':') })
            require(summaryCode.length in 1..64 && summaryCode.all { it in 'a'..'z' || it in '0'..'9' || it in setOf('.', '_', '-') })
        }
    }

    /** Records operator/time/reason only; NEVER mutates underlying money, stock, or obligations. */
    @Serializable @SerialName("ACKNOWLEDGE")
    public data class Acknowledge(
        override val alertId: DomainId,
        public val expectedRevision: Revision,
        public val reason: String,
    ) : LocalOperationalAlertRequestV1 {
        init {
            require(reason.length in 1..128 && reason.none { it.isISOControl() })
        }
    }

    /** Marks the operational condition resolved and releases its active dedup claim; zero financial mutation. */
    @Serializable @SerialName("RESOLVE")
    public data class Resolve(
        override val alertId: DomainId,
        public val expectedRevision: Revision,
        public val reason: String,
    ) : LocalOperationalAlertRequestV1 {
        init {
            require(reason.length in 1..128 && reason.none { it.isISOControl() })
        }
    }
}

@Serializable
public data class LocalOperationalAlertViewV1(
    public val alertId: DomainId,
    public val revision: Revision,
    public val category: LocalOperationalAlertCategoryV1,
    public val severity: LocalOperationalAlertSeverityV1,
    public val status: LocalOperationalAlertStatusV1,
    public val dedupKey: String,
    public val summaryCode: String,
    public val relatedDocumentId: DomainId? = null,
    public val recipientActorId: DomainId? = null,
    public val thresholdValue: Long? = null,
    public val observedValue: Long? = null,
    public val quietHours: LocalAlertQuietHoursV1? = null,
    public val sensitivePreviewEnabled: Boolean = false,
    public val raisedByActorId: DomainId,
    public val raisedOperationId: OperationId,
    public val raisedAt: UtcInstant,
    public val acknowledgedByActorId: DomainId? = null,
    public val acknowledgedOperationId: OperationId? = null,
    public val acknowledgedAt: UtcInstant? = null,
    public val acknowledgementReason: String? = null,
    public val resolvedByActorId: DomainId? = null,
    public val resolvedOperationId: OperationId? = null,
    public val resolvedAt: UtcInstant? = null,
    public val resolutionReason: String? = null,
)

@Serializable
public enum class LocalOperationalAlertRefusalV1 {
    ALERT_ID_EXISTS,
    DUPLICATE_ACTIVE_ALERT,
    NOT_FOUND,
    STALE_REVISION,
    ALREADY_ACKNOWLEDGED,
    ALREADY_RESOLVED,
}

@Serializable
public sealed interface LocalOperationalAlertResultV1 {
    @Serializable @SerialName("RECORDED")
    public data class Recorded(public val alert: LocalOperationalAlertViewV1) : LocalOperationalAlertResultV1
    @Serializable @SerialName("REFUSED")
    public data class Refused(public val reason: LocalOperationalAlertRefusalV1) : LocalOperationalAlertResultV1
}

@Serializable
public data class LocalOperationalAlertQueryV1(
    public val after: DomainId? = null,
    public val limit: Int = 20,
    public val openOnly: Boolean = false,
) {
    init {
        require(limit in 1..50)
    }
}

@Serializable
public data class LocalOperationalAlertPageV1(
    public val alerts: List<LocalOperationalAlertViewV1>,
    public val nextAfter: DomainId? = null,
    public val openCount: Int,
    public val unacknowledgedCount: Int,
)

public object LocalOperationalAlertCodec {
    public val COMMAND: CommandKey = CommandKey("sales.operational-alert.write", 1)
    public val QUERY: ReadKey = ReadKey("sales.operational-alert.read", 1)
    public const val KIND: String = "sales.operational-alert"
    public const val SCHEMA: String = "sales.operational-alert/v1"
    public const val DEDUP_NAMESPACE: String = "sales.alert_dedup"
    public fun command(operationId: OperationId, request: LocalOperationalAlertRequestV1): MutationRequest =
        MutationRequest(operationId, COMMAND, encode(request))
    public fun encode(request: LocalOperationalAlertRequestV1): StoredBytes =
        localSalesEncode(request, LocalOperationalAlertRequestV1.serializer(), 4_096)
    public fun decode(body: StoredBytes): LocalOperationalAlertRequestV1 =
        localSalesDecode(body, LocalOperationalAlertRequestV1.serializer(), 4_096)
    public fun normalize(body: StoredBytes): StoredBytes = encode(decode(body))
    public fun read(query: LocalOperationalAlertQueryV1 = LocalOperationalAlertQueryV1()): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(query, LocalOperationalAlertQueryV1.serializer(), 1_024))
    public fun decodeResult(body: StoredBytes): LocalOperationalAlertResultV1 =
        localSalesDecode(body, LocalOperationalAlertResultV1.serializer(), 16_384)
    public fun decodePage(body: StoredBytes): LocalOperationalAlertPageV1 =
        localSalesDecode(body, LocalOperationalAlertPageV1.serializer(), 65_536)
    internal fun result(value: LocalOperationalAlertResultV1): StoredBytes =
        localSalesEncode(value, LocalOperationalAlertResultV1.serializer(), 16_384)
    internal fun key(id: DomainId): AggregateKey = LocalSalesStoreProfile.key(KIND, id)
    internal fun idClaim(id: DomainId): ClaimKey = LocalSalesStoreProfile.unique("operational_alert", id)
    internal fun dedupClaim(dedupKey: String): ClaimKey = ClaimKey(DEDUP_NAMESPACE, dedupKey)
}

@Serializable
internal data class OperationalAlertRecordV1(val scope: LocalSalesScope, val view: LocalOperationalAlertViewV1)

internal suspend fun readStoredAlert(view: BusinessFactRead, id: DomainId): LocalSalesRow<LocalOperationalAlertViewV1>? =
    readStoredAlertFrom(view.scope, id, { view.aggregate(it) }, { view.claim(it) })

internal suspend fun readStoredAlert(command: RuntimeHistoricalCommand, id: DomainId): LocalSalesRow<LocalOperationalAlertViewV1>? =
    readStoredAlertFrom(command.scope, id, { command.aggregateSource(it)?.row }, { command.claim(it) })

private suspend fun readStoredAlertFrom(
    scope: BranchScope,
    id: DomainId,
    aggregate: suspend (AggregateKey) -> StoredAggregate?,
    claimLookup: suspend (ClaimKey) -> DomainId?,
): LocalSalesRow<LocalOperationalAlertViewV1>? {
    val row = aggregate(LocalOperationalAlertCodec.key(id))
    val claim = claimLookup(LocalOperationalAlertCodec.idClaim(id))
    if (row == null) {
        requireLocalSalesSource(claim == null)
        return null
    }
    requireLocalSalesSource(row.schema == LocalOperationalAlertCodec.SCHEMA && claim == id)
    val record = decodeLocalSalesSource(row.payload, OperationalAlertRecordV1.serializer(), 16_384)
    val alert = record.view
    requireLocalSalesSource(record.scope.value() == scope && alert.alertId == id && alert.revision == row.domainRevision())
    val dedup = claimLookup(LocalOperationalAlertCodec.dedupClaim(alert.dedupKey))
    if (alert.status == LocalOperationalAlertStatusV1.RESOLVED) {
        requireLocalSalesSource(dedup != id)
    } else {
        requireLocalSalesSource(dedup == id)
    }
    return LocalSalesRow(row, alert)
}

internal fun alertAuthorizationRequirement(
    scope: BranchScope,
    request: LocalOperationalAlertRequestV1,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement {
    val (revision, reason) = when (request) {
        is LocalOperationalAlertRequestV1.Raise -> Revision(0) to "alert.raise"
        is LocalOperationalAlertRequestV1.Acknowledge -> request.expectedRevision to "alert.acknowledge"
        is LocalOperationalAlertRequestV1.Resolve -> request.expectedRevision to "alert.resolve"
    }
    return AuthorizationRequirement(
        Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM),
        scope,
        ActionBinding(request.alertId, revision, semanticDigest, operationId, reason),
    )
}

internal fun alertResources(alertId: DomainId, actorId: DomainId): Set<RecoveryResourceKey> =
    setOf(
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, alertId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, actorId),
    )

internal fun proposeOperationalAlert(
    scope: BranchScope,
    actorId: DomainId,
    operationId: OperationId,
    request: LocalOperationalAlertRequestV1,
    current: LocalSalesRow<LocalOperationalAlertViewV1>?,
    existingDedupOwner: DomainId?,
    recordedAt: UtcInstant,
): ProposedOutcome {
    fun refuse(reason: LocalOperationalAlertRefusalV1): ProposedOutcome.Reject =
        ProposedOutcome.Reject("sales.operational-alert.refused",
            LocalOperationalAlertCodec.result(LocalOperationalAlertResultV1.Refused(reason)))
    fun write(next: LocalOperationalAlertViewV1, before: StoredAggregate?): AggregateChange =
        AggregateChange(
            LocalOperationalAlertCodec.key(next.alertId),
            before?.revision,
            LocalOperationalAlertCodec.SCHEMA,
            localSalesEncode(OperationalAlertRecordV1(LocalSalesScope.from(scope), next), OperationalAlertRecordV1.serializer(), 16_384),
        )
    return when (request) {
        is LocalOperationalAlertRequestV1.Raise -> when {
            current != null -> refuse(LocalOperationalAlertRefusalV1.ALERT_ID_EXISTS)
            existingDedupOwner != null -> refuse(LocalOperationalAlertRefusalV1.DUPLICATE_ACTIVE_ALERT)
            else -> {
                val created = LocalOperationalAlertViewV1(
                    alertId = request.alertId,
                    revision = Revision(0),
                    category = request.category,
                    severity = request.severity,
                    status = LocalOperationalAlertStatusV1.OPEN,
                    dedupKey = request.dedupKey,
                    summaryCode = request.summaryCode,
                    relatedDocumentId = request.relatedDocumentId,
                    recipientActorId = request.recipientActorId,
                    thresholdValue = request.thresholdValue,
                    observedValue = request.observedValue,
                    quietHours = request.quietHours,
                    sensitivePreviewEnabled = request.sensitivePreviewEnabled,
                    raisedByActorId = actorId,
                    raisedOperationId = operationId,
                    raisedAt = recordedAt,
                )
                ProposedOutcome.Apply(
                    LocalOperationalAlertCodec.result(LocalOperationalAlertResultV1.Recorded(created)),
                    listOf(write(created, null)),
                    listOf(
                        ClaimChange.Acquire(LocalOperationalAlertCodec.idClaim(created.alertId), created.alertId),
                        ClaimChange.Acquire(LocalOperationalAlertCodec.dedupClaim(created.dedupKey), created.alertId),
                    ),
                )
            }
        }
        is LocalOperationalAlertRequestV1.Acknowledge -> when {
            current == null -> refuse(LocalOperationalAlertRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalOperationalAlertRefusalV1.STALE_REVISION)
            current.value.status == LocalOperationalAlertStatusV1.RESOLVED -> refuse(LocalOperationalAlertRefusalV1.ALREADY_RESOLVED)
            current.value.status == LocalOperationalAlertStatusV1.ACKNOWLEDGED -> refuse(LocalOperationalAlertRefusalV1.ALREADY_ACKNOWLEDGED)
            else -> {
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    status = LocalOperationalAlertStatusV1.ACKNOWLEDGED,
                    acknowledgedByActorId = actorId,
                    acknowledgedOperationId = operationId,
                    acknowledgedAt = recordedAt,
                    acknowledgementReason = request.reason,
                )
                ProposedOutcome.Apply(
                    LocalOperationalAlertCodec.result(LocalOperationalAlertResultV1.Recorded(updated)),
                    listOf(write(updated, current.stored)),
                    emptyList(),
                )
            }
        }
        is LocalOperationalAlertRequestV1.Resolve -> when {
            current == null -> refuse(LocalOperationalAlertRefusalV1.NOT_FOUND)
            current.value.revision != request.expectedRevision -> refuse(LocalOperationalAlertRefusalV1.STALE_REVISION)
            current.value.status == LocalOperationalAlertStatusV1.RESOLVED -> refuse(LocalOperationalAlertRefusalV1.ALREADY_RESOLVED)
            else -> {
                val updated = current.value.copy(
                    revision = current.value.revision.next(),
                    status = LocalOperationalAlertStatusV1.RESOLVED,
                    resolvedByActorId = actorId,
                    resolvedOperationId = operationId,
                    resolvedAt = recordedAt,
                    resolutionReason = request.reason,
                )
                ProposedOutcome.Apply(
                    LocalOperationalAlertCodec.result(LocalOperationalAlertResultV1.Recorded(updated)),
                    listOf(write(updated, current.stored)),
                    listOf(ClaimChange.Release(LocalOperationalAlertCodec.dedupClaim(updated.dedupKey), updated.alertId)),
                )
            }
        }
    }
}

/** Master-enforced operational alert handler; writes ONLY alert records, never money or stock. */
public class LocalOperationalAlertHandler : MasterCommandHandler {
    override public val key: CommandKey = LocalOperationalAlertCodec.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalOperationalAlertCodec.KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalSalesStoreProfile.UNIQUE_NAMESPACE, LocalOperationalAlertCodec.DEDUP_NAMESPACE)
    override public fun normalize(input: StoredBytes): StoredBytes = LocalOperationalAlertCodec.normalize(input)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(view.scope == context.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalOperationalAlertCodec.decode(normalized)
        val req = alertAuthorizationRequirement(context.scope, request, context.operationId, context.semanticDigest)
        val res = alertResources(request.alertId, context.originalActorId)
        fun refuseOutcome(reason: LocalOperationalAlertRefusalV1): ProposedOutcome.Reject =
            ProposedOutcome.Reject("sales.operational-alert.refused",
                LocalOperationalAlertCodec.result(LocalOperationalAlertResultV1.Refused(reason)))
        val current = try { readStoredAlert(view, request.alertId) }
            catch (_: LocalSalesSourceUnavailable) {
                return object : PreparedMutation() {
                    override val requirement: AuthorizationRequirement = req
                    override val affectedResources: Set<RecoveryResourceKey> = res
                    override val allowsActionApproval: Boolean = false
                    override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                        refuseOutcome(LocalOperationalAlertRefusalV1.NOT_FOUND)
                }
            }
        val dedupOwner = if (request is LocalOperationalAlertRequestV1.Raise) view.claim(LocalOperationalAlertCodec.dedupClaim(request.dedupKey)) else null
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = req
            override val affectedResources: Set<RecoveryResourceKey> = res
            override val allowsActionApproval: Boolean = false
            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
                    authorization.isBoundTo(req, context.originalActorId))
                return try {
                    proposeOperationalAlert(context.scope, context.originalActorId, context.operationId, request, current, dedupOwner, recordedAt)
                } catch (_: LocalSalesWireCapacityExceeded) {
                    refuseOutcome(LocalOperationalAlertRefusalV1.ALREADY_RESOLVED)
                } catch (_: LocalSalesCapacityExceeded) {
                    refuseOutcome(LocalOperationalAlertRefusalV1.ALREADY_RESOLVED)
                }
            }
        }
    }
}

/** Master-enforced read handler for local operational alerts; rechecks BRANCH_REPORT on every call. */
public class LocalOperationalAlertReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalOperationalAlertCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalOperationalAlertQueryV1.serializer(), 1_024),
            LocalOperationalAlertQueryV1.serializer(), 1_024)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalOperationalAlertQueryV1.serializer(), 1_024)
        val rows = mutableListOf<LocalOperationalAlertViewV1>()
        var openCount = 0
        var unacknowledgedCount = 0
        var cursor = query.after
        var nextAfter: DomainId? = null
        // Scan bounded pages to compute exact open/unack counts alongside requested page.
        var scanAfter: DomainId? = null
        var scannedPages = 0
        while (scannedPages < 20) {
            val page = view.aggregateKeys(LocalOperationalAlertCodec.KIND, scanAfter, 50)
            for (k in page.keys) {
                val alert = readStoredAlert(view, k.id)?.value ?: continue
                if (alert.status != LocalOperationalAlertStatusV1.RESOLVED) {
                    openCount++
                    if (alert.status == LocalOperationalAlertStatusV1.OPEN) unacknowledgedCount++
                }
                if (cursor == null || k.id.value > cursor.value) {
                    val include = !query.openOnly || alert.status != LocalOperationalAlertStatusV1.RESOLVED
                    if (include) {
                        if (rows.size < query.limit) {
                            rows += alert
                        } else if (nextAfter == null) {
                            nextAfter = rows.last().alertId
                        }
                    }
                }
            }
            scanAfter = page.nextAfter ?: break
            scannedPages++
        }
        val binding = ActionBinding(view.scope.branchId, Revision(0), context.semanticDigest, null, "alert.read")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM), context.scope, binding))
        val pageResult = LocalOperationalAlertPageV1(rows, nextAfter, openCount, unacknowledgedCount)
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                return localSalesEncode(pageResult, LocalOperationalAlertPageV1.serializer(), 65_536)
            }
        }
    }
}
