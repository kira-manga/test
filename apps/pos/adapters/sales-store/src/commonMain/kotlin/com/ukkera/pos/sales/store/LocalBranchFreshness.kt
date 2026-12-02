package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.sales.AttemptStatus
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.Serializable

/**
 * Truthful local, standby replication, central storage, and report freshness cursors (LF-REPORT-05, #180).
 * Every layer is reported separately — never collapsed into a misleading green cloud icon.
 */
@Serializable
public enum class LocalStandbyFreshnessStateV1 {
    NOT_CONFIGURED,
    CONFIGURED_NOT_VERIFIED,
    LAG_UNKNOWN,
    REPLICATED_UP_TO_CURSOR,
}

@Serializable
public enum class LocalCentralFreshnessStateV1 {
    /** Central implementation and verification remain explicitly held until owner authorization. */
    HELD_UNTIL_OWNER_APPROVAL,
    OFFLINE_LOCAL_ONLY,
}

@Serializable
public data class LocalBranchFreshnessQueryV1(
    public val includeActiveCounts: Boolean = true,
)

@Serializable
public data class LocalBranchFreshnessV1(
    public val branchId: DomainId,
    public val observedAt: UtcInstant,
    /** Distinct durable local committed count cursor across scanned branch sections. */
    public val localCommittedDocumentCount: Int,
    /** Standby replication status; honestly NOT_CONFIGURED when no standby copy is proven. */
    public val standbyCopyState: LocalStandbyFreshnessStateV1,
    public val standbyCopiedRevision: Revision? = null,
    /** Central storage status; honestly HELD_UNTIL_OWNER_APPROVAL, never a fake green cloud. */
    public val centralStorageState: LocalCentralFreshnessStateV1,
    /** Report projection reads directly from immutable local records on this exact cut. */
    public val reportProjectionUsesImmutableLocalSources: Boolean = true,
    /** Distinct live operational counts derived from durable Room aggregates in this transaction. */
    public val openCashSessionCount: Int,
    public val closingCashSessionCount: Int,
    public val unresolvedPaymentAttemptCount: Int,
    public val unresolvedRefundAttemptCount: Int,
    public val unknownPhysicalOperationCount: Int,
    public val pendingSafeTransferCount: Int,
    public val openAlertCount: Int,
    public val unacknowledgedAlertCount: Int,
    public val criticalAlertCount: Int,
    /** True when any bounded scan hit its per-section safety cap. */
    public val scanTruncated: Boolean = false,
)

public object LocalBranchFreshnessCodec {
    public val QUERY: ReadKey = ReadKey("sales.branch-freshness.read", 1)
    public fun read(query: LocalBranchFreshnessQueryV1 = LocalBranchFreshnessQueryV1()): ReadRequest =
        ReadRequest(QUERY, localSalesEncode(query, LocalBranchFreshnessQueryV1.serializer(), 512))
    public fun decode(body: StoredBytes): LocalBranchFreshnessV1 =
        localSalesDecode(body, LocalBranchFreshnessV1.serializer(), 16_384)
}

/** Master-enforced truthful freshness reader; checks current BRANCH_REPORT authority every call. */
public class LocalBranchFreshnessReadHandler : MasterReadHandler {
    override public val key: ReadKey = LocalBranchFreshnessCodec.QUERY
    override public fun normalize(input: StoredBytes): StoredBytes =
        localSalesEncode(localSalesDecode(input, LocalBranchFreshnessQueryV1.serializer(), 512),
            LocalBranchFreshnessQueryV1.serializer(), 512)

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key)
        val query = localSalesDecode(normalized, LocalBranchFreshnessQueryV1.serializer(), 512)
        var committedDocs = 0
        var openSessions = 0
        var closingSessions = 0
        var unresolvedPayments = 0
        var unresolvedRefunds = 0
        var pendingTransfers = 0
        var openAlerts = 0
        var unackAlerts = 0
        var criticalAlerts = 0
        var truncated = false

        suspend fun scanKeys(kind: String, visit: suspend (DomainId) -> Unit) {
            var after: DomainId? = null
            var pages = 0
            while (pages < 10) {
                val page = view.aggregateKeys(kind, after, 50)
                for (k in page.keys) {
                    committedDocs++
                    visit(k.id)
                }
                after = page.nextAfter ?: return
                pages++
            }
            truncated = true
        }

        if (query.includeActiveCounts) {
            scanKeys(CashNonSaleStoreProfile.SESSION_KIND) { id ->
                val status = LocalSalesStorage.cash(view, id).session.value.status
                if (status == CashSessionStatus.OPEN) openSessions++
                else if (status == CashSessionStatus.CLOSING) closingSessions++
            }
            scanKeys(LocalSalesStoreProfile.COLLECTION_KIND) { id ->
                val col = readCollection(view, id).collection.value
                unresolvedPayments += col.attempts.count { it.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN) }
            }
            scanKeys(LocalSalesStoreProfile.RETURN_KIND) { id ->
                val saleId = view.claim(LocalSalesStoreProfile.unique("accepted_return", id)) ?: return@scanKeys
                val claimId = view.claim(LocalSalesStoreProfile.unique("return_claim_source", id)) ?: return@scanKeys
                val ret = readAcceptedReturn(view, saleId, claimId, id).accepted.value
                unresolvedRefunds += ret.attempts.count { it.status in setOf(AttemptStatus.AWAITING_ATTESTATION, AttemptStatus.OUTCOME_UNKNOWN) }
            }
            scanKeys(LocalSalesStoreProfile.TRANSFER_KIND) { id ->
                val tr = LocalSalesStorage.transfer(view, id).value
                if (tr.receipt == null) pendingTransfers++
            }
            scanKeys(LocalOperationalAlertCodec.KIND) { id ->
                val alert = readStoredAlert(view, id)?.value ?: return@scanKeys
                if (alert.status != LocalOperationalAlertStatusV1.RESOLVED) {
                    openAlerts++
                    if (alert.status == LocalOperationalAlertStatusV1.OPEN) unackAlerts++
                    if (alert.severity == LocalOperationalAlertSeverityV1.CRITICAL) criticalAlerts++
                }
            }
        }

        val binding = ActionBinding(view.scope.branchId, Revision(0), context.semanticDigest, null, "report.freshness")
        val required = listOf(AuthorizationRequirement(Permission(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM), context.scope, binding))
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = required
            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorizations.single().isBoundTo(required.single(), context.actorId))
                val result = LocalBranchFreshnessV1(
                    branchId = view.scope.branchId,
                    observedAt = observedAt,
                    localCommittedDocumentCount = committedDocs,
                    standbyCopyState = LocalStandbyFreshnessStateV1.NOT_CONFIGURED,
                    standbyCopiedRevision = null,
                    centralStorageState = LocalCentralFreshnessStateV1.HELD_UNTIL_OWNER_APPROVAL,
                    reportProjectionUsesImmutableLocalSources = true,
                    openCashSessionCount = openSessions,
                    closingCashSessionCount = closingSessions,
                    unresolvedPaymentAttemptCount = unresolvedPayments,
                    unresolvedRefundAttemptCount = unresolvedRefunds,
                    unknownPhysicalOperationCount = unresolvedPayments + unresolvedRefunds,
                    pendingSafeTransferCount = pendingTransfers,
                    openAlertCount = openAlerts,
                    unacknowledgedAlertCount = unackAlerts,
                    criticalAlertCount = criticalAlerts,
                    scanTruncated = truncated,
                )
                return localSalesEncode(result, LocalBranchFreshnessV1.serializer(), 16_384)
            }
        }
    }
}
