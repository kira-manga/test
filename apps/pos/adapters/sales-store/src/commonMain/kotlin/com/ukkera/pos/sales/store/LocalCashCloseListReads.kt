package com.ukkera.pos.sales.store

import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.MasterReadHandler
import com.ukkera.pos.database.PreparedRead
import com.ukkera.pos.database.ReadContext
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/**
 * Additive manager pending shift review list query.
 * Guarded by `Permission(SecurityAction.CASH_REVIEW, PermissionVerb.PERFORM)` with
 * `OwnerConstraint.Unrestricted`; strictly excludes `OPEN`, `CLOSING`, and the caller's own shifts.
 */
@Serializable
public data class LocalCashCloseListQueryV1(
    public val after: DomainId? = null,
    public val limit: Int = 25,
    public val includeReviewed: Boolean = true,
) {
    init {
        require(limit in 1..25) { "sales.page.invalid" }
    }
}

@Serializable
public data class LocalCashClosedShiftSummaryV1(
    public val sessionId: DomainId,
    public val revision: Revision,
    public val drawerId: DomainId,
    public val drawerLabel: String,
    public val custodianId: DomainId,
    public val businessDate: BusinessDate,
    public val status: String,
    public val closingExpected: Money,
    public val counted: Money,
    public val variance: Money,
    public val retainedFloat: Money,
    public val actualSafeDelivery: Money,
    public val varianceReason: String?,
    public val reviewed: Boolean,
    public val reviewerId: DomainId?,
)

@Serializable
public data class LocalCashCloseListReadResultV1(
    public val items: List<LocalCashClosedShiftSummaryV1>,
    public val nextAfter: DomainId?,
)

public object LocalCashCloseListReadCodec {
    public val QUERY: ReadKey = ReadKey("sales.cash.close.list.read", 1)
    public fun request(query: LocalCashCloseListQueryV1 = LocalCashCloseListQueryV1()): ReadRequest =
        ReadRequest(QUERY, encode(query))
    public fun encode(query: LocalCashCloseListQueryV1): StoredBytes {
        require(query.limit in 1..25) { "sales.page.invalid" }
        return localSalesEncode(query, LocalCashCloseListQueryV1.serializer(), 2_048)
    }
    public fun decode(body: StoredBytes): LocalCashCloseListReadResultV1 =
        localSalesDecode(body, LocalCashCloseListReadResultV1.serializer())
}

/**
 * Enumerates submitted closed and reviewed shifts from other cashiers for manager review.
 * Never discloses active (`OPEN` / `CLOSING`) shifts or the caller's own shift.
 */
public class LocalCashCloseListReadHandler : MasterReadHandler {
    override public val key: ReadKey get() = LocalCashCloseListReadCodec.QUERY

    override public fun normalize(input: StoredBytes): StoredBytes =
        LocalCashCloseListReadCodec.encode(localSalesDecode(input, LocalCashCloseListQueryV1.serializer(), 2_048))

    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS && normalize(normalized) == normalized

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        check(view.scope == context.scope && context.key == key) { "sales.context.invalid" }
        val query = localSalesDecode(normalized, LocalCashCloseListQueryV1.serializer(), 2_048)
        val collected = ArrayList<LocalCashClosedShiftSummaryV1>()
        val drawerLabels = HashMap<DomainId, String>()
        var scanAfter: DomainId? = null
        var scanned = 0
        while (scanned < MAX_SESSIONS_SCANNED) {
            val batchLimit = minOf(SCAN_PAGE_SIZE, MAX_SESSIONS_SCANNED - scanned)
            val page = view.aggregateKeys(CashNonSaleStoreProfile.SESSION_KIND, scanAfter, batchLimit)
            if (page.keys.isEmpty()) break
            for (aggKey in page.keys) {
                scanned++
                val session = LocalSalesStorage.session(view, aggKey.id).value
                // Strictly exclude OPEN / CLOSING shifts and enforce non-self-review rule.
                if (session.status !in setOf(CashSessionStatus.SUBMITTED_CLOSED, CashSessionStatus.REVIEWED)) continue
                if (!query.includeReviewed && session.status == CashSessionStatus.REVIEWED) continue
                if (session.custodianId == context.actorId) continue
                val report = checkNotNull(session.closeReport) { "sales.close.invalid" }
                check(
                    report.sessionId == session.id &&
                        report.cut == session.closingCut &&
                        report.submittedBy == session.custodianId &&
                        report.count.evidence.actorId == session.custodianId &&
                        report.variance == report.count.amount - report.cut.expected &&
                        report.count.amount == report.retainedFloat + report.actualSafeDelivery,
                ) { "sales.close.invalid" }
                session.review?.let { review ->
                    check(
                        review.originalReport == report &&
                            review.reviewerId != session.custodianId &&
                            review.evidence.actorId == review.reviewerId,
                    ) { "sales.close.invalid" }
                }
                val drawerLabel = drawerLabels.getOrPut(session.drawerId) {
                    LocalSalesStorage.drawer(view, session.drawerId).value.label
                }
                collected += LocalCashClosedShiftSummaryV1(
                    sessionId = session.id,
                    revision = session.revision,
                    drawerId = session.drawerId,
                    drawerLabel = drawerLabel,
                    custodianId = session.custodianId,
                    businessDate = BusinessDate(session.businessDate),
                    status = session.status.name,
                    closingExpected = report.cut.expected,
                    counted = report.count.amount,
                    variance = report.variance,
                    retainedFloat = report.retainedFloat,
                    actualSafeDelivery = report.actualSafeDelivery,
                    varianceReason = report.varianceReason,
                    reviewed = session.status == CashSessionStatus.REVIEWED,
                    reviewerId = session.review?.reviewerId,
                )
            }
            val next = page.nextAfter ?: break
            scanAfter = next
        }
        // Sort unreviewed (SUBMITTED_CLOSED) first, then REVIEWED; newest business date first.
        collected.sortWith(
            compareBy<LocalCashClosedShiftSummaryV1> { it.reviewed }
                .thenByDescending { it.businessDate.canonicalString() }
                .thenBy { it.sessionId.value },
        )
        val startIdx = if (query.after == null) {
            0
        } else {
            val foundIdx = collected.indexOfFirst { it.sessionId == query.after }
            if (foundIdx >= 0) foundIdx + 1 else collected.size
        }
        val items = collected.drop(startIdx).take(query.limit)
        val nextAfter = if (startIdx + items.size < collected.size) items.lastOrNull()?.sessionId else null
        return localSalesRead(
            context = context,
            action = SecurityAction.CASH_REVIEW,
            targetId = context.actorId,
            revision = Revision(0),
            ownerId = context.actorId,
            reason = "cash.close.list.read",
            value = LocalCashCloseListReadResultV1(items, nextAfter),
            serializer = LocalCashCloseListReadResultV1.serializer(),
        )
    }

    private companion object {
        const val SCAN_PAGE_SIZE = 100
        const val MAX_SESSIONS_SCANNED = 50_000
    }
}
