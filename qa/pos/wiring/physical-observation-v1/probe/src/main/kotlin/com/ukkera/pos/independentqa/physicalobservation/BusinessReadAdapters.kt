package com.ukkera.pos.independentqa.physicalobservation

import com.ukkera.pos.inventory.store.LocalStockCommands
import com.ukkera.pos.inventory.store.LocalStockCostPage
import com.ukkera.pos.inventory.store.LocalStockQuantityPage
import com.ukkera.pos.inventory.store.LocalStockQueries
import com.ukkera.pos.sales.store.LocalBranchReportDeliveryV1
import com.ukkera.pos.sales.store.LocalBranchReportQueryV1
import com.ukkera.pos.sales.store.LocalBranchReportReadCodec
import com.ukkera.pos.sales.store.LocalBranchReportResultV1
import com.ukkera.pos.sales.store.LocalBranchReportSectionV1
import com.ukkera.pos.sales.store.LocalCashQueryV1
import com.ukkera.pos.sales.store.LocalCashReadCodec
import com.ukkera.pos.sales.store.LocalCashReadResultV1
import com.ukkera.pos.sales.store.LocalCollectionQueryV1
import com.ukkera.pos.sales.store.LocalCollectionReadCodec
import com.ukkera.pos.sales.store.LocalCollectionReadResultV1
import com.ukkera.pos.sales.store.LocalFinancialQueryV3
import com.ukkera.pos.sales.store.LocalFinancialReadCodecV3
import com.ukkera.pos.sales.store.LocalFinancialReadResultV3
import com.ukkera.pos.sales.store.LocalReturnQueryV1
import com.ukkera.pos.sales.store.LocalReturnReadCodec
import com.ukkera.pos.sales.store.LocalReturnReadResultV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Harness safety bounds, NOT accepted product/body/depth/capacity limits or workload reductions. */
public data class ReadPageBudget(public val pageSize: Int, public val maximumPages: Int) {
    init { require(pageSize > 0 && maximumPages > 0) }
}

public enum class PaginationStop {
    CURSOR_EXHAUSTED,
    READ_UNAVAILABLE,
    READ_UNDECODABLE,
    READ_UNPROJECTABLE,
    REQUIRED_PAGE_SHAPE_NOT_AVAILABLE,
    BRANCH_REVISION_CHANGED,
    DUPLICATE_ROW_ID,
    CURSOR_REPEATED,
    EXECUTOR_PAGE_BOUND_REACHED,
}

/** Even cursor exhaustion proves neither the whole frozen no-side-effect bundle nor case success. */
public data class PagedReadCapture<T>(
    public val pages: List<IndependentReadCapture.Decoded<T>>,
    public val stop: PaginationStop,
    public val event: CapturedEvent,
) {
    public val completeSingleRevisionTraversal: Boolean get() = stop == PaginationStop.CURSOR_EXHAUSTED
}

private data class PageShape(val rowIds: List<String>, val nextAfter: DomainId?)

/**
 * Production codecs only; no copied monetary/stock algorithms or query-to-zero fallbacks.
 * Reads are separate endpoint calls, not data extracted from the mutation result. For reopening
 * evidence, construct a new probe from the actual freshly owned reopened endpoint/credentials.
 */
public class BusinessReadAdapters(private val probe: ProductionEndpointProbe) {
    public suspend fun cash(selection: FrozenObservationSelection, query: LocalCashQueryV1): IndependentReadCapture<LocalCashReadResultV1> =
        probe.read(selection, "R-CASH-R", LocalCashReadCodec.request(query), LocalCashReadCodec::decode) {
            evidenceJson.encodeToJsonElement(LocalCashReadResultV1.serializer(), it)
        }

    public suspend fun collection(selection: FrozenObservationSelection,
        query: LocalCollectionQueryV1): IndependentReadCapture<LocalCollectionReadResultV1> =
        probe.read(selection, "R-COLLECTION-R", LocalCollectionReadCodec.request(query), LocalCollectionReadCodec::decode) {
            evidenceJson.encodeToJsonElement(LocalCollectionReadResultV1.serializer(), it)
        }

    public suspend fun returns(selection: FrozenObservationSelection,
        query: LocalReturnQueryV1): IndependentReadCapture<LocalReturnReadResultV1> =
        probe.read(selection, "R-RETURN-R", LocalReturnReadCodec.request(query), LocalReturnReadCodec::decode) {
            evidenceJson.encodeToJsonElement(LocalReturnReadResultV1.serializer(), it)
        }

    /** UNKNOWN_QUERY/unavailability is preserved while V3 is not installed; it is not a passing negative. */
    public suspend fun financial(selection: FrozenObservationSelection,
        query: LocalFinancialQueryV3): IndependentReadCapture<LocalFinancialReadResultV3> =
        probe.read(selection, "R-FIN-R", LocalFinancialReadCodecV3.request(query), LocalFinancialReadCodecV3::decode) {
            evidenceJson.encodeToJsonElement(LocalFinancialReadResultV3.serializer(), it)
        }

    public suspend fun drawers(selection: FrozenObservationSelection,
        budget: ReadPageBudget): PagedReadCapture<LocalCashReadResultV1> = pages(selection, "R-CASH-R", budget,
        read = { after -> cash(selection, LocalCashQueryV1.Drawers(after, budget.pageSize)) },
        shape = { value, _ -> (value as? LocalCashReadResultV1.Drawers)?.let {
            PageShape(it.drawers.map { row -> row.id.value }, it.nextAfter)
        } })

    public suspend fun branchReport(selection: FrozenObservationSelection, section: LocalBranchReportSectionV1,
        budget: ReadPageBudget): PagedReadCapture<LocalBranchReportResultV1> = pages(selection, "R-REPORT", budget,
        read = { after -> probe.read(selection, "R-REPORT", LocalBranchReportReadCodec.request(
            LocalBranchReportQueryV1(section, after, budget.pageSize, LocalBranchReportDeliveryV1.VIEW)),
            LocalBranchReportReadCodec::decode) {
                evidenceJson.encodeToJsonElement(LocalBranchReportResultV1.serializer(), it)
            } },
        shape = { value, after -> (value as? LocalBranchReportResultV1.Page)?.takeIf {
            it.section == section && it.delivery == LocalBranchReportDeliveryV1.VIEW && it.after == after
        }?.let { PageShape(it.rows.map { row -> row.id.value }, it.nextAfter) } })

    public suspend fun stockQuantities(selection: FrozenObservationSelection, skuId: DomainId,
        budget: ReadPageBudget): PagedReadCapture<LocalStockQuantityPage> = pages(selection, "R-STOCK-R", budget,
        read = { after -> probe.read(selection, "R-STOCK-R",
            LocalStockCommands.quantities(skuId, after, budget.pageSize), LocalStockQueries::decodeQuantities,
            ::stockQuantityProjection) },
        shape = { value, _ -> value.takeIf { it.skuId == skuId && it.itemStorageRevision != null && it.unitId != null }?.let {
            PageShape(it.rows.map { row -> row.positionId.value }, it.nextAfter)
        } })

    public suspend fun stockCosts(selection: FrozenObservationSelection, skuId: DomainId,
        budget: ReadPageBudget): PagedReadCapture<LocalStockCostPage> = pages(selection, "R-STOCK-R", budget,
        read = { after -> probe.read(selection, "R-STOCK-R",
            LocalStockCommands.costs(skuId, after, budget.pageSize), LocalStockQueries::decodeCosts,
            ::stockCostProjection) },
        shape = { value, _ -> value.takeIf { it.skuId == skuId && it.itemStorageRevision != null }?.let {
            PageShape(it.rows.map { row -> row.poolId.value }, it.nextAfter)
        } })

    public suspend fun pendingReturns(selection: FrozenObservationSelection,
        budget: ReadPageBudget): PagedReadCapture<LocalReturnReadResultV1> = pages(selection, "R-RETURN-R", budget,
        read = { after -> returns(selection, LocalReturnQueryV1.OwnUnsettled(after, budget.pageSize)) },
        shape = { value, _ -> (value as? LocalReturnReadResultV1.AcceptedReturns)?.let {
            PageShape(it.returns.map { row -> row.returnId.value }, it.nextAfter)
        } })

    public suspend fun pendingFinancial(selection: FrozenObservationSelection,
        budget: ReadPageBudget): PagedReadCapture<LocalFinancialReadResultV3> = pages(selection, "R-FIN-R", budget,
        read = { after -> financial(selection, LocalFinancialQueryV3.OwnPending(after, budget.pageSize)) },
        shape = { value, _ -> (value as? LocalFinancialReadResultV3.OwnPending)?.let {
            PageShape(it.facts.map { row -> row.recordingOperationId.value + "/" + row.phase.name }, it.nextAfter)
        } })

    private suspend fun <T> pages(selection: FrozenObservationSelection, route: String, budget: ReadPageBudget,
        read: suspend (DomainId?) -> IndependentReadCapture<T>,
        shape: (T, DomainId?) -> PageShape?): PagedReadCapture<T> {
        val captured = mutableListOf<IndependentReadCapture.Decoded<T>>()
        val seenRows = mutableSetOf<String>()
        val seenCursors = mutableSetOf<DomainId>()
        var after: DomainId? = null
        var lastRequestedAfter: DomainId? = null
        var lastValidatedNextAfter: DomainId? = null
        var firstRevision: Revision? = null
        var stop = PaginationStop.EXECUTOR_PAGE_BOUND_REACHED
        var terminalRead: CapturedEvent? = null
        for (pageNumber in 0 until budget.maximumPages) {
            lastRequestedAfter = after
            val page = when (val result = read(after)) {
                is IndependentReadCapture.Unavailable -> {
                    terminalRead = result.event; stop = PaginationStop.READ_UNAVAILABLE; break
                }
                is IndependentReadCapture.Undecodable -> {
                    terminalRead = result.event; stop = PaginationStop.READ_UNDECODABLE; break
                }
                is IndependentReadCapture.Unprojectable -> {
                    terminalRead = result.event; stop = PaginationStop.READ_UNPROJECTABLE; break
                }
                is IndependentReadCapture.Decoded -> result
            }
            captured.add(page)
            if (firstRevision == null) firstRevision = page.branchRevision
            if (page.branchRevision != firstRevision) {
                stop = PaginationStop.BRANCH_REVISION_CHANGED; break
            }
            val inspected = shape(page.value, after)
            if (inspected == null) { stop = PaginationStop.REQUIRED_PAGE_SHAPE_NOT_AVAILABLE; break }
            if (inspected.rowIds.any { !seenRows.add(it) }) { stop = PaginationStop.DUPLICATE_ROW_ID; break }
            val next = inspected.nextAfter
            lastValidatedNextAfter = next
            if (next == null) { after = null; stop = PaginationStop.CURSOR_EXHAUSTED; break }
            if (!seenCursors.add(next)) { stop = PaginationStop.CURSOR_REPEATED; break }
            after = next
            // An empty own page with nextAfter != null is deliberately NOT the end of a scan.
        }
        val event = probe.paginationEvent(selection, route, buildJsonObject {
            put("stop", stop.name); put("page_count", captured.size)
            put("page_size_requested", budget.pageSize); put("executor_maximum_pages", budget.maximumPages)
            put("last_request_after", lastRequestedAfter?.let { JsonPrimitive(it.value) } ?: JsonNull)
            put("last_validated_next_after", lastValidatedNextAfter?.let { JsonPrimitive(it.value) } ?: JsonNull)
            put("page_events", JsonArray(captured.map { it.event.json() }))
            put("terminal_unavailable_event", terminalRead?.json() ?: JsonNull)
            put("traversal_complete_single_revision", stop == PaginationStop.CURSOR_EXHAUSTED)
            put("app_capacity_or_case_verdict", JsonNull)
        })
        return PagedReadCapture(captured.toList(), stop, event)
    }
}
