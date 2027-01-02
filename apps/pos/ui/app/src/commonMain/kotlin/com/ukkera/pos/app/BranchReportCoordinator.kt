package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Cohesive internal delegate owned by [LocalWorkflowController] for branch report browsing,
 * pagination, period selection, file-bound CSV export/history/recovery, and session-lifecycle fencing.
 */
internal class BranchReportCoordinator(
    private val runtime: UkkeraRuntime,
    private val session: BranchUiSession,
    private val gateway: LocalWorkflowGateway,
    private val scope: CoroutineScope,
    private val mutableState: MutableStateFlow<LocalWorkspaceState>,
    private val accepts: (NavigationToken) -> Boolean,
    private val isTicketCurrent: (WorkflowRequestTicket) -> Boolean,
    private val isActiveAndOpen: (Long) -> Boolean,
    private val load: () -> Unit,
    private val runWork: (LocalWorkBusy, suspend (WorkflowRequestTicket) -> Unit) -> Unit,
    private val cancelActiveWork: () -> Unit,
) {
    private var reportLifecycle: Job? = null
    private var reportFileLifetime: LocalBranchReportExportLifetime? = null
    private var savedPaidSalesQuery: LocalBranchReportQuery? = null

    /** Synchronous clearance gate in addition to root monitoring and every gateway request. */
    fun displayCurrent(token: NavigationToken): Boolean =
        mutableState.value.workflow == LocalWorkflow.REPORTS &&
            accepts(token) &&
            session.lifecycle?.value == LocalSessionLifecycle.ACTIVE

    fun selectSection(section: LocalBranchReportSection, token: NavigationToken) {
        if (!displayCurrent(token) || section == mutableState.value.branchReportQuery.section) return
        if (mutableState.value.busy in setOf(LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP)) return
        if (mutableState.value.working) {
            cancelActiveWork()
        }
        val returningToPaidSales =
            mutableState.value.branchReportQuery.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS &&
                section == LocalBranchReportSection.PAID_SALES
        val restoredQuery = if (returningToPaidSales) savedPaidSalesQuery else null
        savedPaidSalesQuery = null
        mutableState.update { it.copy(branchReportQuery = restoredQuery ?: LocalBranchReportQuery(section)) }
        load()
    }

    /**
     * Atomically switches to [LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS], selects [saleId],
     * and loads in one step without being dropped by an in-flight read.
     */
    fun inspectSaleTenderBreakdown(saleId: DomainId, token: NavigationToken) {
        if (!displayCurrent(token)) return
        if (mutableState.value.busy in setOf(LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP)) return
        val currentQuery = mutableState.value.branchReportQuery
        if (currentQuery.section == LocalBranchReportSection.PAID_SALES) {
            savedPaidSalesQuery = currentQuery
        }
        if (mutableState.value.working) {
            cancelActiveWork()
        }
        mutableState.update {
            it.copy(
                branchReportQuery = LocalBranchReportQuery(
                    section = LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS,
                    selectedSaleId = saleId,
                ),
            )
        }
        load()
    }

    /** Explicit source selection, not a document cursor, discovery grant or inferred census. */
    fun selectSale(saleId: DomainId, token: NavigationToken) = inspectSaleTenderBreakdown(saleId, token)

    /** Selects explicit half-open UTC period bounds `[periodFromInclusive, periodThroughExclusive)` for whole-period summary. */
    fun selectPeriod(periodFromInclusive: UtcInstant?, periodThroughExclusive: UtcInstant?, token: NavigationToken) {
        if (!displayCurrent(token) || mutableState.value.working ||
            mutableState.value.branchReportQuery.section != LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
        ) return
        if (periodFromInclusive != null && periodThroughExclusive != null && periodFromInclusive >= periodThroughExclusive) return
        mutableState.update {
            it.copy(
                branchReportQuery = LocalBranchReportQuery(
                    section = LocalBranchReportSection.WHOLE_PERIOD_SUMMARY,
                    periodFromInclusive = periodFromInclusive,
                    periodThroughExclusive = periodThroughExclusive,
                ),
            )
        }
        load()
    }

    fun restart(token: NavigationToken) {
        if (!displayCurrent(token) || mutableState.value.working) return
        savedPaidSalesQuery = null
        mutableState.update { it.copy(branchReportQuery = it.branchReportQuery.copy(after = null, expectedBranchRevision = null)) }
        load()
    }

    fun nextPage(token: NavigationToken) {
        if (!displayCurrent(token) || mutableState.value.working ||
            mutableState.value.branchReportQuery.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS ||
            mutableState.value.branchReportQuery.section == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
        ) return
        val page = mutableState.value.page?.branchReport ?: return
        val after = page.nextAfter ?: return
        savedPaidSalesQuery = null
        mutableState.update { it.copy(branchReportQuery = LocalBranchReportQuery(page.section, after, page.branchRevision)) }
        load()
    }

    fun retry(token: NavigationToken) {
        if (!displayCurrent(token) || mutableState.value.working || mutableState.value.readProblem == null ||
            mutableState.value.readProblem == LocalServiceProblem.REPORT_RESTART_REQUIRED
        ) return
        // Keep the same selected page/cut. Only Restart or selecting a new section drops it.
        load()
    }

    fun filesBound(): Boolean = runtime.dependencies.branchReportFiles.bound

    fun export(token: NavigationToken, coverage: LocalBranchReportExportCoverage? = null) {
        if (!displayCurrent(token) || mutableState.value.working || !filesBound() || mutableState.value.readProblem != null) return
        val page = mutableState.value.page?.branchReport ?: return
        val currentQuery = mutableState.value.branchReportQuery
        if (page.section == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY ||
            page.section != currentQuery.section || page.after != currentQuery.after ||
            page.selectedSaleId != currentQuery.selectedSaleId ||
            (page.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS && coverage != null) ||
            page.actorId != session.display.actorId || page.branchId != session.display.branchId
        ) return
        mutableState.update {
            it.copy(
                branchReportExport = it.branchReportExport.copy(
                    result = null,
                    progress = LocalBranchReportExportProgress.CHOOSING_DESTINATION,
                ),
            )
        }
        // Do not call load(): the original VIEW page and cursor/cut remain intact during export.
        runWork(LocalWorkBusy.REPORT_EXPORT) { ticket ->
            val lifetime = exportLifetime(ticket)
            try {
                val result = gateway.exportBranchReport(
                    LocalBranchReportExportSelection(
                        page.section,
                        if (coverage == null) page.after else null,
                        coverage,
                        selectedSaleId = page.selectedSaleId,
                    ),
                    runtime.dependencies.branchReportFiles,
                    lifetime,
                ) { progress ->
                    if (isTicketCurrent(ticket) && lifetime.isCurrent()) {
                        mutableState.update { it.copy(branchReportExport = it.branchReportExport.copy(progress = progress)) }
                    }
                }
                currentCoroutineContext().ensureActive()
                if (isTicketCurrent(ticket) && lifetime.isCurrent()) applyExportResult(result)
            } finally {
                endExportLifetime(lifetime)
            }
        }
    }

    fun exportHistory(token: NavigationToken, nextPage: Boolean = false) {
        if (!displayCurrent(token) || mutableState.value.working || !filesBound()) return
        val after = if (nextPage) {
            (mutableState.value.branchReportExport.history as? LocalBranchReportExportHistory.Available)?.nextAfter ?: return
        } else {
            null
        }
        mutableState.update {
            it.copy(
                branchReportExport = it.branchReportExport.copy(
                    progress = LocalBranchReportExportProgress.RECOVERING,
                    history = null,
                ),
            )
        }
        runWork(LocalWorkBusy.REPORT_EXPORT_LOOKUP) { ticket ->
            val lifetime = exportLifetime(ticket)
            try {
                val result = gateway.branchReportExports(runtime.dependencies.branchReportFiles, lifetime, after)
                currentCoroutineContext().ensureActive()
                if (isTicketCurrent(ticket) && lifetime.isCurrent()) {
                    mutableState.update { it.copy(branchReportExport = it.branchReportExport.copy(progress = null, history = result)) }
                    if ((result as? LocalBranchReportExportHistory.Unavailable)?.serviceProblem == LocalServiceProblem.SESSION_ENDED) {
                        runtime.localSessionEnded(session)
                    }
                }
            } finally {
                endExportLifetime(lifetime)
            }
        }
    }

    fun recoverExport(exportId: DomainId, token: NavigationToken) {
        if (!displayCurrent(token) || mutableState.value.working || !filesBound()) return
        val presentation = mutableState.value.branchReportExport
        val listed = (presentation.history as? LocalBranchReportExportHistory.Available)?.records.orEmpty()
            .any { it.receipt.exportId == exportId }
        val last = when (val result = presentation.result) {
            is LocalBranchReportExportResult.Outcome -> result.record.receipt.exportId
            is LocalBranchReportExportResult.AuditRecovered -> result.exportId
            is LocalBranchReportExportResult.Unavailable -> result.exportId
            else -> null
        }
        if (!listed && last != exportId) return
        mutableState.update {
            it.copy(branchReportExport = presentation.copy(progress = LocalBranchReportExportProgress.RECOVERING))
        }
        runWork(LocalWorkBusy.REPORT_EXPORT_LOOKUP) { ticket ->
            val lifetime = exportLifetime(ticket)
            try {
                val result = gateway.recoverBranchReportExport(exportId, runtime.dependencies.branchReportFiles, lifetime)
                currentCoroutineContext().ensureActive()
                if (isTicketCurrent(ticket) && lifetime.isCurrent()) applyExportResult(result)
            } finally {
                endExportLifetime(lifetime)
            }
        }
    }

    /** Stops the wait/local capability, not a claimed rollback of an already-linked CSV or audit. */
    fun cancelExport(token: NavigationToken) {
        if (!displayCurrent(token) ||
            mutableState.value.busy !in setOf(LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP)
        ) return
        reportFileLifetime?.end()
        cancelActiveWork()
    }

    private fun exportLifetime(ticket: WorkflowRequestTicket): LocalBranchReportExportLifetime {
        // Native IO samples only synchronized StateFlows and the exact session's current
        // connection capability. End and native commit-start share the bridge's short gate.
        return runtime.dependencies.branchReportFiles.newLifetime {
            session.isCurrent() &&
                session.lifecycle?.value == LocalSessionLifecycle.ACTIVE &&
                runtime.navigator.isCurrent(ticket.navigation)
        }.also { reportFileLifetime = it }
    }

    private fun endExportLifetime(lifetime: LocalBranchReportExportLifetime) {
        lifetime.end()
        if (reportFileLifetime === lifetime) reportFileLifetime = null
    }

    fun applyExportResult(result: LocalBranchReportExportResult) {
        mutableState.update { it.copy(branchReportExport = it.branchReportExport.copy(progress = null, result = result)) }
        val problem = when (result) {
            is LocalBranchReportExportResult.Outcome -> result.record.serviceProblem
            is LocalBranchReportExportResult.AuditRecovered -> result.serviceProblem
            is LocalBranchReportExportResult.Unavailable -> result.serviceProblem
            LocalBranchReportExportResult.ChooserCancelled -> null
        }
        if (problem == LocalServiceProblem.SESSION_ENDED) runtime.localSessionEnded(session)
        // EXPORT denial alone is not VIEW denial: keep the original authorized report page.
        // Actual session/policy lifetime loss still clears it through the existing monitor.
    }

    fun watchLifecycle(lifecycle: StateFlow<LocalSessionLifecycle>, activationTicket: Long) {
        reportLifecycle = scope.launch {
            lifecycle.collect { value ->
                if (isActiveAndOpen(activationTicket) && value != LocalSessionLifecycle.ACTIVE) {
                    val cleanup = LocalSessionCleanup()
                    cleanup.attempt { reportFileLifetime?.end() }
                    val problem = when (value) {
                        LocalSessionLifecycle.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
                        LocalSessionLifecycle.AUTHORITY_UNAVAILABLE -> LocalServiceProblem.UNAVAILABLE
                        else -> LocalServiceProblem.SESSION_ENDED
                    }
                    // Clear even when current() is already false. A late read cannot revive this
                    // capability's page, and the root owns subsequent revocation-only cleanup.
                    mutableState.update { current ->
                        LocalWorkspaceState(
                            workflow = LocalWorkflow.REPORTS,
                            branchReportQuery = current.branchReportQuery.copy(after = null, expectedBranchRevision = null),
                            readProblem = problem,
                        )
                    }
                    cleanup.attempt { cancelActiveWork() }
                    cleanup.attempt { runtime.localSessionEnded(session, problem) }
                    cleanup.throwIfFailed()
                }
            }
        }
    }

    fun endExportLifetimeForCleanup() {
        reportFileLifetime?.end()
        reportFileLifetime = null
    }

    fun cancelLifecycleWatch() {
        reportLifecycle?.cancel()
        reportLifecycle = null
    }
}
