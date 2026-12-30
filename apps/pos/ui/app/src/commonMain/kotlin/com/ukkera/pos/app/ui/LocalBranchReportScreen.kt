package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalBranchReportExportCoverage
import com.ukkera.pos.app.LocalBranchReportExportHistory
import com.ukkera.pos.app.LocalBranchReportSection
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkBusy
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import com.ukkera.pos.app.resources.*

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
) {
    val language = LocalAppLanguage.current
    val selectedReport = state.branchReportQuery.section == LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS
    val wholePeriodReport = state.branchReportQuery.section == LocalBranchReportSection.WHOLE_PERIOD_SUMMARY
    var saleIdInput by remember(state.branchReportQuery.section, state.branchReportQuery.selectedSaleId) {
        mutableStateOf(state.branchReportQuery.selectedSaleId?.value.orEmpty())
    }
    var periodFromInput by remember(state.branchReportQuery.section, state.branchReportQuery.periodFromInclusive) {
        mutableStateOf(state.branchReportQuery.periodFromInclusive?.canonicalString().orEmpty())
    }
    var periodThroughInput by remember(state.branchReportQuery.section, state.branchReportQuery.periodThroughExclusive) {
        mutableStateOf(state.branchReportQuery.periodThroughExclusive?.canonicalString().orEmpty())
    }
    var selectedPreset by remember(state.branchReportQuery.section) {
        mutableStateOf<ReportPeriodPreset?>(
            if (state.branchReportQuery.periodFromInclusive == null && state.branchReportQuery.periodThroughExclusive == null) {
                ReportPeriodPreset.ALL_TIME
            } else {
                null
            },
        )
    }
    val enteredSaleId = runCatching { DomainId(saleIdInput) }.getOrNull()
    val parsedFrom = if (periodFromInput.isBlank()) null else runCatching { UtcInstant.parseCanonical(periodFromInput.trim()) }.getOrNull()
    val parsedThrough = if (periodThroughInput.isBlank()) null else runCatching { UtcInstant.parseCanonical(periodThroughInput.trim()) }.getOrNull()
    val periodFromError = periodFromInput.isNotBlank() && parsedFrom == null
    val periodThroughError = periodThroughInput.isNotBlank() && parsedThrough == null
    val periodRangeError = parsedFrom != null && parsedThrough != null && parsedFrom >= parsedThrough
    val periodInputValid = !periodFromError && !periodThroughError && !periodRangeError
    val exporting = state.busy in setOf(LocalWorkBusy.REPORT_EXPORT, LocalWorkBusy.REPORT_EXPORT_LOOKUP)
    // A known-invalid session/connection cannot retain even a previously authorized page.
    val page = state.page?.branchReport?.takeIf {
        capabilityCurrent && (!state.working || exporting) && state.readProblem == null &&
            it.section == state.branchReportQuery.section && it.after == state.branchReportQuery.after &&
            it.selectedSaleId == state.branchReportQuery.selectedSaleId &&
            (!wholePeriodReport || (it.wholePeriodSummary?.periodFromInclusive == state.branchReportQuery.periodFromInclusive &&
                it.wholePeriodSummary?.periodThroughExclusive == state.branchReportQuery.periodThroughExclusive))
    }
    var showAllReportSections by remember { mutableStateOf(false) }
    val primaryBaseSections = remember {
        listOf(
            LocalBranchReportSection.WHOLE_PERIOD_SUMMARY,
            LocalBranchReportSection.CASH_SESSIONS,
            LocalBranchReportSection.COLLECTIONS,
            LocalBranchReportSection.PAID_SALES,
        )
    }
    val currentSection = state.branchReportQuery.section
    val primarySections = remember(currentSection) {
        if (currentSection in primaryBaseSections) {
            primaryBaseSections
        } else {
            primaryBaseSections + currentSection
        }
    }
    val secondarySections = remember(primarySections) {
        LocalBranchReportSection.entries.filter { it !in primarySections }
    }
    val canRead = capabilityCurrent && !state.working
    val problem = state.readProblem ?: if (!capabilityCurrent) LocalServiceProblem.SESSION_ENDED else null

    BoxWithConstraints(Modifier.fillMaxSize().testTag(PosTestTags.REPORTS_SCREEN), contentAlignment = Alignment.TopCenter) {
        val compact = maxWidth < 600.dp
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
                if (dashboardContext != null && capabilityCurrent) {
                    item(key = "manager-dashboard-overview") {
                        LocalManagerDashboardCard(
                            context = dashboardContext,
                            summary = page?.wholePeriodSummary,
                            capabilityCurrent = capabilityCurrent,
                        )
                    }
                    if (page != null && problem == null) return@LazyColumn
                }

                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionHeading(
                            title = if (dashboardContext != null) {
                                posText(Res.string.pos_dashboard_reports_detail_en, Res.string.pos_dashboard_reports_detail_ar)
                            } else if (!showSections) {
                                reportSectionTitle(currentSection)
                            } else {
                                posText(Res.string.pos_reports_branch_reports_totals_en, Res.string.pos_reports_branch_reports_totals_ar)
                            },
                            subtitle = posText(Res.string.pos_reports_live_branch_sales_cash_custody_retur_en, Res.string.pos_reports_live_branch_sales_cash_custody_retur_ar),
                        )
                        LiveSyncStatusPill(
                            readProblem = problem,
                            sessionProblem = sessionProblem,
                            working = state.working,
                            onlineText = posText(Res.string.pos_reports_local_live_data_en, Res.string.pos_reports_local_live_data_ar),
                            wasOffline = state.reconnectingFromOffline,
                        )
                    }
                }

                if (showSections || wholePeriodReport || selectedReport) item {
                    PosCard(padding = PaddingValues(14.dp)) {
                        if (showSections) FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            primarySections.forEach { section ->
                                PosChip(
                                    selected = currentSection == section,
                                    enabled = canRead,
                                    onClick = { selectSection(section) },
                                    label = reportSectionTitle(section),
                                )
                            }
                            if (secondarySections.isNotEmpty()) {
                                PosChip(
                                    selected = false,
                                    onClick = { showAllReportSections = !showAllReportSections },
                                    leadingGlyph = if (showAllReportSections) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                                    label = if (showAllReportSections) {
                                        posText(Res.string.pos_reports_fewer_reports_en, Res.string.pos_reports_fewer_reports_ar)
                                    } else {
                                        posText(Res.string.pos_reports_more_reports_en, Res.string.pos_reports_more_reports_ar, secondarySections.size, language.digits(secondarySections.size.toString()))
                                    },
                                )
                            }
                        }
                        if (showSections && showAllReportSections && secondarySections.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                secondarySections.forEach { section ->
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
                            if (showSections) HorizontalDivider(color = Outline)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    ReportPeriodPreset.ALL_TIME to posLocalText(Res.string.pos_reports_all_time_en, Res.string.pos_reports_all_time_ar),
                                    ReportPeriodPreset.TODAY_UTC to posLocalText(Res.string.pos_reports_today_utc_en, Res.string.pos_reports_today_utc_ar),
                                    ReportPeriodPreset.LAST_7_DAYS to posLocalText(Res.string.pos_reports_last_7_days_en, Res.string.pos_reports_last_7_days_ar),
                                    ReportPeriodPreset.LAST_30_DAYS to posLocalText(Res.string.pos_reports_last_30_days_en, Res.string.pos_reports_last_30_days_ar),
                                ).forEach { (preset, label) ->
                                    PosChip(
                                        selected = selectedPreset == preset,
                                        enabled = canRead,
                                        onClick = {
                                            selectedPreset = preset
                                            val (from, through) = buildReportPeriodPresetBounds(preset)
                                            periodFromInput = from?.canonicalString().orEmpty()
                                            periodThroughInput = through?.canonicalString().orEmpty()
                                            selectReportPeriod(from, through)
                                        },
                                        label = language.text(label),
                                    )
                                }
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_reports_read_whole_period_summary_en, Res.string.pos_reports_read_whole_period_summary_ar),
                                    glyph = Glyph.CHART,
                                    onClick = { if (periodInputValid) selectReportPeriod(parsedFrom, parsedThrough) },
                                    enabled = canRead && periodInputValid,
                                    modifier = Modifier.testTag(PosTestTags.REPORTS_REFRESH_BUTTON),
                                )
                            }
                        }

                        if (selectedReport) {
                            if (showSections) HorizontalDivider(color = Outline)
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
                            OutlinedButton(
                                onClick = cancelExport,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posText(Res.string.pos_reports_stop_waiting_keep_recovery_evidence_en, Res.string.pos_reports_stop_waiting_keep_recovery_evidence_ar))
                            }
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
                                OutlinedButton(
                                    onClick = retry,
                                    enabled = canRead,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(posText(Res.string.pos_reports_retry_this_page_en, Res.string.pos_reports_retry_this_page_ar))
                                }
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
                                subtitle = posText(Res.string.pos_reports_this_does_not_mean_a_zero_balance_or_en, Res.string.pos_reports_this_does_not_mean_a_zero_balance_or_ar),
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        // Retail and FOOD can genuinely share a UUID without sharing a document source.
                        items(
                            page.documents,
                            key = { "${page.section.name}/${it.id.value}" },
                            contentType = { "report-document-${page.section.name}" },
                        ) { document ->
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReportDocumentCard(page.section, document)
                                if (page.section == LocalBranchReportSection.PAID_SALES) {
                                    OutlinedButton(
                                        onClick = {
                                            selectSection(LocalBranchReportSection.RETAIL_TENDER_BREAKDOWNS)
                                            selectReportSale(document.id)
                                        },
                                        enabled = canRead,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_reports_inspect_tender_breakdown_for_this_sa_en, Res.string.pos_reports_inspect_tender_breakdown_for_this_sa_ar))
                                    }
                                }
                            }
                        }
                        item {
                            Text(
                                posText(Res.string.pos_reports_documents_on_this_page_use_whole_per_en, Res.string.pos_reports_documents_on_this_page_use_whole_per_ar, language.digits(page.documents.size.toString())),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                        }
                    }
                }

                if (wholePeriodReport) {
                    item {
                        ExpandableDetailsSection(
                            title = posText(Res.string.pos_reports_custom_utc_date_range_en, Res.string.pos_reports_custom_utc_date_range_ar),
                            subtitle = posText(Res.string.pos_reports_filter_totals_by_custom_utc_start_an_en, Res.string.pos_reports_filter_totals_by_custom_utc_start_an_ar),
                            initiallyExpanded = false,
                        ) {
                            OutlinedTextField(
                                value = periodFromInput,
                                onValueChange = {
                                    if (it.length <= 64) {
                                        periodFromInput = it
                                        selectedPreset = null
                                    }
                                },
                                enabled = canRead,
                                singleLine = true,
                                isError = periodFromError || periodRangeError,
                                label = { Text(posText(Res.string.pos_reports_start_date_time_utc_optional_en, Res.string.pos_reports_start_date_time_utc_optional_ar)) },
                                supportingText = { Text(posText(Res.string.pos_reports_example_2026_10_23t00_00_00z_leave_b_en, Res.string.pos_reports_example_2026_10_23t00_00_00z_leave_b_ar)) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = periodThroughInput,
                                onValueChange = {
                                    if (it.length <= 64) {
                                        periodThroughInput = it
                                        selectedPreset = null
                                    }
                                },
                                enabled = canRead,
                                singleLine = true,
                                isError = periodThroughError || periodRangeError,
                                label = { Text(posText(Res.string.pos_reports_end_date_time_utc_optional_en, Res.string.pos_reports_end_date_time_utc_optional_ar)) },
                                supportingText = { Text(posText(Res.string.pos_reports_example_2026_10_24t00_00_00z_must_be_en, Res.string.pos_reports_example_2026_10_24t00_00_00z_must_be_ar)) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PosPrimaryButton(
                                    text = posText(Res.string.pos_reports_apply_custom_range_en, Res.string.pos_reports_apply_custom_range_ar),
                                    glyph = Glyph.CHART,
                                    onClick = { if (periodInputValid) selectReportPeriod(parsedFrom, parsedThrough) },
                                    enabled = canRead && periodInputValid,
                                )
                                OutlinedButton(
                                    onClick = {
                                        selectedPreset = ReportPeriodPreset.ALL_TIME
                                        periodFromInput = ""
                                        periodThroughInput = ""
                                        selectReportPeriod(null, null)
                                    },
                                    enabled = canRead,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(posText(Res.string.pos_reports_full_branch_history_clear_dates_en, Res.string.pos_reports_full_branch_history_clear_dates_ar))
                                }
                            }
                        }
                    }
                }

                item {
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_reports_report_audit_details_en, Res.string.pos_reports_report_audit_details_ar),
                        subtitle = if (page != null) {
                            val revDisplay = language.digits(page.branchRevision.value.toString())
                            posText(Res.string.pos_reports_rev_freshness_provenance_and_section_en, Res.string.pos_reports_rev_freshness_provenance_and_section_ar, revDisplay, BilingualRtlFormatting.isolateCode(revDisplay))
                        } else {
                            posText(Res.string.pos_reports_local_freshness_standby_central_stat_en, Res.string.pos_reports_local_freshness_standby_central_stat_ar)
                        },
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
                            OutlinedButton(
                                onClick = restart,
                                enabled = canRead && (!selectedReport || state.branchReportQuery.selectedSaleId != null),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posText(Res.string.pos_reports_restart_at_first_page_en, Res.string.pos_reports_restart_at_first_page_ar))
                            }
                        }
                        if (!selectedReport && !wholePeriodReport && page?.nextAfter != null) {
                            OutlinedButton(
                                onClick = next,
                                enabled = canRead,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posText(Res.string.pos_reports_next_page_same_read_revision_en, Res.string.pos_reports_next_page_same_read_revision_ar))
                            }
                        }
                    }
                }

                if (!wholePeriodReport) item {
                    PosCard {
                        CardHeading(
                            title = posText(Res.string.pos_reports_local_csv_file_delivery_en, Res.string.pos_reports_local_csv_file_delivery_ar),
                            subtitle = if (selectedReport) {
                                posText(Res.string.pos_reports_freshly_exports_this_selected_paid_s_en, Res.string.pos_reports_freshly_exports_this_selected_paid_s_ar)
                            } else {
                                posText(Res.string.pos_reports_freshly_exports_this_page_or_the_bou_en, Res.string.pos_reports_freshly_exports_this_page_or_the_bou_ar)
                            },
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
                            Button(
                                onClick = { export(null) },
                                enabled = canRead && filesBound && page != null,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget().testTag(PosTestTags.REPORTS_EXPORT_BUTTON),
                            ) {
                                Text(
                                    if (selectedReport) {
                                        posText(Res.string.pos_reports_choose_local_destination_export_sele_en, Res.string.pos_reports_choose_local_destination_export_sele_ar)
                                    } else {
                                        posText(Res.string.pos_reports_choose_local_destination_export_a_fr_en, Res.string.pos_reports_choose_local_destination_export_a_fr_ar)
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!selectedReport) {
                                OutlinedButton(
                                    onClick = { export(LocalBranchReportExportCoverage.COMPLETE_CURRENT_SECTION_V2) },
                                    enabled = canRead && filesBound && page != null,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(posText(Res.string.pos_reports_choose_local_destination_export_comp_en, Res.string.pos_reports_choose_local_destination_export_comp_ar))
                                }
                            }
                            OutlinedButton(
                                onClick = { exportHistory(false) },
                                enabled = canRead && filesBound,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posText(Res.string.pos_reports_review_original_local_export_receipt_en, Res.string.pos_reports_review_original_local_export_receipt_ar))
                            }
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
                                    title = posText(Res.string.pos_reports_original_export_receipt_page_not_a_n_en, Res.string.pos_reports_original_export_receipt_page_not_a_n_ar),
                                )
                                if (history.records.isEmpty()) {
                                    PosEmptyState(
                                        glyph = Glyph.ORDER,
                                        title = posText(Res.string.pos_reports_no_receipts_on_this_authorized_local_en, Res.string.pos_reports_no_receipts_on_this_authorized_local_ar),
                                        subtitle = posText(Res.string.pos_reports_this_does_not_prove_that_no_file_has_en, Res.string.pos_reports_this_does_not_prove_that_no_file_has_ar),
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
                                OutlinedButton(
                                    onClick = { exportHistory(true) },
                                    enabled = canRead && filesBound,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(posText(Res.string.pos_reports_next_receipt_page_en, Res.string.pos_reports_next_receipt_page_ar))
                                }
                            }
                        }
                        null -> Unit
                    }
                }
            }
        }
    }
}
