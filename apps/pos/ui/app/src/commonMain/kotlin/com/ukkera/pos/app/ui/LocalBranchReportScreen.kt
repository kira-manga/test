package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.ukkera.pos.app.LocalBranchReportPage
import com.ukkera.pos.app.LocalBranchReportSection
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalWorkBusy
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.OperationalBusinessDay
import com.ukkera.pos.app.resolveLocalBranchUtcOffsetMinutes
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.datetime.LocalDate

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

internal sealed interface PosDateRangeBoundsResult {
    data class Valid(
        val fromInclusive: UtcInstant?,
        val throughExclusive: UtcInstant?,
    ) : PosDateRangeBoundsResult

    data object InvertedRange : PosDateRangeBoundsResult
}

internal fun posDateRangeToUtcBoundsChecked(
    range: PosDateRange,
    utcOffsetMinutes: Int = 0,
): PosDateRangeBoundsResult {
    val startIso = range.startDateIso?.trim()?.takeIf { it.isNotEmpty() }
    if (range.preset == PosDateRangePreset.ALL_TIME || startIso == null) {
        return PosDateRangeBoundsResult.Valid(null, null)
    }
    val endIso = range.endDateIso?.trim()?.takeIf { it.isNotEmpty() } ?: startIso
    val startDate = runCatching { LocalDate.parse(startIso) }.getOrNull()
        ?: return PosDateRangeBoundsResult.InvertedRange
    val endDate = runCatching { LocalDate.parse(endIso) }.getOrNull()
        ?: return PosDateRangeBoundsResult.InvertedRange
    if (startDate > endDate) {
        return PosDateRangeBoundsResult.InvertedRange
    }
    val from = OperationalBusinessDay.businessDayUtcWindow(startDate, utcOffsetMinutes).first
    val through = OperationalBusinessDay.businessDayUtcWindow(endDate, utcOffsetMinutes).second
    return if (from < through) {
        PosDateRangeBoundsResult.Valid(from, through)
    } else {
        PosDateRangeBoundsResult.InvertedRange
    }
}

internal fun utcBoundsToPosDateRange(
    from: UtcInstant?,
    through: UtcInstant?,
    nowEpochMillis: Long = currentPosEpochMillis(),
    utcOffsetMinutes: Int = 0,
): PosDateRange {
    if (from == null && through == null) {
        return PosDateRange(preset = PosDateRangePreset.ALL_TIME)
    }
    val startIso = from?.let {
        OperationalBusinessDay.resolveBusinessDate(it, utcOffsetMinutes).toString()
    }
    val endIso = through?.let { inst ->
        OperationalBusinessDay.resolveBusinessDate(
            UtcInstant(inst.value - 1.milliseconds),
            utcOffsetMinutes,
        ).toString()
    } ?: startIso
    val localNowMillis = nowEpochMillis + utcOffsetMinutes.toLong() * 60_000L
    val matchedPreset = listOf(
        PosDateRangePreset.TODAY,
        PosDateRangePreset.LAST_7_DAYS,
        PosDateRangePreset.LAST_30_DAYS,
    ).firstOrNull { candidate ->
        val resolved = resolveDateRangePreset(candidate, localNowMillis)
        resolved.startDateIso == startIso && resolved.endDateIso == endIso
    } ?: PosDateRangePreset.CUSTOM
    return PosDateRange(
        startDateIso = startIso,
        endDateIso = endIso,
        preset = matchedPreset,
    )
}

/** Actual branch-workspace report route; never used to dress training/central data as local facts. */
@Suppress("UNUSED_PARAMETER")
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
    val tokens = LocalUkkeraTokens.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    var inspectTenderModalSaleId by remember { mutableStateOf<DomainId?>(null) }
    var lastPaidSalesPage by remember { mutableStateOf<LocalBranchReportPage?>(null) }
    var saleLookupModalOpen by remember { mutableStateOf(false) }
    var saleIdInput by remember(state.branchReportQuery.section, state.branchReportQuery.selectedSaleId) {
        mutableStateOf(state.branchReportQuery.selectedSaleId?.value.orEmpty())
    }
    var dateRangeValidationError by remember(state.branchReportQuery.section) { mutableStateOf(false) }
    var dateRange by remember(
        state.branchReportQuery.section,
        state.branchReportQuery.periodFromInclusive,
        state.branchReportQuery.periodThroughExclusive,
        localOffsetMinutes,
    ) {
        mutableStateOf(
            utcBoundsToPosDateRange(
                from = state.branchReportQuery.periodFromInclusive,
                through = state.branchReportQuery.periodThroughExclusive,
                utcOffsetMinutes = localOffsetMinutes,
            ),
        )
    }
    val enteredSaleId = runCatching { DomainId(saleIdInput.trim()) }.getOrNull()
    val exporting = state.busy in setOf(LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP)
    val rawWholePeriod = state.branchReportQuery.section == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
    // A known-invalid session/connection cannot retain even a previously authorized page.
    val page = state.page?.branchReport?.takeIf {
        capabilityCurrent && (!state.working || exporting) && state.readProblem == null &&
            it.section == state.branchReportQuery.section && it.after == state.branchReportQuery.after &&
            it.selectedSaleId == state.branchReportQuery.selectedSaleId &&
            (!rawWholePeriod || (it.wholePeriodSummary?.periodFromInclusive == state.branchReportQuery.periodFromInclusive &&
                it.wholePeriodSummary?.periodThroughExclusive == state.branchReportQuery.periodThroughExclusive))
    }
    // Remember recently loaded paid sales so the Tender Breakdown Sale Picker and 1-step Inspect modal stay seamless.
    var knownPaidSales by remember { mutableStateOf<List<LocalBranchReportDocument>>(emptyList()) }
    LaunchedEffect(page, capabilityCurrent) {
        if (!capabilityCurrent) {
            knownPaidSales = emptyList()
            lastPaidSalesPage = null
            inspectTenderModalSaleId = null
        } else if (page?.section == LocalBranchReportSection.PAID_SALES) {
            lastPaidSalesPage = page
            if (page.documents.isNotEmpty()) {
                // Keep existing entries in stable order so Sale Receipt #N labels never shift across pages.
                val merged = LinkedHashMap<DomainId, LocalBranchReportDocument>()
                knownPaidSales.forEach { merged[it.id] = it }
                page.documents.forEach { merged[it.id] = it }
                knownPaidSales = merged.values.take(200)
            }
        }
    }

    val tenderModalActive = inspectTenderModalSaleId != null && capabilityCurrent
    val displaySection = if (tenderModalActive) {
        LocalBranchReportSection.PAID_SALES
    } else {
        state.branchReportQuery.section
    }
    val displayPage = if (tenderModalActive) {
        lastPaidSalesPage
    } else {
        page
    }
    val selectedReport = displaySection == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS
    val wholePeriodReport = displaySection == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
    val activeGroup = remember(displaySection) { reportGroupFor(displaySection) }
    val canRead = capabilityCurrent && !state.working
    val problem = state.readProblem ?: if (!capabilityCurrent) LocalServiceProblem.SESSION_ENDED else null

    fun dismissInspectTenderModal() {
        inspectTenderModalSaleId = null
        if (state.branchReportQuery.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS) {
            selectSection(LocalBranchReportSection.PAID_SALES)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().testTag(PosTestTags.REPORTS_SCREEN), contentAlignment = Alignment.TopCenter) {
        val compact = maxWidth < 600.dp
        val wideGrid = maxWidth >= 720.dp

        // Dedicated Manager Dashboard deep-link view (no ping-pong CTA back to Reports).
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
                            onViewReports = null,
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
                                code = "POS-RPT-012",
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

        PosContentTransition(targetState = initialPageLoading(state, state.workflow) && capabilityCurrent && !tenderModalActive) { loading ->
            if (loading) {
                PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
                return@PosContentTransition
            }
            LazyColumn(
                modifier = Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(if (compact) 12.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    val sectionLabel = posText(Res.string.pos_w18_rpt_section_label_en, Res.string.pos_w18_rpt_section_label_ar)
                    val revLabel = posText(Res.string.pos_reports_branch_read_revision_en, Res.string.pos_reports_branch_read_revision_ar)
                    val observedLabel = posText(Res.string.pos_reports_observed_at_the_local_master_utc_en, Res.string.pos_reports_observed_at_the_local_master_utc_ar)
                    val branchIdLabel = posText(Res.string.pos_reports_branch_id_en, Res.string.pos_reports_branch_id_ar)
                    val actorIdLabel = posText(Res.string.pos_reports_authorized_local_actor_id_en, Res.string.pos_reports_authorized_local_actor_id_ar)
                    val selectedSaleLabel = posText(Res.string.pos_reports_explicitly_selected_paid_sale_id_en, Res.string.pos_reports_explicitly_selected_paid_sale_id_ar)
                    val pageAfterLabel = posText(Res.string.pos_reports_page_after_document_id_en, Res.string.pos_reports_page_after_document_id_ar)
                    val currentSectionTitle = reportSectionTitle(displaySection)
                    val metadataEntries = buildList {
                        add(PosTechnicalDetailEntry(sectionLabel, currentSectionTitle, monospace = false))
                        displayPage?.let { p ->
                            add(PosTechnicalDetailEntry(revLabel, language.digits(p.branchRevision.value.toString())))
                            add(PosTechnicalDetailEntry(observedLabel, formatStoreDateTime(p.observedAt, language, localOffsetMinutes)))
                            add(PosTechnicalDetailEntry(branchIdLabel, p.branchId.value))
                            add(PosTechnicalDetailEntry(actorIdLabel, p.actorId.value))
                            p.selectedSaleId?.let { sid ->
                                add(PosTechnicalDetailEntry(selectedSaleLabel, sid.value))
                            }
                            p.after?.let { afterId ->
                                add(PosTechnicalDetailEntry(pageAfterLabel, afterId.value))
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionHeading(
                            title = if (!showSections) {
                                currentSectionTitle
                            } else {
                                posText(Res.string.pos_reports_branch_reports_totals_en, Res.string.pos_reports_branch_reports_totals_ar)
                            },
                            subtitle = posText(Res.string.pos_w17_rpt_header_sub_en, Res.string.pos_w17_rpt_header_sub_ar),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LiveSyncStatusPill(
                                readProblem = problem,
                                sessionProblem = sessionProblem,
                                working = state.working || (capabilityCurrent && state.page == null && state.readProblem == null),
                                onlineText = posText(Res.string.pos_reports_local_live_data_en, Res.string.pos_reports_local_live_data_ar),
                                wasOffline = state.reconnectingFromOffline,
                            )
                            PosInfoDetailsButton(
                                title = posText(Res.string.pos_w18_rpt_info_btn_title_en, Res.string.pos_w18_rpt_info_btn_title_ar),
                                subtitle = posText(Res.string.pos_w18_rpt_info_btn_sub_en, Res.string.pos_w18_rpt_info_btn_sub_ar),
                                entries = metadataEntries,
                                closeLabel = copy(Copy.CLOSE),
                                copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                                copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                                testTag = "reports-header-info-btn",
                                extraContent = {
                                    Notice(
                                        posText(Res.string.pos_reports_local_freshness_standby_copy_not_con_en, Res.string.pos_reports_local_freshness_standby_copy_not_con_ar),
                                        info = true,
                                    )
                                    Notice(
                                        posText(Res.string.pos_reports_whole_period_summary_scans_all_match_en, Res.string.pos_reports_whole_period_summary_scans_all_match_ar),
                                        info = true,
                                    )
                                    Notice(reportSectionNotice(displaySection))
                                },
                            )
                        }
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
                            val groupSections = visibleReportSectionsForGroup(targetGroup.sections, showFoodSections, displaySection)
                            if (canRead && displaySection !in groupSections && groupSections.isNotEmpty()) {
                                inspectTenderModalSaleId = null
                                selectSection(groupSections.first())
                            }
                        },
                        scrollable = compact,
                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.REPORTS_TABS),
                    )
                }

                val visibleGroupSections = visibleReportSectionsForGroup(activeGroup.sections, showFoodSections, displaySection)
                if ((showSections && visibleGroupSections.size > 1) || wholePeriodReport || selectedReport) item(key = "report-filter-bar") {
                    PosCard(padding = PaddingValues(14.dp)) {
                        val hasSectionDropdown = showSections && visibleGroupSections.size > 1
                        val sectionDropdownOptions = visibleGroupSections.map { sec ->
                            PosDropdownOption(
                                value = sec,
                                label = reportSectionTitle(sec),
                            )
                        }

                        val filterDropdown: @Composable (Modifier) -> Unit = { mod ->
                            PosDropdownField(
                                selected = displaySection,
                                options = sectionDropdownOptions,
                                onSelect = { chosen ->
                                    inspectTenderModalSaleId = null
                                    selectSection(chosen)
                                },
                                label = posText(Res.string.pos_w18_rpt_view_selector_label_en, Res.string.pos_w18_rpt_view_selector_label_ar),
                                enabled = canRead,
                                testTag = "reports-view-dropdown",
                                modifier = mod,
                            )
                        }

                        val applyDateRange: (PosDateRange) -> Unit = { nextRange ->
                            dateRange = nextRange
                            if (wholePeriodReport) {
                                val currentOffset = resolveLocalBranchUtcOffsetMinutes()
                                when (val bounds = posDateRangeToUtcBoundsChecked(nextRange, currentOffset)) {
                                    is PosDateRangeBoundsResult.Valid -> {
                                        dateRangeValidationError = false
                                        selectReportPeriod(bounds.fromInclusive, bounds.throughExclusive)
                                    }
                                    PosDateRangeBoundsResult.InvertedRange -> {
                                        dateRangeValidationError = true
                                    }
                                }
                            }
                        }

                        val dateRangeField: @Composable (Modifier) -> Unit = { mod ->
                            Column(
                                modifier = mod,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                PosDateRangePickerField(
                                    value = if (wholePeriodReport) dateRange else PosDateRange(preset = PosDateRangePreset.ALL_TIME),
                                    onValueChange = applyDateRange,
                                    label = posText(Res.string.pos_w12_b6_rpt_period_label_en, Res.string.pos_w12_b6_rpt_period_label_ar),
                                    enabled = canRead && wholePeriodReport,
                                    nowEpochMillis = {
                                        currentPosEpochMillis() + resolveLocalBranchUtcOffsetMinutes().toLong() * 60_000L
                                    },
                                    modifier = Modifier.spotlightAnchor(TrainingAnchorIds.REPORTS_DATE_RANGE),
                                )
                                if (wholePeriodReport && dateRangeValidationError) {
                                    Notice(
                                        posText(
                                            Res.string.pos_w19_rpt_invalid_date_range_en,
                                            Res.string.pos_w19_rpt_invalid_date_range_ar,
                                        ),
                                        caution = true,
                                        code = "POS-RPT-014",
                                        screen = "branch.report.screen",
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                } else if (!wholePeriodReport) {
                                    Text(
                                        text = posText(Res.string.pos_w18_rpt_date_overview_hint_en, Res.string.pos_w18_rpt_date_overview_hint_ar),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                }
                            }
                        }

                        if (hasSectionDropdown) {
                            if (compact) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    filterDropdown(Modifier.fillMaxWidth())
                                    dateRangeField(Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    filterDropdown(Modifier.weight(1f))
                                    dateRangeField(Modifier.weight(1f))
                                }
                            }
                        } else if (wholePeriodReport) {
                            if (compact) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    dateRangeField(Modifier.fillMaxWidth())
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_w12_b6_rpt_refresh_summary_en, Res.string.pos_w12_b6_rpt_refresh_summary_ar),
                                        glyph = Glyph.REFRESH,
                                        onClick = { applyDateRange(dateRange) },
                                        enabled = canRead,
                                        modifier = Modifier.testTag(PosTestTags.REPORTS_REFRESH_BUTTON),
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    dateRangeField(Modifier.weight(1f))
                                    PosSecondaryButton(
                                        text = posText(Res.string.pos_w12_b6_rpt_refresh_summary_en, Res.string.pos_w12_b6_rpt_refresh_summary_ar),
                                        glyph = Glyph.REFRESH,
                                        onClick = { applyDateRange(dateRange) },
                                        enabled = canRead,
                                        modifier = Modifier.testTag(PosTestTags.REPORTS_REFRESH_BUTTON),
                                    )
                                }
                            }
                        }

                        if (selectedReport) {
                            if (hasSectionDropdown) HorizontalDivider(color = Outline)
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
                                        badge = humanizeRecordStatus(language.text(doc.status), language).label,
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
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
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    }
                                }
                                IconButton(
                                    onClick = { saleLookupModalOpen = true },
                                    enabled = canRead,
                                    modifier = Modifier.touchTarget().testTag("reports-sale-manual-lookup-btn"),
                                ) {
                                    PosIcon(
                                        glyph = Glyph.INFO,
                                        description = posText(Res.string.pos_w18_rpt_sale_lookup_btn_en, Res.string.pos_w18_rpt_sale_lookup_btn_ar),
                                        tint = if (canRead) tokens.text.secondary else tokens.text.disabled,
                                        size = 18.dp,
                                    )
                                }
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

                item { PosFixedProgressSlot(visible = state.working && capabilityCurrent && !tenderModalActive) }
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

                if (!tenderModalActive) {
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
                }

                if (displayPage != null) {
                    val wholeSummary = displayPage.wholePeriodSummary
                    if (wholeSummary != null) {
                        item(key = "overview-manager-pulse") {
                            ManagerOverviewKpiStrip(summary = wholeSummary)
                        }
                        item(key = "overview-whole-period-summary") {
                            ReportWholePeriodSummaryCard(wholeSummary)
                        }
                    } else {
                        if (displayPage.documents.isEmpty()) item {
                            PosEmptyState(
                                glyph = Glyph.ORDER,
                                title = posText(Res.string.pos_reports_no_documents_in_this_authorized_page_en, Res.string.pos_reports_no_documents_in_this_authorized_page_ar),
                                subtitle = posText(Res.string.pos_w17_rpt_empty_sub_en, Res.string.pos_w17_rpt_empty_sub_ar),
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        // Retail and FOOD can genuinely share a UUID without sharing a document source.
                        val documentRows = displayPage.documents.chunked(if (wideGrid) 2 else 1)
                        items(
                            documentRows,
                            key = { row -> "${displayPage.section.name}/${row.joinToString(",") { it.id.value }}" },
                            contentType = { "report-document-row-${displayPage.section.name}" },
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
                                        ReportDocumentCard(displayPage.section, document)
                                        if (displayPage.section == LocalBranchReportSection.PAID_SALES) {
                                            PosSecondaryButton(
                                                text = posText(Res.string.pos_w17_rpt_inspect_tenders_btn_en, Res.string.pos_w17_rpt_inspect_tenders_btn_ar),
                                                onClick = {
                                                    lastPaidSalesPage = displayPage
                                                    inspectTenderModalSaleId = document.id
                                                    selectReportSale(document.id)
                                                },
                                                enabled = canRead,
                                                glyph = Glyph.WALLET,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("reports-inspect-tenders-${document.id.value}"),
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
                                posText(Res.string.pos_w17_rpt_page_count_en, Res.string.pos_w17_rpt_page_count_ar, language.digits(displayPage.documents.size.toString())),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                        }
                    }
                }

                if (!tenderModalActive && (state.branchReportQuery.after != null || displayPage?.nextAfter != null)) item {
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
                        if (!selectedReport && !wholePeriodReport && displayPage?.nextAfter != null) {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CardHeading(
                                title = posText(Res.string.pos_w17_rpt_export_title_en, Res.string.pos_w17_rpt_export_title_ar),
                                subtitle = posText(Res.string.pos_w17_rpt_export_sub_en, Res.string.pos_w17_rpt_export_sub_ar),
                                modifier = Modifier.weight(1f),
                            )
                            PosInfoDetailsButton(
                                title = posText(Res.string.pos_w18_rpt_export_info_title_en, Res.string.pos_w18_rpt_export_info_title_ar),
                                entries = emptyList(),
                                closeLabel = copy(Copy.CLOSE),
                                copyLabel = posText(Res.string.pos_w18_drawer_copy_en, Res.string.pos_w18_drawer_copy_ar),
                                copiedLabel = posText(Res.string.pos_w18_drawer_copied_en, Res.string.pos_w18_drawer_copied_ar),
                                testTag = "reports-export-policy-info-btn",
                                extraContent = {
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
                                },
                            )
                        }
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
                                enabled = canRead && filesBound && displayPage != null && !tenderModalActive,
                                glyph = Glyph.DOWNLOAD,
                                modifier = Modifier
                                    .testTag(PosTestTags.REPORTS_EXPORT_BUTTON)
                                    .spotlightAnchor(TrainingAnchorIds.REPORTS_EXPORT),
                            )
                            if (!selectedReport) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_w17_rpt_export_all_csv_btn_en, Res.string.pos_w17_rpt_export_all_csv_btn_ar),
                                    onClick = { export(LocalBranchReportExportCoverage.COMPLETE_CURRENT_SECTION_V2) },
                                    enabled = canRead && filesBound && displayPage != null && !tenderModalActive,
                                    glyph = Glyph.DOWNLOAD,
                                )
                            }
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w17_rpt_export_history_btn_en, Res.string.pos_w17_rpt_export_history_btn_ar),
                                onClick = { exportHistory(false) },
                                enabled = canRead && filesBound && !tenderModalActive,
                                glyph = Glyph.CLOCK,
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

    // 1-step Inspect Tenders modal: displays tender breakdown right over Paid Sales without jumping tabs.
    val modalSaleId = inspectTenderModalSaleId
    if (modalSaleId != null && capabilityCurrent) {
        val loadedTenderDoc = page
            ?.takeIf { it.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS && it.selectedSaleId == modalSaleId }
            ?.documents
            ?.firstOrNull()
        PosModalSheet(
            visible = true,
            onDismissRequest = ::dismissInspectTenderModal,
            title = posText(Res.string.pos_w18_rpt_inspect_tenders_modal_title_en, Res.string.pos_w18_rpt_inspect_tenders_modal_title_ar),
            subtitle = posText(Res.string.pos_w18_rpt_inspect_tenders_modal_sub_en, Res.string.pos_w18_rpt_inspect_tenders_modal_sub_ar),
            maxDialogWidth = 640.dp,
            modifier = Modifier.testTag("reports-inspect-tenders-modal"),
            footer = {
                if (filesBound && loadedTenderDoc != null) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_rpt_export_csv_btn_en, Res.string.pos_w17_rpt_export_csv_btn_ar),
                        glyph = Glyph.DOWNLOAD,
                        enabled = canRead,
                        onClick = { export(null) },
                    )
                }
                PosPrimaryButton(
                    text = copy(Copy.CLOSE),
                    onClick = ::dismissInspectTenderModal,
                )
            },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (exporting) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) {
                        PosFixedProgressSlot(visible = true)
                        Text(
                            reportExportProgress(state.branchReportExport.progress),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                        PosSecondaryButton(
                            text = posText(Res.string.pos_reports_stop_waiting_keep_recovery_evidence_en, Res.string.pos_reports_stop_waiting_keep_recovery_evidence_ar),
                            onClick = cancelExport,
                            glyph = Glyph.CLOSE,
                        )
                    }
                }
                state.branchReportExport.result?.let { result ->
                    ReportExportResult(result, canRead && filesBound, recoverExport)
                }
                when {
                    loadedTenderDoc != null -> {
                        ReportDocumentCard(LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS, loadedTenderDoc)
                    }
                    problem != null -> {
                        Notice(
                            localReadProblem(problem, remoteMasterClient),
                            caution = true,
                            code = "POS-RPT-013",
                            screen = "branch.report.screen",
                        )
                        if (problem != LocalServiceProblem.REPORT_RESTART_REQUIRED) {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_reports_retry_this_page_en, Res.string.pos_reports_retry_this_page_ar),
                                onClick = retry,
                                enabled = canRead,
                                glyph = Glyph.REFRESH,
                            )
                        }
                    }
                    else -> {
                        PosSkeletonCardList(rows = 2)
                    }
                }
            }
        }
    }

    // Support-only sale reference code lookup modal (keeps raw ID input off the main report form).
    if (saleLookupModalOpen) {
        PosModalSheet(
            visible = true,
            onDismissRequest = { saleLookupModalOpen = false },
            title = posText(Res.string.pos_w18_rpt_sale_lookup_modal_title_en, Res.string.pos_w18_rpt_sale_lookup_modal_title_ar),
            subtitle = posText(Res.string.pos_w18_rpt_sale_lookup_modal_sub_en, Res.string.pos_w18_rpt_sale_lookup_modal_sub_ar),
            maxDialogWidth = 480.dp,
            footer = {
                TextButton(onClick = { saleLookupModalOpen = false }, modifier = Modifier.touchTarget()) {
                    Text(copy(Copy.CLOSE), color = Muted)
                }
                PosPrimaryButton(
                    text = posText(Res.string.pos_reports_read_selected_paid_sale_en, Res.string.pos_reports_read_selected_paid_sale_ar),
                    glyph = Glyph.SEARCH,
                    enabled = canRead && enteredSaleId != null,
                    onClick = {
                        enteredSaleId?.let { id ->
                            saleLookupModalOpen = false
                            selectReportSale(id)
                        }
                    },
                )
            },
        ) {
            OutlinedTextField(
                value = saleIdInput,
                onValueChange = { if (it.length <= 36) saleIdInput = it },
                enabled = canRead,
                singleLine = true,
                isError = saleIdInput.isNotEmpty() && enteredSaleId == null,
                shape = RoundedCornerShape(12.dp),
                label = { Text(posText(Res.string.pos_w18_rpt_sale_id_field_en, Res.string.pos_w18_rpt_sale_id_field_ar)) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
