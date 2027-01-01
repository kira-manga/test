package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalBranchReportDocument
import com.ukkera.pos.app.LocalBranchReportExportCoverage
import com.ukkera.pos.app.LocalBranchReportExportHistory
import com.ukkera.pos.app.LocalBranchReportSection
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalWorkBusy
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant

private const val MILLIS_PER_DAY_UTC: Long = 86_400_000L

private enum class ReportBusinessGroup(
    val id: String,
    val glyph: Glyph,
    val sections: List<LocalBranchReportSection>,
) {
    OVERVIEW(
        id = "overview",
        glyph = Glyph.CHART,
        sections = listOf(LocalBranchReportSection.WHOLE_PERIOD_SUMMARY),
    ),
    SALES_PAYMENTS(
        id = "sales_payments",
        glyph = Glyph.BAG,
        sections = listOf(
            LocalBranchReportSection.PAID_SALES,
            LocalBranchReportSection.COLLECTIONS,
            LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS,
            LocalBranchReportSection.FOOD_PAID_SALES,
            LocalBranchReportSection.FOOD_COLLECTIONS,
        ),
    ),
    CASH_SAFE(
        id = "cash_safe",
        glyph = Glyph.WALLET,
        sections = listOf(
            LocalBranchReportSection.CASH_SESSIONS,
            LocalBranchReportSection.SAFE_TRANSFERS,
            LocalBranchReportSection.TIPS,
        ),
    ),
    RETURNS_CORRECTIONS(
        id = "returns_corrections",
        glyph = Glyph.ORDER,
        sections = listOf(
            LocalBranchReportSection.ACCEPTED_RETURNS,
            LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS,
            LocalBranchReportSection.PAYMENT_CORRECTIONS,
            LocalBranchReportSection.CONTAINER_DEPOSITS,
        ),
    ),
}

private val FOOD_REPORT_SECTIONS: Set<LocalBranchReportSection> = setOf(
    LocalBranchReportSection.FOOD_PAID_SALES,
    LocalBranchReportSection.FOOD_COLLECTIONS,
    LocalBranchReportSection.TIPS,
    LocalBranchReportSection.FOOD_REFUND_OBLIGATIONS,
    LocalBranchReportSection.CONTAINER_DEPOSITS,
)

internal fun visibleReportSectionsForGroup(
    sections: List<LocalBranchReportSection>,
    showFoodSections: Boolean,
    currentSection: LocalBranchReportSection? = null,
): List<LocalBranchReportSection> =
    if (showFoodSections) sections
    else sections.filter { it !in FOOD_REPORT_SECTIONS || it == currentSection }

private fun reportGroupFor(section: LocalBranchReportSection): ReportBusinessGroup =
    ReportBusinessGroup.entries.firstOrNull { section in it.sections } ?: ReportBusinessGroup.OVERVIEW

private fun posDateRangeToUtcBounds(range: PosDateRange): Pair<UtcInstant?, UtcInstant?> {
    val startIso = range.startDateIso?.takeIf { it.isNotBlank() }
    if (range.preset == PosDateRangePreset.ALL_TIME || startIso == null) {
        return null to null
    }
    val endIso = range.endDateIso?.takeIf { it.isNotBlank() } ?: startIso
    val from = runCatching { UtcInstant.parseCanonical("${startIso}T00:00:00Z") }.getOrNull() ?: return null to null
    val endDayMillis = isoDateToEpochMillis(endIso) ?: return null to null
    val throughExclusiveIso = epochMillisToIsoDate(endDayMillis + MILLIS_PER_DAY_UTC)
    val through = runCatching { UtcInstant.parseCanonical("${throughExclusiveIso}T00:00:00Z") }.getOrNull() ?: return null to null
    return if (from < through) from to through else null to null
}

internal fun utcBoundsToPosDateRange(
    from: UtcInstant?,
    through: UtcInstant?,
    nowEpochMillis: Long = currentPosEpochMillis(),
): PosDateRange {
    if (from == null && through == null) {
        return PosDateRange(preset = PosDateRangePreset.ALL_TIME)
    }
    val startIso = from?.canonicalString()?.take(10)
    val endIso = through?.let { inst ->
        val dayMillis = isoDateToEpochMillis(inst.canonicalString().take(10))
        if (dayMillis != null) epochMillisToIsoDate(dayMillis - MILLIS_PER_DAY_UTC) else inst.canonicalString().take(10)
    } ?: startIso
    val matchedPreset = listOf(
        PosDateRangePreset.TODAY,
        PosDateRangePreset.LAST_7_DAYS,
        PosDateRangePreset.LAST_30_DAYS,
    ).firstOrNull { candidate ->
        val resolved = resolveDateRangePreset(candidate, nowEpochMillis)
        resolved.startDateIso == startIso && resolved.endDateIso == endIso
    } ?: PosDateRangePreset.CUSTOM
    return PosDateRange(
        startDateIso = startIso,
        endDateIso = endIso,
        preset = matchedPreset,
    )
}

/** Actual branch-workspace report route; never used to dress training/central data as local facts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalBranchReportScreen(
    state: LocalWorkspaceState,
    capabilityCurrent: Boolean,
    selectSection: (LocalBranchReportSection) -> Unit,
    selectReportSale: (DomainId) -> Unit,
    restart: () -> Unit,
    next: () -> Unit,
    retry: () -> Unit,
    filesBound: Boolean,
    export: (LocalBranchReportExportCoverage?) -> Unit,
    exportHistory: (Boolean) -> Unit,
    recoverExport: (DomainId) -> Unit,
    cancelExport: () -> Unit,
    selectReportPeriod: (UtcInstant?, UtcInstant?) -> Unit = { _, _ -> },
    dashboardContext: ManagerDashboardContext? = null,
    openDashboard: (() -> Unit)? = null,
    remoteMasterClient: Boolean = false,
    sessionProblem: LocalServiceProblem? = null,
    showSections: Boolean = true,
    showFoodSections: Boolean = true,
) {
    val language = LocalAppLanguage.current
    val selectedReport = state.branchReportQuery.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS
    val wholePeriodReport = state.branchReportQuery.section == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
    var saleIdInput by remember(state.branchReportQuery.section, state.branchReportQuery.selectedSaleId) {
        mutableStateOf(state.branchReportQuery.selectedSaleId?.value.orEmpty())
    }
    var dateRange by remember(
        state.branchReportQuery.section,
        state.branchReportQuery.periodFromInclusive,
        state.branchReportQuery.periodThroughExclusive,
    ) {
        mutableStateOf(
            utcBoundsToPosDateRange(
                state.branchReportQuery.periodFromInclusive,
                state.branchReportQuery.periodThroughExclusive,
            ),
        )
    }
    val enteredSaleId = runCatching { DomainId(saleIdInput.trim()) }.getOrNull()
    val exporting = state.busy in setOf(LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP)
    // A known-invalid session/connection cannot retain even a previously authorized page.
    val page = state.page?.branchReport?.takeIf {
        capabilityCurrent && (!state.working || exporting) && state.readProblem == null &&
            it.section == state.branchReportQuery.section && it.after == state.branchReportQuery.after &&
            it.selectedSaleId == state.branchReportQuery.selectedSaleId &&
            (!wholePeriodReport || (it.wholePeriodSummary?.periodFromInclusive == state.branchReportQuery.periodFromInclusive &&
                it.wholePeriodSummary?.periodThroughExclusive == state.branchReportQuery.periodThroughExclusive))
    }
    // Remember recently loaded paid sales so the Tender Breakdown Sale Picker can offer instant search.
    var knownPaidSales by remember { mutableStateOf<List<LocalBranchReportDocument>>(emptyList()) }
    LaunchedEffect(page, capabilityCurrent) {
        if (!capabilityCurrent) {
            knownPaidSales = emptyList()
        } else if (page?.section == LocalBranchReportSection.PAID_SALES && page.documents.isNotEmpty()) {
            val merged = LinkedHashMap<DomainId, LocalBranchReportDocument>()
            page.documents.forEach { merged[it.id] = it }
            knownPaidSales.forEach { if (it.id !in merged) merged[it.id] = it }
            knownPaidSales = merged.values.take(200)
        }
    }

    val currentSection = state.branchReportQuery.section
    val activeGroup = remember(currentSection) { reportGroupFor(currentSection) }
    val canRead = capabilityCurrent && !state.working
    val problem = state.readProblem ?: if (!capabilityCurrent) LocalServiceProblem.SESSION_ENDED else null

    BoxWithConstraints(Modifier.fillMaxSize().testTag(PosTestTags.REPORTS_SCREEN), contentAlignment = Alignment.TopCenter) {
        val compact = maxWidth < 600.dp
        val wideGrid = maxWidth >= 720.dp

        // Dedicated Manager Dashboard view: never render Reports chrome below it (eliminates flicker).
        if (dashboardContext != null) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(if (compact) 12.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (capabilityCurrent) {
                    item(key = "manager-dashboard-overview") {
                        LocalManagerDashboardCard(
                            context = dashboardContext,
                            summary = page?.wholePeriodSummary,
                            capabilityCurrent = capabilityCurrent,
                            onViewReports = { dashboardContext.onNavigateArea(AppArea.REPORTS) },
                        )
                    }
                }
                item(key = "manager-dashboard-progress") {
                    PosFixedProgressSlot(visible = state.working && capabilityCurrent)
                }
                problem?.let { value ->
                    item(key = "manager-dashboard-problem") {
                        PosCard {
                            Notice(
                                localReadProblem(value, remoteMasterClient),
                                caution = true,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                                code = "POS-RPT-004",
                                screen = "branch.report.screen",
                            )
                            if (value != LocalServiceProblem.REPORT_RESTART_REQUIRED) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_reports_retry_this_page_en, Res.string.pos_reports_retry_this_page_ar),
                                    onClick = retry,
                                    enabled = canRead,
                                    glyph = Glyph.REFRESH,
                                )
                            }
                        }
                    }
                }
            }
            return@BoxWithConstraints
        }

        PosContentTransition(targetState = initialPageLoading(state, state.workflow) && capabilityCurrent) { loading ->
            if (loading) {
                PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
                return@PosContentTransition
            }
            LazyColumn(
                modifier = Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(if (compact) 12.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (openDashboard != null && capabilityCurrent) item {
                    PosDestinationRow(posText(Res.string.pos_dashboard_title_en, Res.string.pos_dashboard_title_ar), onClick = openDashboard)
                }

                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionHeading(
                            title = if (!showSections) {
                                reportSectionTitle(currentSection)
                            } else {
                                posText(Res.string.pos_reports_branch_reports_totals_en, Res.string.pos_reports_branch_reports_totals_ar)
                            },
                            subtitle = posText(Res.string.pos_w17_rpt_header_sub_en, Res.string.pos_w17_rpt_header_sub_ar),
                        )
                        LiveSyncStatusPill(
                            readProblem = problem,
                            sessionProblem = sessionProblem,
                            working = state.working || (capabilityCurrent && state.page == null && state.readProblem == null),
                            onlineText = posText(Res.string.pos_reports_local_live_data_en, Res.string.pos_reports_local_live_data_ar),
                            wasOffline = state.reconnectingFromOffline,
                        )
                    }
                }

                if (showSections) item(key = "report-group-tabs") {
                    val tabItems = listOf(
                        PosTabItem(
                            id = ReportBusinessGroup.OVERVIEW.id,
                            label = posText(Res.string.pos_w12_b6_rpt_tab_overview_en, Res.string.pos_w12_b6_rpt_tab_overview_ar),
                            glyph = ReportBusinessGroup.OVERVIEW.glyph,
                        ),
                        PosTabItem(
                            id = ReportBusinessGroup.SALES_PAYMENTS.id,
                            label = posText(Res.string.pos_w12_b6_rpt_tab_sales_payments_en, Res.string.pos_w12_b6_rpt_tab_sales_payments_ar),
                            glyph = ReportBusinessGroup.SALES_PAYMENTS.glyph,
                        ),
                        PosTabItem(
                            id = ReportBusinessGroup.CASH_SAFE.id,
                            label = posText(Res.string.pos_w12_b6_rpt_tab_cash_safe_en, Res.string.pos_w12_b6_rpt_tab_cash_safe_ar),
                            glyph = ReportBusinessGroup.CASH_SAFE.glyph,
                        ),
                        PosTabItem(
                            id = ReportBusinessGroup.RETURNS_CORRECTIONS.id,
                            label = posText(Res.string.pos_w12_b6_rpt_tab_returns_corrections_en, Res.string.pos_w12_b6_rpt_tab_returns_corrections_ar),
                            glyph = ReportBusinessGroup.RETURNS_CORRECTIONS.glyph,
                        ),
                    )
                    PosTabBar(
                        tabs = tabItems,
                        selectedIndex = ReportBusinessGroup.entries.indexOf(activeGroup),
                        onSelect = { idx ->
                            val targetGroup = ReportBusinessGroup.entries[idx]
                            val groupSections = visibleReportSectionsForGroup(targetGroup.sections, showFoodSections, currentSection)
                            if (canRead && currentSection !in groupSections && groupSections.isNotEmpty()) {
                                selectSection(groupSections.first())
                            }
                        },
                        scrollable = compact,
                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.REPORTS_TABS),
                    )
                }

                val visibleGroupSections = visibleReportSectionsForGroup(activeGroup.sections, showFoodSections, currentSection)
                if ((showSections && visibleGroupSections.size > 1) || wholePeriodReport || selectedReport) item {
                    PosCard(padding = PaddingValues(14.dp)) {
                        if (showSections && visibleGroupSections.size > 1) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                visibleGroupSections.forEach { section ->
                                    PosChip(
                                        selected = currentSection == section,
                                        enabled = canRead,
                                        onClick = { selectSection(section) },
                                        label = reportSectionTitle(section),
                                    )
                                }
                            }
                        }

                        if (wholePeriodReport) {
                            if (showSections && visibleGroupSections.size > 1) HorizontalDivider(color = Outline)
                            PosDateRangePickerField(
                                value = dateRange,
                                onValueChange = { nextRange ->
                                    dateRange = nextRange
                                    val (from, through) = posDateRangeToUtcBounds(nextRange)
                                    selectReportPeriod(from, through)
                                },
                                label = posText(Res.string.pos_w12_b6_rpt_period_label_en, Res.string.pos_w12_b6_rpt_period_label_ar),
                                enabled = canRead,
                                modifier = Modifier.spotlightAnchor(TrainingAnchorIds.REPORTS_DATE_RANGE),
                            )
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w12_b6_rpt_refresh_summary_en, Res.string.pos_w12_b6_rpt_refresh_summary_ar),
                                glyph = Glyph.REFRESH,
                                onClick = {
                                    val (from, through) = posDateRangeToUtcBounds(dateRange)
                                    selectReportPeriod(from, through)
                                },
                                enabled = canRead,
                                modifier = Modifier.testTag(PosTestTags.REPORTS_REFRESH_BUTTON),
                            )
                        }

                        if (selectedReport) {
                            if (showSections && visibleGroupSections.size > 1) HorizontalDivider(color = Outline)
                            val saleOptions = remember(knownPaidSales, language) {
                                knownPaidSales.mapIndexed { idx, doc ->
                                    val primaryAmount = doc.amounts.firstOrNull()?.let { formatMoneyGrouped(it.amount, language) }
                                    PosPickerOption(
                                        id = doc.id.value,
                                        value = doc.id,
                                        title = posResolvedText(
                                            language,
                                            Res.string.pos_w17_rpt_sale_order_label_en,
                                            Res.string.pos_w17_rpt_sale_order_label_ar,
                                            language.digits((idx + 1).toString()),
                                        ),
                                        subtitle = primaryAmount,
                                        badge = language.text(doc.status),
                                    )
                                }
                            }
                            val selectedSaleOption = remember(saleOptions, state.branchReportQuery.selectedSaleId, language) {
                                val selectedId = state.branchReportQuery.selectedSaleId ?: return@remember null
                                saleOptions.firstOrNull { it.value == selectedId }
                                    ?: PosPickerOption(
                                        id = selectedId.value,
                                        value = selectedId,
                                        title = posResolvedText(
                                            language,
                                            Res.string.pos_w17_rpt_selected_sale_label_en,
                                            Res.string.pos_w17_rpt_selected_sale_label_ar,
                                        ),
                                    )
                            }
                            if (saleOptions.isNotEmpty()) {
                                PosSearchablePickerField(
                                    selected = selectedSaleOption,
                                    options = saleOptions,
                                    onSelect = { opt ->
                                        opt?.let {
                                            saleIdInput = it.value.value
                                            selectReportSale(it.value)
                                        }
                                    },
                                    label = posText(Res.string.pos_w12_b6_rpt_select_sale_label_en, Res.string.pos_w12_b6_rpt_select_sale_label_ar),
                                    placeholder = posText(Res.string.pos_w12_b6_rpt_select_sale_placeholder_en, Res.string.pos_w12_b6_rpt_select_sale_placeholder_ar),
                                    enabled = canRead,
                                )
                            } else {
                                Text(
                                    posText(Res.string.pos_w12_b6_rpt_browse_paid_sales_hint_en, Res.string.pos_w12_b6_rpt_browse_paid_sales_hint_ar),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_w12_b6_rpt_browse_paid_sales_cta_en, Res.string.pos_w12_b6_rpt_browse_paid_sales_cta_ar),
                                    glyph = Glyph.BAG,
                                    onClick = { selectSection(LocalBranchReportSection.PAID_SALES) },
                                    enabled = canRead,
                                )
                            }
                            ExpandableDetailsSection(
                                title = posText(Res.string.pos_w12_b6_rpt_manual_sale_ref_toggle_en, Res.string.pos_w12_b6_rpt_manual_sale_ref_toggle_ar),
                                initiallyExpanded = false,
                            ) {
                                OutlinedTextField(
                                    value = saleIdInput,
                                    onValueChange = { if (it.length <= 36) saleIdInput = it },
                                    enabled = canRead,
                                    singleLine = true,
                                    isError = saleIdInput.isNotEmpty() && enteredSaleId == null,
                                    label = { Text(posText(Res.string.pos_reports_selected_paid_sale_id_en, Res.string.pos_reports_selected_paid_sale_id_ar)) },
                                    supportingText = {
                                        Text(
                                            posText(Res.string.pos_reports_enter_the_exact_canonical_lowercase_en, Res.string.pos_reports_enter_the_exact_canonical_lowercase_ar),
                                        )
                                    },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_reports_read_selected_paid_sale_en, Res.string.pos_reports_read_selected_paid_sale_ar),
                                    glyph = Glyph.SEARCH,
                                    onClick = { enteredSaleId?.let(selectReportSale) },
                                    enabled = canRead && enteredSaleId != null,
                                )
                            }
                            if (state.branchReportQuery.selectedSaleId == null) {
                                Text(
                                    posText(Res.string.pos_reports_no_paid_sale_is_selected_or_read_yet_en, Res.string.pos_reports_no_paid_sale_is_selected_or_read_yet_ar),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                            }
                        }
                    }
                }

                item { PosFixedProgressSlot(visible = state.working && capabilityCurrent) }
                if (state.working && capabilityCurrent && exporting) item(key = "branch-report-loading") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        Text(
                            if (exporting) reportExportProgress(state.branchReportExport.progress)
                            else if (remoteMasterClient) copy(Copy.SYNCING_REMOTE_MASTER)
                            else posText(Res.string.pos_reports_reading_the_authorized_local_page_en, Res.string.pos_reports_reading_the_authorized_local_page_ar),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                        if (exporting) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_reports_stop_waiting_keep_recovery_evidence_en, Res.string.pos_reports_stop_waiting_keep_recovery_evidence_ar),
                                onClick = cancelExport,
                                glyph = Glyph.CLOSE,
                            )
                        }
                    }
                }

                problem?.let { value ->
                    item {
                        PosCard {
                            Notice(
                                localReadProblem(value, remoteMasterClient),
                                caution = true,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-RPT-004", screen = "branch.report.screen")
                            if (value != LocalServiceProblem.REPORT_RESTART_REQUIRED) {
                                Text(
                                    posText(Res.string.pos_reports_no_retained_report_amounts_are_shown_en, Res.string.pos_reports_no_retained_report_amounts_are_shown_ar),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_reports_retry_this_page_en, Res.string.pos_reports_retry_this_page_ar),
                                    onClick = retry,
                                    enabled = canRead,
                                    glyph = Glyph.REFRESH,
                                )
                            }
                        }
                    }
                }

                if (page != null) {
                    val wholeSummary = page.wholePeriodSummary
                    if (wholeSummary != null) {
                        item { ReportWholePeriodSummaryCard(wholeSummary) }
                    } else {
                        if (page.documents.isEmpty()) item {
                            PosEmptyState(
                                glyph = Glyph.ORDER,
                                title = posText(Res.string.pos_reports_no_documents_in_this_authorized_page_en, Res.string.pos_reports_no_documents_in_this_authorized_page_ar),
                                subtitle = posText(Res.string.pos_w17_rpt_empty_sub_en, Res.string.pos_w17_rpt_empty_sub_ar),
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        // Retail and FOOD can genuinely share a UUID without sharing a document source.
                        val documentRows = page.documents.chunked(if (wideGrid) 2 else 1)
                        items(
                            documentRows,
                            key = { row -> "${page.section.name}/${row.joinToString(",") { it.id.value }}" },
                            contentType = { "report-document-row-${page.section.name}" },
                        ) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                row.forEach { document ->
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ReportDocumentCard(page.section, document)
                                        if (page.section == LocalBranchReportSection.PAID_SALES) {
                                            PosSecondaryButton(
                                                text = posText(Res.string.pos_w17_rpt_inspect_tenders_btn_en, Res.string.pos_w17_rpt_inspect_tenders_btn_ar),
                                                onClick = { selectReportSale(document.id) },
                                                enabled = canRead,
                                                glyph = Glyph.WALLET,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                }
                                if (wideGrid && row.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        item {
                            Text(
                                posText(Res.string.pos_w17_rpt_page_count_en, Res.string.pos_w17_rpt_page_count_ar, language.digits(page.documents.size.toString())),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                        }
                    }
                }

                item {
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_w17_rpt_details_title_en, Res.string.pos_w17_rpt_details_title_ar),
                        subtitle = posText(Res.string.pos_w17_rpt_details_sub_en, Res.string.pos_w17_rpt_details_sub_ar),
                        initiallyExpanded = false,
                    ) {
                        if (page != null) {
                            ReportReadMetadataContent(page)
                            HorizontalDivider(color = Outline)
                        }
                        Notice(
                            posText(Res.string.pos_reports_local_freshness_standby_copy_not_con_en, Res.string.pos_reports_local_freshness_standby_copy_not_con_ar),
                            info = true,
                        )
                        Notice(
                            posText(Res.string.pos_reports_whole_period_summary_scans_all_match_en, Res.string.pos_reports_whole_period_summary_scans_all_match_ar),
                            info = true,
                        )
                        Notice(reportSectionNotice(state.branchReportQuery.section))
                    }
                }

                if (state.branchReportQuery.after != null || page?.nextAfter != null) item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.branchReportQuery.after != null) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_reports_restart_at_first_page_en, Res.string.pos_reports_restart_at_first_page_ar),
                                onClick = restart,
                                enabled = canRead && (!selectedReport || state.branchReportQuery.selectedSaleId != null),
                            )
                        }
                        if (!selectedReport && !wholePeriodReport && page?.nextAfter != null) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_reports_next_page_same_read_revision_en, Res.string.pos_reports_next_page_same_read_revision_ar),
                                onClick = next,
                                enabled = canRead,
                            )
                        }
                    }
                }

                if (!wholePeriodReport) item {
                    PosCard {
                        CardHeading(
                            title = posText(Res.string.pos_w17_rpt_export_title_en, Res.string.pos_w17_rpt_export_title_ar),
                            subtitle = posText(Res.string.pos_w17_rpt_export_sub_en, Res.string.pos_w17_rpt_export_sub_ar),
                        )
                        if (!filesBound) {
                            Notice(
                                posText(Res.string.pos_reports_native_local_file_delivery_is_not_bo_en, Res.string.pos_reports_native_local_file_delivery_is_not_bo_ar),
                                info = true)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PosPrimaryButton(
                                text = posText(Res.string.pos_w17_rpt_export_csv_btn_en, Res.string.pos_w17_rpt_export_csv_btn_ar),
                                onClick = { export(null) },
                                enabled = canRead && filesBound && page != null,
                                glyph = Glyph.DOWNLOAD,
                                modifier = Modifier
                                    .testTag(PosTestTags.REPORTS_EXPORT_BUTTON)
                                    .spotlightAnchor(TrainingAnchorIds.REPORTS_EXPORT),
                            )
                            if (!selectedReport) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_w17_rpt_export_all_csv_btn_en, Res.string.pos_w17_rpt_export_all_csv_btn_ar),
                                    onClick = { export(LocalBranchReportExportCoverage.COMPLETE_CURRENT_SECTION_V2) },
                                    enabled = canRead && filesBound && page != null,
                                    glyph = Glyph.DOWNLOAD,
                                )
                            }
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_rpt_export_history_btn_en, Res.string.pos_w17_rpt_export_history_btn_ar),
                                onClick = { exportHistory(false) },
                                enabled = canRead && filesBound,
                                glyph = Glyph.CLOCK,
                            )
                        }
                        ExpandableDetailsSection(
                            title = posText(Res.string.pos_reports_export_policy_bounds_en, Res.string.pos_reports_export_policy_bounds_ar),
                            initiallyExpanded = false,
                        ) {
                            Notice(
                                posText(Res.string.pos_reports_choose_a_file_name_in_this_app_s_fix_en, Res.string.pos_reports_choose_a_file_name_in_this_app_s_fix_ar),
                                info = true,
                            )
                            Text(
                                if (selectedReport) {
                                    posText(Res.string.pos_reports_export_freshly_reads_exactly_this_se_en, Res.string.pos_reports_export_freshly_reads_exactly_this_se_ar)
                                } else {
                                    posText(Res.string.pos_reports_export_reads_fresh_data_after_record_en, Res.string.pos_reports_export_reads_fresh_data_after_record_ar)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                        }
                    }
                }

                if (capabilityCurrent) {
                    state.branchReportExport.result?.let { result ->
                        item {
                            ReportExportResult(result, canRead && filesBound, recoverExport)
                        }
                    }
                    when (val history = state.branchReportExport.history) {
                        is LocalBranchReportExportHistory.Unavailable -> item {
                            PosCard {
                                history.serviceProblem?.let { Notice(localProblem(it), caution = true, code = "POS-RPT-002", screen = "branch.report.screen") }
                                history.fileProblem?.let { Notice(reportFileProblem(it), caution = true, code = "POS-RPT-001", screen = "branch.report.screen") }
                            }
                        }
                        is LocalBranchReportExportHistory.Available -> {
                            item {
                                CardHeading(
                                    title = posText(Res.string.pos_w17_rpt_export_history_title_en, Res.string.pos_w17_rpt_export_history_title_ar),
                                )
                                if (history.records.isEmpty()) {
                                    PosEmptyState(
                                        glyph = Glyph.ORDER,
                                        title = posText(Res.string.pos_reports_no_receipts_on_this_authorized_local_en, Res.string.pos_reports_no_receipts_on_this_authorized_local_ar),
                                        subtitle = posText(Res.string.pos_w17_rpt_export_history_empty_sub_en, Res.string.pos_w17_rpt_export_history_empty_sub_ar),
                                    )
                                }
                            }
                            items(
                                history.records,
                                key = { "export-${it.receipt.exportId.value}" },
                                contentType = { "report-export-record" },
                            ) { record ->
                                ReportExportRecord(record, canRead && filesBound, recoverExport, detailed = false)
                            }
                            if (history.nextAfter != null) item {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_reports_next_receipt_page_en, Res.string.pos_reports_next_receipt_page_ar),
                                    onClick = { exportHistory(true) },
                                    enabled = canRead && filesBound,
                                )
                            }
                        }
                        null -> Unit
                    }
                }
            }
        }
    }
}
