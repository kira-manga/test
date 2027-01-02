package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalReferenceChoice
import com.ukkera.pos.app.LocalReferenceQuery
import com.ukkera.pos.app.LocalReferenceResult
import com.ukkera.pos.app.LocalReferenceSource
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSetupCatalogRow
import com.ukkera.pos.app.LocalSetupCheckpointView
import com.ukkera.pos.app.LocalSetupClosureAvailability
import com.ukkera.pos.app.LocalSetupClosureController
import com.ukkera.pos.app.LocalSetupClosureState
import com.ukkera.pos.app.LocalSetupConfigurationInput
import com.ukkera.pos.app.LocalSetupMutationResult
import com.ukkera.pos.app.LocalSetupOpeningFloatRow
import com.ukkera.pos.app.LocalSetupOpeningStockRow
import com.ukkera.pos.app.LocalSetupOperationKind
import com.ukkera.pos.app.LocalSetupPrerequisiteKind
import com.ukkera.pos.app.LocalSetupResultView
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

private data class CommonTimeZoneOption(
    val zoneId: String,
    val offset: String,
    val cityEn: String,
    val cityAr: String,
) {
    fun displayLabel(language: AppLanguage): String =
        if (language == AppLanguage.ARABIC) "$cityAr ($offset)" else "$cityEn ($offset)"
}

private val COMMON_IANA_TIMEZONES: List<CommonTimeZoneOption> = listOf(
    CommonTimeZoneOption("Africa/Cairo", "UTC+02:00", "Cairo", "القاهرة"),
    CommonTimeZoneOption("Asia/Riyadh", "UTC+03:00", "Riyadh", "الرياض"),
    CommonTimeZoneOption("Asia/Dubai", "UTC+04:00", "Dubai", "دبي"),
    CommonTimeZoneOption("Asia/Kuwait", "UTC+03:00", "Kuwait", "الكويت"),
    CommonTimeZoneOption("Asia/Qatar", "UTC+03:00", "Doha", "الدوحة"),
    CommonTimeZoneOption("Asia/Bahrain", "UTC+03:00", "Manama", "المنامة"),
    CommonTimeZoneOption("Asia/Muscat", "UTC+04:00", "Muscat", "مسقط"),
    CommonTimeZoneOption("Asia/Amman", "UTC+03:00", "Amman", "عمّان"),
    CommonTimeZoneOption("Asia/Beirut", "UTC+02:00", "Beirut", "بيروت"),
    CommonTimeZoneOption("Asia/Baghdad", "UTC+03:00", "Baghdad", "بغداد"),
    CommonTimeZoneOption("Africa/Casablanca", "UTC+01:00", "Casablanca", "الدار البيضاء"),
    CommonTimeZoneOption("Africa/Tunis", "UTC+01:00", "Tunis", "تونس"),
    CommonTimeZoneOption("Africa/Algiers", "UTC+01:00", "Algiers", "الجزائر"),
    CommonTimeZoneOption("Africa/Tripoli", "UTC+02:00", "Tripoli", "طرابلس"),
    CommonTimeZoneOption("Africa/Khartoum", "UTC+02:00", "Khartoum", "الخرطوم"),
    CommonTimeZoneOption("Europe/London", "UTC+00:00", "London", "لندن"),
    CommonTimeZoneOption("Europe/Paris", "UTC+01:00", "Paris", "باريس"),
    CommonTimeZoneOption("Europe/Berlin", "UTC+01:00", "Berlin", "برلين"),
    CommonTimeZoneOption("Europe/Istanbul", "UTC+03:00", "Istanbul", "إسطنبول"),
    CommonTimeZoneOption("America/New_York", "UTC-05:00", "New York", "نيويورك"),
    CommonTimeZoneOption("America/Chicago", "UTC-06:00", "Chicago", "شيكاغو"),
    CommonTimeZoneOption("America/Los_Angeles", "UTC-08:00", "Los Angeles", "لوس أنجلوس"),
    CommonTimeZoneOption("Asia/Singapore", "UTC+08:00", "Singapore", "سنغافورة"),
    CommonTimeZoneOption("UTC", "UTC+00:00", "Coordinated Universal Time", "التوقيت العالمي المنسّق"),
)

private fun formatTimeZoneDisplay(zoneId: String, language: AppLanguage): String {
    val matched = COMMON_IANA_TIMEZONES.firstOrNull { it.zoneId == zoneId }
        ?: return zoneId.substringAfterLast('/').replace('_', ' ')
    return matched.displayLabel(language)
}

internal fun shouldShowSetupClosureInitialSkeleton(
    initialLoaded: Boolean,
    state: LocalSetupClosureState,
    isSubRoute: Boolean,
): Boolean {
    if (initialLoaded) return false
    if (state.availability != LocalSetupClosureAvailability.AVAILABLE) return false
    if (state.resultProblem != null ||
        state.checkpointProblem != null ||
        state.pendingProblem != null ||
        state.lastProblem != null
    ) return false
    val resolved = if (isSubRoute) {
        state.checkpointsLoaded || state.checkpoints != null
    } else {
        state.result != null || state.pending.isNotEmpty()
    }
    return !resolved
}

private enum class SetupChecklistSheet {
    CONFIGURATION,
    CATALOG_IMPORT,
    OPENING,
}

@Composable
private fun SetupInfoDetailsButton(
    title: String,
    entries: List<PosTechnicalDetailEntry>,
    subtitle: String? = null,
) {
    PosInfoDetailsButton(
        title = title,
        subtitle = subtitle,
        entries = entries,
        closeLabel = posText(Res.string.pos_w18_stp_details_close_en, Res.string.pos_w18_stp_details_close_ar),
        copyLabel = posText(Res.string.pos_w18_stp_details_copy_en, Res.string.pos_w18_stp_details_copy_ar),
        copiedLabel = posText(Res.string.pos_w18_stp_details_copied_en, Res.string.pos_w18_stp_details_copied_ar),
    )
}

/**
 * Embeddable flat Go-Live checklist cards for Settings -> Go-Live tab.
 * Eliminates the 3-hop `Settings -> Advanced -> SetupClosure -> Sub-screen` chain by offering
 * direct 1-click completion (Start Fresh / Start at Zero) and 1-step [PosModalSheet]s inline.
 */
@Composable
internal fun LocalGoLiveChecklistCards(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    model: EntryViewModel,
    modifier: Modifier = Modifier,
    onOpenFullSetupClosure: (() -> Unit)? = null,
) {
    val active = runtime.navigator.isActiveEntry(token)
    if (!active) return
    val presentation by runtime.presentation.collectAsState()
    val controller = model.setupClosure(runtime, token, presentation.localAttachment)
    if (controller == null) {
        if (runtime.localSessionFor(token) == null || presentation.localAttachment == null) return
        Notice(
            posText(Res.string.pos_setup_the_current_authenticated_local_sess_en, Res.string.pos_setup_the_current_authenticated_local_sess_ar),
            caution = true,
            code = "POS-SET-058",
            screen = "setup.closure",
        )
        return
    }
    val state by controller.state.collectAsState()
    var sawBusy by remember(controller) { mutableStateOf(false) }
    var initialLoaded by remember(controller) { mutableStateOf(false) }
    LaunchedEffect(state.busy) {
        if (state.busy) sawBusy = true
        else if (sawBusy) initialLoaded = true
    }
    LaunchedEffect(controller, presentation.localAttachment, active) {
        if (active) controller.activate(token, checkpointsOnly = false)
    }
    DisposableEffect(controller, active) {
        if (!active) controller.deactivate()
        onDispose { if (!runtime.navigator.isActiveEntry(token)) controller.deactivate() }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PosFixedProgressSlot(visible = state.busy)
        if (shouldShowSetupClosureInitialSkeleton(initialLoaded, state, isSubRoute = false)) {
            PosSkeletonCardList(rows = 3)
            return
        }
        if (state.availability != LocalSetupClosureAvailability.AVAILABLE) {
            Notice(
                availabilityText(state.availability),
                caution = true,
                code = "POS-SET-059",
                screen = "setup.closure",
            )
            return
        }
        state.resultProblem?.let { resultProblem ->
            Notice(
                posText(Res.string.pos_setup_no_saved_setup_result_was_disclosed_en, Res.string.pos_setup_no_saved_setup_result_was_disclosed_ar, localProblem(resultProblem)),
                caution = true,
                code = "POS-SET-056",
                screen = "setup.closure",
            )
        }
        SetupChecklistSection(
            runtime = runtime,
            state = state,
            controller = controller,
            token = token,
            embedMode = true,
        )
        GoLiveActionCard(state = state, controller = controller, token = token)
        if (onOpenFullSetupClosure != null) {
            PosSecondaryButton(
                text = posText(Res.string.pos_w18_stp_open_full_closure_btn_en, Res.string.pos_w18_stp_open_full_closure_btn_ar),
                onClick = onOpenFullSetupClosure,
                enabled = !state.busy,
                glyph = Glyph.CHEVRON_RIGHT,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        state.lastRecorded?.let { RecordedNotice(it) }
        state.lastMessage?.let { Notice(LocalAppLanguage.current.text(it), info = true, screen = "setup.closure") }
        state.lastProblem?.let { Notice(localProblem(it), caution = true, screen = "setup.closure", code = "POS-SET-060") }
    }
}

/**
 * Explicit installed setup closure. Read values come only from protected production reads;
 * entered configuration/manifests are operator input, never pre-filled samples or readiness.
 */
@Composable
internal fun LocalSetupClosureScreen(
    runtime: UkkeraRuntime,
    token: NavigationToken,
    model: EntryViewModel,
    route: AppRoute = AppRoute.SetupClosure,
) {
    val active = runtime.navigator.isActiveEntry(token)
    if (!active) return
    val presentation by runtime.presentation.collectAsState()
    val controller = model.setupClosure(runtime, token, presentation.localAttachment)
    if (controller == null) {
        // Avoid flashing POS-SET-055 during transient sign-out/lock/re-attach frames when no
        // attached session is currently active for this destination.
        if (runtime.localSessionFor(token) == null || presentation.localAttachment == null) return
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeading(posText(Res.string.pos_setup_installed_setup_closure_en, Res.string.pos_setup_installed_setup_closure_ar))
            Notice(
                posText(Res.string.pos_setup_the_current_authenticated_local_sess_en, Res.string.pos_setup_the_current_authenticated_local_sess_ar),
                caution = true,
                code = "POS-SET-055",
                screen = "setup.closure",
            )
        }
        return
    }
    val state by controller.state.collectAsState()
    val isSubRoute = route != AppRoute.SetupClosure
    var sawBusy by remember(controller, isSubRoute) { mutableStateOf(false) }
    var initialLoaded by remember(controller, isSubRoute) { mutableStateOf(false) }
    LaunchedEffect(state.busy) {
        if (state.busy) sawBusy = true
        else if (sawBusy) initialLoaded = true
    }
    LaunchedEffect(controller, presentation.localAttachment, active) {
        if (active) controller.activate(token, checkpointsOnly = isSubRoute)
    }
    DisposableEffect(controller, active) {
        if (!active) controller.deactivate()
        onDispose { if (!runtime.navigator.isActiveEntry(token)) controller.deactivate() }
    }

    Column(Modifier.fillMaxSize().testTag(PosTestTags.SETUP_CLOSURE_SCREEN)) {
        if (isSubRoute) {
            PosFixedProgressSlot(visible = state.busy)
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            PosContentTransition(targetState = shouldShowSetupClosureInitialSkeleton(initialLoaded, state, isSubRoute)) { loading ->
                if (loading) {
                    PosSkeletonCardList(rows = 4, modifier = Modifier.padding(20.dp))
                    return@PosContentTransition
                }
                LazyColumn(
                    Modifier.widthIn(max = 1100.dp).fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (!isSubRoute) {
                        item { MainHeader(state, controller, token) }
                    } else {
                        item(key = "setup-closure-subroute-actions") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PosSecondaryButton(
                                    text = posText(Res.string.pos_setup_reload_checkpoints_and_saved_rows_en, Res.string.pos_setup_reload_checkpoints_and_saved_rows_ar),
                                    onClick = { controller.loadCheckpoints(token) },
                                    enabled = !state.busy,
                                    glyph = Glyph.REFRESH,
                                    modifier = Modifier.testTag(PosTestTags.SETUP_CLOSURE_REFRESH_BUTTON),
                                )
                            }
                        }
                    }
                    if (state.availability != LocalSetupClosureAvailability.AVAILABLE) item {
                        Notice(
                            availabilityText(state.availability),
                            caution = true,
                            code = "POS-SET-054",
                            screen = "setup.closure",
                        )
                    }
                    if (!isSubRoute) {
                        item { SetupChecklistSection(runtime, state, controller, token) }
                        item { ResultSection(state, controller, token) }
                        item { PendingSection(state, controller, token) }
                    } else {
                        if (state.checkpointsLoaded) {
                            val checkpoints = state.checkpoints
                            if (state.checkpointProblem != null) item {
                                val problem = localProblem(state.checkpointProblem!!)
                                Notice(
                                    posText(Res.string.pos_setup_detailed_checkpoints_were_not_disclo_en, Res.string.pos_setup_detailed_checkpoints_were_not_disclo_ar, problem),
                                    caution = true,
                                    code = "POS-SET-053",
                                    screen = "setup.closure",
                                )
                            }
                            if (checkpoints != null) {
                                when (route) {
                                    AppRoute.SetupConfiguration -> item { ConfigurationSection(runtime, checkpoints, state, controller, token) }
                                    AppRoute.SetupCatalogImport -> item { CatalogImportSection(runtime, checkpoints, state, controller, token) }
                                    AppRoute.SetupOpening -> item { OpeningSection(runtime, checkpoints, state, controller, token) }
                                    else -> Unit
                                }
                            } else if (state.checkpointProblem == null) item {
                                Notice(posText(Res.string.pos_setup_no_configuration_catalog_import_or_o_en, Res.string.pos_setup_no_configuration_catalog_import_or_o_ar), info = true)
                            }
                        }
                    }
                    item { state.lastRecorded?.let { RecordedNotice(it) } }
                    item {
                        state.lastMessage?.let { Notice(LocalAppLanguage.current.text(it), info = true, screen = "setup.closure") }
                        state.lastProblem?.let { Notice(localProblem(it), caution = true, screen = "setup.closure", code = "POS-SET-052") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainHeader(state: LocalSetupClosureState, controller: LocalSetupClosureController, token: NavigationToken) {
    SectionHeading(
        posText(Res.string.pos_setup_installed_setup_acknowledgement_chec_en, Res.string.pos_setup_installed_setup_acknowledgement_chec_ar),
        posText(Res.string.pos_setup_separate_protected_reads_and_actions_en, Res.string.pos_setup_separate_protected_reads_and_actions_ar),
    )
    PosFixedProgressSlot(visible = state.busy)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PosSecondaryButton(
            text = posText(Res.string.pos_setup_reload_protected_reads_en, Res.string.pos_setup_reload_protected_reads_ar),
            onClick = { controller.refresh(token) },
            enabled = !state.busy,
            glyph = Glyph.REFRESH,
            modifier = Modifier.testTag(PosTestTags.SETUP_CLOSURE_REFRESH_BUTTON),
        )
    }
}

/** Unified interactive Setup Checklist combining step status pills with 1-click completion and 1-step modals. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupChecklistSection(
    runtime: UkkeraRuntime,
    state: LocalSetupClosureState,
    controller: LocalSetupClosureController,
    token: NavigationToken,
    embedMode: Boolean = false,
) {
    val prerequisitesByKind = remember(state.result) {
        state.result?.prerequisites?.associateBy { it.kind }.orEmpty()
    }
    var activeSheet by remember(controller) { mutableStateOf<SetupChecklistSheet?>(null) }
    LaunchedEffect(activeSheet, state.checkpointsLoaded, state.busy) {
        if (activeSheet != null && !state.checkpointsLoaded && !state.busy) {
            controller.loadCheckpoints(token)
        }
    }

    PosCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = if (embedMode) {
                    posText(Res.string.pos_w18_stp_golive_checklist_title_en, Res.string.pos_w18_stp_golive_checklist_title_ar)
                } else {
                    posText(Res.string.pos_w12_b6_adm_setup_checklist_title_en, Res.string.pos_w12_b6_adm_setup_checklist_title_ar)
                },
                subtitle = if (embedMode) {
                    posText(Res.string.pos_w18_stp_golive_checklist_sub_en, Res.string.pos_w18_stp_golive_checklist_sub_ar)
                } else {
                    posText(Res.string.pos_w12_b6_adm_setup_checklist_sub_en, Res.string.pos_w12_b6_adm_setup_checklist_sub_ar)
                },
                modifier = Modifier.weight(1f),
            )
            if (embedMode) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_reload_protected_reads_en, Res.string.pos_setup_reload_protected_reads_ar),
                    onClick = { controller.refresh(token) },
                    enabled = !state.busy,
                    glyph = Glyph.REFRESH,
                )
            }
        }
        val nativePrereq = prerequisitesByKind[LocalSetupPrerequisiteKind.NATIVE_INSTALLATION_SETTLEMENT]
        if (nativePrereq != null) {
            SetupChecklistRow(
                title = prerequisiteName(LocalSetupPrerequisiteKind.NATIVE_INSTALLATION_SETTLEMENT),
                subtitle = sanitizeDisplayTitle(nativePrereq.binding, "").takeIf { it.isNotBlank() },
                settled = nativePrereq.settled,
                onClick = null,
            )
        }
        val configPrereq = prerequisitesByKind[LocalSetupPrerequisiteKind.REQUIRED_CONFIGURATION]
        val configSettled = configPrereq?.settled == true || state.checkpoints?.configuration != null
        SetupChecklistRow(
            title = posText(Res.string.pos_workflow_setup_tab_config_en, Res.string.pos_workflow_setup_tab_config_ar),
            subtitle = configPrereq?.binding?.let { sanitizeDisplayTitle(it, "").takeIf { clean -> clean.isNotBlank() } },
            settled = configPrereq?.settled ?: state.checkpoints?.configuration?.let { true },
            onClick = { activeSheet = SetupChecklistSheet.CONFIGURATION },
            trailingActions = {
                PosSecondaryButton(
                    text = if (configSettled) {
                        posText(Res.string.pos_w18_stp_view_details_btn_en, Res.string.pos_w18_stp_view_details_btn_ar)
                    } else {
                        posText(Res.string.pos_w18_stp_configure_btn_en, Res.string.pos_w18_stp_configure_btn_ar)
                    },
                    onClick = { activeSheet = SetupChecklistSheet.CONFIGURATION },
                    enabled = !state.busy,
                )
            },
        )
        val importPrereq = prerequisitesByKind[LocalSetupPrerequisiteKind.CATALOG_IMPORT_SETTLEMENT]
        val importSettled = importPrereq?.settled == true || state.checkpoints?.catalogImport != null
        SetupChecklistRow(
            title = posText(Res.string.pos_workflow_setup_tab_import_en, Res.string.pos_workflow_setup_tab_import_ar),
            subtitle = importPrereq?.binding?.let { sanitizeDisplayTitle(it, "").takeIf { clean -> clean.isNotBlank() } },
            settled = importPrereq?.settled ?: state.checkpoints?.catalogImport?.let { true },
            onClick = { activeSheet = SetupChecklistSheet.CATALOG_IMPORT },
            trailingActions = {
                if (!importSettled) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w18_stp_start_fresh_btn_en, Res.string.pos_w18_stp_start_fresh_btn_ar),
                        onClick = { controller.completeCatalogImport(token, explicitNoImport = true) },
                        enabled = state.canMutate && state.catalogCompleteOperation == null,
                        glyph = Glyph.CHECK,
                    )
                }
                PosSecondaryButton(
                    text = if (importSettled) {
                        posText(Res.string.pos_w18_stp_view_details_btn_en, Res.string.pos_w18_stp_view_details_btn_ar)
                    } else {
                        posText(Res.string.pos_w18_stp_configure_btn_en, Res.string.pos_w18_stp_configure_btn_ar)
                    },
                    onClick = { activeSheet = SetupChecklistSheet.CATALOG_IMPORT },
                    enabled = !state.busy,
                )
            },
        )
        val openingPrereq = prerequisitesByKind[LocalSetupPrerequisiteKind.OPENING_SETTLEMENT]
        val openingSettled = openingPrereq?.settled == true || state.checkpoints?.opening != null
        SetupChecklistRow(
            title = posText(Res.string.pos_workflow_setup_tab_opening_en, Res.string.pos_workflow_setup_tab_opening_ar),
            subtitle = openingPrereq?.binding?.let { sanitizeDisplayTitle(it, "").takeIf { clean -> clean.isNotBlank() } },
            settled = openingPrereq?.settled ?: state.checkpoints?.opening?.let { true },
            onClick = { activeSheet = SetupChecklistSheet.OPENING },
            trailingActions = {
                if (!openingSettled) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w18_stp_start_zero_btn_en, Res.string.pos_w18_stp_start_zero_btn_ar),
                        onClick = { controller.completeOpening(token, stockExplicitZero = true, floatExplicitZero = true) },
                        enabled = state.canMutate && state.openingCompleteOperation == null,
                        glyph = Glyph.CHECK,
                    )
                }
                PosSecondaryButton(
                    text = if (openingSettled) {
                        posText(Res.string.pos_w18_stp_view_details_btn_en, Res.string.pos_w18_stp_view_details_btn_ar)
                    } else {
                        posText(Res.string.pos_w18_stp_configure_btn_en, Res.string.pos_w18_stp_configure_btn_ar)
                    },
                    onClick = { activeSheet = SetupChecklistSheet.OPENING },
                    enabled = !state.busy,
                )
            },
        )
    }

    val currentSheet = activeSheet
    if (currentSheet != null) {
        val sheetTitle = when (currentSheet) {
            SetupChecklistSheet.CONFIGURATION -> posText(Res.string.pos_workflow_setup_tab_config_en, Res.string.pos_workflow_setup_tab_config_ar)
            SetupChecklistSheet.CATALOG_IMPORT -> posText(Res.string.pos_workflow_setup_tab_import_en, Res.string.pos_workflow_setup_tab_import_ar)
            SetupChecklistSheet.OPENING -> posText(Res.string.pos_workflow_setup_tab_opening_en, Res.string.pos_workflow_setup_tab_opening_ar)
        }
        PosModalSheet(
            visible = true,
            onDismissRequest = { activeSheet = null },
            title = sheetTitle,
            maxDialogWidth = 640.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val checkpoints = state.checkpoints
                when {
                    !state.checkpointsLoaded -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            Text(
                                posText(Res.string.pos_w18_stp_loading_step_en, Res.string.pos_w18_stp_loading_step_ar),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Muted,
                            )
                        }
                    }
                    state.checkpointProblem != null -> {
                        Notice(
                            posText(Res.string.pos_setup_detailed_checkpoints_were_not_disclo_en, Res.string.pos_setup_detailed_checkpoints_were_not_disclo_ar, localProblem(state.checkpointProblem!!)),
                            caution = true,
                            code = "POS-SET-057",
                            screen = "setup.closure",
                        )
                    }
                    checkpoints != null -> {
                        when (currentSheet) {
                            SetupChecklistSheet.CONFIGURATION -> ConfigurationSection(runtime, checkpoints, state, controller, token)
                            SetupChecklistSheet.CATALOG_IMPORT -> CatalogImportSection(runtime, checkpoints, state, controller, token)
                            SetupChecklistSheet.OPENING -> OpeningSection(runtime, checkpoints, state, controller, token)
                        }
                    }
                    else -> {
                        Notice(posText(Res.string.pos_setup_no_configuration_catalog_import_or_o_en, Res.string.pos_setup_no_configuration_catalog_import_or_o_ar), info = true)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupChecklistRow(
    title: String,
    subtitle: String?,
    settled: Boolean?,
    onClick: (() -> Unit)?,
    trailingActions: (@Composable () -> Unit)? = null,
) {
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = RoundedCornerShape(12.dp),
        color = SurfaceSubtle,
        border = BorderStroke(1.dp, Outline),
        modifier = Modifier.fillMaxWidth().touchTarget(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                if (settled != null) {
                    StatusPill(
                        text = if (settled) {
                            posText(Res.string.pos_w12_b6_adm_step_done_en, Res.string.pos_w12_b6_adm_step_done_ar)
                        } else {
                            posText(Res.string.pos_w12_b6_adm_step_pending_en, Res.string.pos_w12_b6_adm_step_pending_ar)
                        },
                        caution = !settled,
                    )
                }
                if (onClick != null && trailingActions == null) {
                    PosIcon(Glyph.CHEVRON_RIGHT, tint = Muted, modifier = Modifier.size(18.dp))
                }
            }
            if (trailingActions != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    trailingActions()
                }
            }
        }
    }
}

@Composable
private fun ResultSection(state: LocalSetupClosureState, controller: LocalSetupClosureController, token: NavigationToken) {
    SectionHeading(posText(Res.string.pos_setup_saved_setup_result_en, Res.string.pos_setup_saved_setup_result_ar))
    if (state.resultProblem != null) {
        Notice(
            posText(Res.string.pos_setup_no_saved_setup_result_was_disclosed_en, Res.string.pos_setup_no_saved_setup_result_was_disclosed_ar, localProblem(state.resultProblem)),
            caution = true,
            code = "POS-SET-051",
            screen = "setup.closure",
        )
    }
    val result = state.result
    if (result != null) {
        OriginalCard(result)
    } else if (state.resultProblem == null && !state.busy) {
        Notice(posText(Res.string.pos_setup_saved_facts_are_not_disclosed_each_a_en, Res.string.pos_setup_saved_facts_are_not_disclosed_each_a_ar), info = true)
    }
    val ack = result?.acknowledgement
    var ackConfirmed by remember(result?.original?.installationId, ack?.operationId) { mutableStateOf(false) }
    PosCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = posText(Res.string.pos_w17_stp_ack_title_en, Res.string.pos_w17_stp_ack_title_ar),
                subtitle = posText(Res.string.pos_w17_stp_ack_sub_en, Res.string.pos_w17_stp_ack_sub_ar),
                modifier = Modifier.weight(1f),
            )
            if (ack != null) {
                SetupInfoDetailsButton(
                    title = posText(Res.string.pos_w18_stp_ack_details_title_en, Res.string.pos_w18_stp_ack_details_title_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_actor_en, Res.string.pos_setup_actor_ar), ack.actorId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), ack.operationId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_admin_policy_revision_en, Res.string.pos_admin_policy_revision_ar), ack.policyRevision.value.toString()),
                    ),
                )
            } else if (!state.busy) {
                state.acknowledgeOperation?.let { opId ->
                    SetupInfoDetailsButton(
                        title = posText(Res.string.pos_w18_stp_ack_details_title_en, Res.string.pos_w18_stp_ack_details_title_ar),
                        entries = listOf(
                            PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_operation_en, Res.string.pos_setup_original_operation_ar), opId.value),
                        ),
                    )
                }
            }
        }
        if (ack == null) {
            CheckBoxRow(
                checked = ackConfirmed,
                label = posText(Res.string.pos_w17_stp_ack_check_en, Res.string.pos_w17_stp_ack_check_ar),
                enabled = state.canMutate,
            ) { ackConfirmed = it }
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_stp_ack_btn_en, Res.string.pos_w17_stp_ack_btn_ar),
                onClick = { controller.acknowledge(token) },
                enabled = state.canMutate && ackConfirmed && state.acknowledgeOperation == null,
                glyph = Glyph.CHECK,
            )
            if (!state.busy && state.acknowledgeOperation != null) {
                Notice(
                    posText(Res.string.pos_setup_an_unresolved_acknowledgement_origin_en, Res.string.pos_setup_an_unresolved_acknowledgement_origin_ar),
                    caution = true,
                    code = "POS-SET-050",
                    screen = "setup.closure.screen",
                )
            }
        } else {
            StatusPill(posText(Res.string.pos_setup_delivery_acknowledged_en, Res.string.pos_setup_delivery_acknowledged_ar))
            ReviewField(posText(Res.string.pos_setup_acknowledged_at_utc_en, Res.string.pos_setup_acknowledged_at_utc_ar), formatDisplayDateTime(ack.acknowledgedAt.canonicalString(), LocalAppLanguage.current), code = false)
        }
    }
    GoLiveActionCard(state = state, controller = controller, token = token)
}

@Composable
private fun GoLiveActionCard(
    state: LocalSetupClosureState,
    controller: LocalSetupClosureController,
    token: NavigationToken,
) {
    val result = state.result
    val goLive = result?.goLive
    var goLiveConfirmed by remember(result?.original?.installationId, goLive?.operationId) { mutableStateOf(false) }
    PosCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = posText(Res.string.pos_w17_stp_golive_title_en, Res.string.pos_w17_stp_golive_title_ar),
                subtitle = posText(Res.string.pos_w17_stp_golive_sub_en, Res.string.pos_w17_stp_golive_sub_ar),
                modifier = Modifier.weight(1f),
            )
            if (goLive != null) {
                SetupInfoDetailsButton(
                    title = posText(Res.string.pos_w18_stp_golive_details_title_en, Res.string.pos_w18_stp_golive_details_title_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_responsible_actor_en, Res.string.pos_setup_responsible_actor_ar), goLive.actorId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), goLive.operationId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_admin_policy_revision_en, Res.string.pos_admin_policy_revision_ar), goLive.policyRevision.value.toString()),
                    ),
                )
            } else if (!state.busy) {
                state.goLiveOperation?.let { opId ->
                    SetupInfoDetailsButton(
                        title = posText(Res.string.pos_w18_stp_golive_details_title_en, Res.string.pos_w18_stp_golive_details_title_ar),
                        entries = listOf(
                            PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_operation_en, Res.string.pos_setup_original_operation_ar), opId.value),
                        ),
                    )
                }
            }
        }
        if (goLive == null) {
            val prerequisitesReady = state.allPrerequisitesSettled
            if (result != null && !prerequisitesReady) {
                Notice(
                    posText(Res.string.pos_setup_the_last_read_contains_unsettled_pre_en, Res.string.pos_setup_the_last_read_contains_unsettled_pre_ar),
                    info = true,
                )
            }
            CheckBoxRow(
                checked = goLiveConfirmed,
                label = posText(Res.string.pos_w17_stp_golive_check_en, Res.string.pos_w17_stp_golive_check_ar),
                enabled = state.canMutate && prerequisitesReady,
            ) { goLiveConfirmed = it }
            PosPrimaryButton(
                text = posText(Res.string.pos_w17_stp_golive_btn_en, Res.string.pos_w17_stp_golive_btn_ar),
                onClick = { controller.goLive(token) },
                enabled = state.canMutate && prerequisitesReady && goLiveConfirmed && state.goLiveOperation == null,
                glyph = Glyph.CHECK_CIRCLE,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!state.busy && state.goLiveOperation != null) {
                Notice(
                    posText(Res.string.pos_setup_an_unresolved_go_live_original_is_re_en, Res.string.pos_setup_an_unresolved_go_live_original_is_re_ar),
                    caution = true,
                    code = "POS-SET-048",
                    screen = "setup.closure.screen",
                )
            }
        } else {
            StatusPill(posText(Res.string.pos_setup_business_go_live_recorded_en, Res.string.pos_setup_business_go_live_recorded_ar))
            ReviewField(posText(Res.string.pos_setup_occurred_at_utc_en, Res.string.pos_setup_occurred_at_utc_ar), formatDisplayDateTime(goLive.occurredAt.canonicalString(), LocalAppLanguage.current), code = false)
            Notice(posText(Res.string.pos_setup_this_is_a_local_responsible_business_en, Res.string.pos_setup_this_is_a_local_responsible_business_ar))
        }
    }
}

@Composable
private fun OriginalCard(result: LocalSetupResultView) {
    val original = result.original
    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(posText(Res.string.pos_setup_protected_saved_original_en, Res.string.pos_setup_protected_saved_original_ar))
                    if (!original.nativeSettlement) {
                        StatusPill(
                            posText(Res.string.pos_setup_native_settlement_unavailable_en, Res.string.pos_setup_native_settlement_unavailable_ar),
                            caution = true,
                        )
                    }
                }
                SetupInfoDetailsButton(
                    title = posText(Res.string.pos_w18_stp_installation_details_title_en, Res.string.pos_w18_stp_installation_details_title_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_installation_en, Res.string.pos_setup_installation_ar), original.installationId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), original.originalRequestId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_issued_attempt_en, Res.string.pos_setup_issued_attempt_ar), original.issuedAttemptId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_attempt_sequence_en, Res.string.pos_setup_attempt_sequence_ar), LocalAppLanguage.current.digits(original.attemptSequence.toString()), monospace = false),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_definition_digest_en, Res.string.pos_setup_definition_digest_ar), original.definitionDigest),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_genesis_digest_en, Res.string.pos_setup_genesis_digest_ar), original.genesisDigest),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_receipt_digest_en, Res.string.pos_setup_receipt_digest_ar), original.receiptDigest),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_current_authority_epoch_en, Res.string.pos_setup_current_authority_epoch_ar), LocalAppLanguage.current.digits(original.currentAuthorityEpoch.value.toString()), monospace = false),
                    ),
                )
            }
            ReviewField(
                posText(Res.string.pos_setup_installed_at_utc_en, Res.string.pos_setup_installed_at_utc_ar),
                formatDisplayDateTime(original.installedAt.canonicalString(), LocalAppLanguage.current),
                code = false,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingSection(state: LocalSetupClosureState, controller: LocalSetupClosureController, token: NavigationToken) {
    SectionHeading(posText(Res.string.pos_setup_retained_setup_originals_en, Res.string.pos_setup_retained_setup_originals_ar))
    if (state.pendingProblem != null) {
        Notice(localProblem(state.pendingProblem), caution = true, code = "POS-SET-047", screen = "setup.closure.screen")
        return
    }
    if (state.pending.isEmpty()) {
        Notice(posText(Res.string.pos_setup_no_unresolved_or_unarchived_setup_or_en, Res.string.pos_setup_no_unresolved_or_unarchived_setup_or_ar))
        return
    }
    state.pending.forEach { entry ->
        PosCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(operationName(entry.kind), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                StatusPill(
                    text = if (entry.recorded) {
                        posText(Res.string.pos_w12_b6_adm_step_done_en, Res.string.pos_w12_b6_adm_step_done_ar)
                    } else {
                        posText(Res.string.pos_w12_b6_adm_step_pending_en, Res.string.pos_w12_b6_adm_step_pending_ar)
                    },
                    caution = !entry.recorded,
                )
                val pendingEntries = buildList {
                    add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_original_operation_en, Res.string.pos_setup_original_operation_ar), entry.operationId.value))
                    add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_phase_en, Res.string.pos_setup_phase_ar), humanClosurePhase(entry.phase), monospace = false))
                    if (entry.recorded) {
                        add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_retained_result_en, Res.string.pos_setup_retained_result_ar), humanClosureCode(entry.recordedCode.orEmpty()), monospace = false))
                    }
                }
                SetupInfoDetailsButton(
                    title = posText(Res.string.pos_w17_stp_pending_details_en, Res.string.pos_w17_stp_pending_details_ar),
                    entries = pendingEntries,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_look_up_same_original_en, Res.string.pos_setup_look_up_same_original_ar),
                    onClick = { controller.lookup(token, entry.operationId) },
                    enabled = !state.busy,
                    glyph = Glyph.SEARCH,
                )
                if (!entry.recorded) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_setup_resume_same_original_en, Res.string.pos_setup_resume_same_original_ar),
                        onClick = { controller.resume(token, entry.operationId) },
                        enabled = !state.busy,
                        glyph = Glyph.REFRESH,
                    )
                }
                if (entry.recorded) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_setup_archive_reviewed_result_en, Res.string.pos_setup_archive_reviewed_result_ar),
                        onClick = { controller.acknowledgeRecorded(token, entry.operationId) },
                        enabled = !state.busy,
                        glyph = Glyph.CHECK,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfigurationSection(
    runtime: UkkeraRuntime,
    checkpoints: LocalSetupCheckpointView,
    state: LocalSetupClosureState,
    controller: LocalSetupClosureController,
    token: NavigationToken,
) {
    val language = LocalAppLanguage.current
    val configuration = checkpoints.configuration
    if (configuration != null) {
        PosCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(posText(Res.string.pos_setup_configuration_checkpoint_recorded_en, Res.string.pos_setup_configuration_checkpoint_recorded_ar))
                SetupInfoDetailsButton(
                    title = posText(Res.string.pos_w18_stp_config_details_title_en, Res.string.pos_w18_stp_config_details_title_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_revision_en, Res.string.pos_setup_revision_ar), language.digits(configuration.revision.value.toString()), monospace = false),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_recorded_by_en, Res.string.pos_setup_recorded_by_ar), configuration.actorId.value),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_recorded_at_utc_en, Res.string.pos_setup_recorded_at_utc_ar), formatStoreDateTime(configuration.recordedAt, language), monospace = false),
                        PosTechnicalDetailEntry(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), configuration.operationId.value),
                    ),
                )
            }
            ReviewField(posText(Res.string.pos_setup_currency_en, Res.string.pos_setup_currency_ar), configuration.currency, code = false)
            ReviewField(posText(Res.string.pos_w12_b6_adm_timezone_label_en, Res.string.pos_w12_b6_adm_timezone_label_ar), formatTimeZoneDisplay(configuration.timeZone, language), code = false)
            ReviewField(
                posText(Res.string.pos_w12_b6_adm_cutoff_time_label_en, Res.string.pos_w12_b6_adm_cutoff_time_label_ar),
                formatMinutesSinceMidnight(configuration.businessDayCutoffMinute, language),
                code = false,
            )
            ReviewField(posText(Res.string.pos_setup_legal_name_en, Res.string.pos_setup_legal_name_ar), configuration.legalName, code = false)
            ReviewField(
                posText(Res.string.pos_setup_tax_registration_en, Res.string.pos_setup_tax_registration_ar),
                configuration.taxRegistrationId ?: posText(Res.string.pos_setup_explicitly_absent_en, Res.string.pos_setup_explicitly_absent_ar),
                code = false,
            )
            ReviewField(
                posText(Res.string.pos_setup_applied_activity_en, Res.string.pos_setup_applied_activity_ar),
                configuration.activities.joinToString(", ") { localizedBusinessActivityLabel(it, language) },
                code = false,
            )
        }
        return
    }
    if (state.configurationOperation != null) {
        PosCard {
            Notice(
                posText(Res.string.pos_w12_b6_adm_pending_unresolved_hint_en, Res.string.pos_w12_b6_adm_pending_unresolved_hint_ar),
                caution = true,
                code = "POS-SET-046",
                screen = "setup.closure.screen",
            )
            PosPrimaryButton(
                text = posText(Res.string.pos_w12_b6_adm_open_pending_actions_en, Res.string.pos_w12_b6_adm_open_pending_actions_ar),
                glyph = Glyph.PENDING,
                onClick = { runtime.openPendingDrawer() },
            )
        }
        return
    }
    val defaultBranchCurrency = runtime.presentation.value.display?.branchCurrency ?: Currency.EGP
    val defaultTimeZone = remember(defaultBranchCurrency) {
        when (defaultBranchCurrency) {
            Currency.EGP -> "Africa/Cairo"
            Currency.SAR -> "Asia/Riyadh"
            Currency.AED -> "Asia/Dubai"
            Currency.QAR -> "Asia/Qatar"
            Currency.KWD -> "Asia/Kuwait"
            Currency.BHD -> "Asia/Bahrain"
            Currency.OMR -> "Asia/Muscat"
            Currency.JOD -> "Asia/Amman"
            Currency.GBP -> "Europe/London"
            Currency.EUR -> "Europe/Berlin"
            Currency.USD -> "UTC"
        }
    }
    var selectedCurrency by remember(defaultBranchCurrency) { mutableStateOf<Currency?>(defaultBranchCurrency) }
    var timeZone by remember(defaultTimeZone) { mutableStateOf(defaultTimeZone) }
    var cutoffMinutes by remember { mutableIntStateOf(0) }
    var legalName by remember { mutableStateOf("") }
    var taxId by remember { mutableStateOf("") }
    var taxAbsent by remember { mutableStateOf(false) }
    var confirmed by remember { mutableStateOf(false) }
    var localProblem by remember { mutableStateOf<LocalText?>(null) }

    val currencyOptions = remember(language) { currencyDropdownOptions(language) }
    val timeZoneOptions = remember(language) {
        COMMON_IANA_TIMEZONES.map { tz ->
            PosDropdownOption(
                value = tz.zoneId,
                label = tz.displayLabel(language),
            )
        }
    }

    PosCard {
        StatusPill(posText(Res.string.pos_setup_no_configuration_checkpoint_retained_en, Res.string.pos_setup_no_configuration_checkpoint_retained_ar), caution = true)
        Text(
            posText(Res.string.pos_setup_enter_the_actual_currency_time_zone_en, Res.string.pos_setup_enter_the_actual_currency_time_zone_ar),
            style = MaterialTheme.typography.bodyMedium,
        )
        PosDropdownField(
            selected = selectedCurrency,
            options = currencyOptions,
            onSelect = { selectedCurrency = it },
            label = posText(Res.string.pos_setup_currency_en, Res.string.pos_setup_currency_ar),
            enabled = state.canMutate,
        )
        PosDropdownField(
            selected = timeZone,
            options = timeZoneOptions,
            onSelect = { timeZone = it },
            label = posText(Res.string.pos_w12_b6_adm_timezone_label_en, Res.string.pos_w12_b6_adm_timezone_label_ar),
            enabled = state.canMutate,
        )
        PosTimePickerField(
            minutesSinceMidnight = cutoffMinutes,
            onValueChange = { picked -> if (picked != null) cutoffMinutes = picked },
            label = posText(Res.string.pos_w12_b6_adm_cutoff_time_label_en, Res.string.pos_w12_b6_adm_cutoff_time_label_ar),
            enabled = state.canMutate,
        )
        SetupTextField(posText(Res.string.pos_setup_legal_name_en, Res.string.pos_setup_legal_name_ar), legalName, { legalName = it })
        SetupTextField(
            posText(Res.string.pos_setup_tax_registration_id_en, Res.string.pos_setup_tax_registration_id_ar),
            taxId,
            { taxId = it },
            enabled = !taxAbsent,
        )
        CheckBoxRow(
            checked = taxAbsent,
            label = posText(Res.string.pos_setup_this_exact_installation_explicitly_h_en, Res.string.pos_setup_this_exact_installation_explicitly_h_ar),
            enabled = true,
        ) { checked -> taxAbsent = checked; if (checked) taxId = "" }
        CheckBoxRow(
            checked = confirmed,
            label = posText(Res.string.pos_setup_i_confirm_this_is_the_actual_fiscal_en, Res.string.pos_setup_i_confirm_this_is_the_actual_fiscal_ar),
            enabled = state.canMutate,
        ) { confirmed = it }
        localProblem?.let { Notice(LocalAppLanguage.current.text(it), caution = true, code = "POS-SET-045", screen = "setup.closure.screen") }
        PosPrimaryButton(
            text = posText(Res.string.pos_setup_record_configuration_checkpoint_en, Res.string.pos_setup_record_configuration_checkpoint_ar),
            glyph = Glyph.CHECK,
            enabled = state.canMutate && confirmed,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val expected = checkpoints.configuration?.revision ?: Revision(0)
                val input = try {
                    val chosen = selectedCurrency ?: throw IllegalArgumentException()
                    require(cutoffMinutes in 0..1439)
                    require(taxAbsent.xor(taxId.isNotBlank()))
                    LocalSetupConfigurationInput(
                        expectedRevision = expected,
                        currencyCode = chosen.name,
                        timeZone = timeZone.trim(),
                        businessDayCutoffMinute = cutoffMinutes,
                        legalName = legalName.trim(),
                        taxRegistrationId = taxId.trim().takeIf { it.isNotEmpty() },
                        taxRegistrationAbsent = taxAbsent,
                    )
                } catch (_: IllegalArgumentException) {
                    localProblem = posLocalText(Res.string.pos_r2_currency_closure_invalid_en, Res.string.pos_r2_currency_closure_invalid_ar)
                    return@PosPrimaryButton
                }
                localProblem = null
                controller.configure(token, input)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogImportSection(
    runtime: UkkeraRuntime,
    checkpoints: LocalSetupCheckpointView,
    state: LocalSetupClosureState,
    controller: LocalSetupClosureController,
    token: NavigationToken,
) {
    val language = LocalAppLanguage.current
    val completed = checkpoints.catalogImport
    if (completed != null) {
        PosCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    if (completed.explicitNoImport) posText(Res.string.pos_setup_explicit_no_import_recorded_en, Res.string.pos_setup_explicit_no_import_recorded_ar)
                    else posText(Res.string.pos_setup_declared_catalog_manifest_settled_en, Res.string.pos_setup_declared_catalog_manifest_settled_ar),
                    info = completed.explicitNoImport,
                )
                SetupInfoDetailsButton(
                    title = posText(Res.string.pos_w18_stp_catalog_details_title_en, Res.string.pos_w18_stp_catalog_details_title_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(
                            posText(Res.string.pos_setup_manifest_digest_en, Res.string.pos_setup_manifest_digest_ar),
                            completed.manifestDigest ?: posText(Res.string.pos_setup_none_explicit_no_import_en, Res.string.pos_setup_none_explicit_no_import_ar),
                        ),
                        PosTechnicalDetailEntry(
                            posText(Res.string.pos_setup_input_manifest_digest_en, Res.string.pos_setup_input_manifest_digest_ar),
                            completed.inputManifestDigest ?: posText(Res.string.pos_setup_none_en, Res.string.pos_setup_none_ar),
                        ),
                        PosTechnicalDetailEntry(
                            posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar),
                            completed.operationId.value,
                        ),
                    ),
                )
            }
            ReviewField(posText(Res.string.pos_setup_rows_en, Res.string.pos_setup_rows_ar), language.digits(completed.rowCount.toString()), code = false)
            ReviewField(posText(Res.string.pos_setup_recorded_at_utc_en, Res.string.pos_setup_recorded_at_utc_ar), formatDisplayDateTime(completed.recordedAt.canonicalString(), language), code = false)
        }
        return
    }
    if (state.catalogCompleteOperation != null) {
        PosCard {
            Notice(
                posText(Res.string.pos_w12_b6_adm_pending_unresolved_hint_en, Res.string.pos_w12_b6_adm_pending_unresolved_hint_ar),
                caution = true,
                code = "POS-SET-044",
                screen = "setup.closure.screen",
            )
            PosPrimaryButton(
                text = posText(Res.string.pos_w12_b6_adm_open_pending_actions_en, Res.string.pos_w12_b6_adm_open_pending_actions_ar),
                glyph = Glyph.PENDING,
                onClick = { runtime.openPendingDrawer() },
            )
        }
        return
    }

    var sourceId by remember { mutableStateOf("") }
    var skuId by remember { mutableStateOf("") }
    var catalogOperation by remember { mutableStateOf("") }
    var confirmedManifest by remember { mutableStateOf(false) }
    var localProblem by remember { mutableStateOf<LocalText?>(null) }
    var pickingSku by remember { mutableStateOf(false) }
    var showMigrationModal by remember { mutableStateOf(false) }

    // Primary 1-click path FIRST for normal store owners
    PosCard {
        StatusPill(posText(Res.string.pos_setup_no_catalog_import_checkpoint_retaine_en, Res.string.pos_setup_no_catalog_import_checkpoint_retaine_ar), caution = true)
        Text(
            posText(Res.string.pos_w12_b6_adm_no_product_import_desc_en, Res.string.pos_w12_b6_adm_no_product_import_desc_ar),
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
        )
        PosPrimaryButton(
            text = posText(Res.string.pos_w12_b6_adm_no_product_import_cta_en, Res.string.pos_w12_b6_adm_no_product_import_cta_ar),
            glyph = Glyph.CHECK,
            enabled = state.canMutate,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                localProblem = null
                controller.completeCatalogImport(token, explicitNoImport = true)
            },
        )
        PosSecondaryButton(
            text = posText(Res.string.pos_w12_b6_adm_adv_migration_title_en, Res.string.pos_w12_b6_adm_adv_migration_title_ar),
            glyph = Glyph.UPLOAD,
            enabled = state.canMutate,
            modifier = Modifier.fillMaxWidth(),
            onClick = { showMigrationModal = true },
        )
    }

    // Support-only migration manifest cleanly tucked inside a 1-step modal sheet
    PosModalSheet(
        visible = showMigrationModal,
        onDismissRequest = { showMigrationModal = false },
        title = posText(Res.string.pos_w12_b6_adm_adv_migration_title_en, Res.string.pos_w12_b6_adm_adv_migration_title_ar),
        subtitle = posText(Res.string.pos_w12_b6_adm_adv_migration_sub_en, Res.string.pos_w12_b6_adm_adv_migration_sub_ar),
        maxDialogWidth = 640.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                posText(Res.string.pos_setup_each_row_names_an_exact_retained_cat_en, Res.string.pos_setup_each_row_names_an_exact_retained_cat_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            state.catalogRows.forEach { row ->
                CatalogRowCard(row, enabled = state.canMutate, remove = { controller.removeCatalogRow(token, row.sourceId) })
            }
            val preview = remember(state.catalogRows) { controller.catalogPreview() }
            ReviewField(posText(Res.string.pos_setup_explicit_manifest_count_en, Res.string.pos_setup_explicit_manifest_count_ar), preview.rowCount.toString())
            ReviewField(posText(Res.string.pos_setup_explicit_manifest_digest_en, Res.string.pos_setup_explicit_manifest_digest_ar), preview.digest ?: posText(Res.string.pos_setup_computed_after_at_least_one_row_en, Res.string.pos_setup_computed_after_at_least_one_row_ar))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosChip(
                    selected = false,
                    enabled = state.canMutate,
                    onClick = { pickingSku = true },
                    label = posText(Res.string.pos_setup_closure_pick_product_en, Res.string.pos_setup_closure_pick_product_ar),
                )
                PosChip(
                    selected = false,
                    enabled = state.canMutate,
                    onClick = {
                        if (sourceId.isBlank()) sourceId = DomainId.random().value
                        if (catalogOperation.isBlank()) catalogOperation = DomainId.random().value
                    },
                    label = posText(Res.string.pos_setup_closure_generate_source_ref_en, Res.string.pos_setup_closure_generate_source_ref_ar),
                )
            }
            SetupTextField(posText(Res.string.pos_setup_closure_source_reference_en, Res.string.pos_setup_closure_source_reference_ar), sourceId, { sourceId = it })
            SetupTextField(posText(Res.string.pos_setup_closure_product_reference_en, Res.string.pos_setup_closure_product_reference_ar), skuId, { skuId = it })
            SetupTextField(posText(Res.string.pos_setup_retained_catalog_source_operation_uu_en, Res.string.pos_setup_retained_catalog_source_operation_uu_ar), catalogOperation, { catalogOperation = it })
            localProblem?.let { Notice(LocalAppLanguage.current.text(it), caution = true, code = "POS-SET-043", screen = "setup.closure.screen") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_add_already_retained_reference_only_en, Res.string.pos_setup_add_already_retained_reference_only_ar),
                    onClick = {
                        val row = parseCatalogRow(sourceId, skuId, catalogOperation)
                        if (row == null) {
                            localProblem = posLocalText(Res.string.pos_setup_enter_exact_source_sku_and_retained_en, Res.string.pos_setup_enter_exact_source_sku_and_retained_ar)
                        } else {
                            localProblem = null
                            controller.addCatalogReference(token, row)
                        }
                    },
                    enabled = state.canMutate,
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_record_new_catalog_row_en, Res.string.pos_setup_record_new_catalog_row_ar),
                    onClick = {
                        val row = parseCatalogRow(sourceId, skuId, catalogOperation)
                        if (row == null) {
                            localProblem = posLocalText(Res.string.pos_setup_enter_exact_source_sku_and_retained_en, Res.string.pos_setup_enter_exact_source_sku_and_retained_ar)
                        } else {
                            localProblem = null
                            controller.recordCatalogRow(token, row)
                        }
                    },
                    enabled = state.canMutate && state.catalogRowOperation == null,
                )
            }
            if (state.catalogRows.isEmpty()) {
                Notice(posText(Res.string.pos_setup_a_declared_manifest_needs_at_least_o_en, Res.string.pos_setup_a_declared_manifest_needs_at_least_o_ar), info = true, screen = "setup.closure.import")
            }
            CheckBoxRow(
                checked = confirmedManifest,
                label = posText(Res.string.pos_setup_i_confirm_the_exact_count_digest_and_en, Res.string.pos_setup_i_confirm_the_exact_count_digest_and_ar),
                enabled = state.canMutate && state.catalogRows.isNotEmpty(),
            ) { confirmedManifest = it }
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_complete_catalog_import_checkpoint_en, Res.string.pos_setup_complete_catalog_import_checkpoint_ar),
                onClick = {
                    localProblem = null
                    showMigrationModal = false
                    controller.completeCatalogImport(token, explicitNoImport = false)
                },
                enabled = state.canMutate && confirmedManifest && state.catalogRows.isNotEmpty(),
                glyph = Glyph.CHECK,
            )
        }
    }

    if (pickingSku) {
        var skuCursor by remember { mutableStateOf<DomainId?>(null) }
        var skuChoices by remember { mutableStateOf<List<LocalReferenceChoice>>(emptyList()) }
        var skuLoading by remember { mutableStateOf(true) }
        var skuNext by remember { mutableStateOf<DomainId?>(null) }
        var skuProblem by remember { mutableStateOf<LocalServiceProblem?>(null) }
        LaunchedEffect(skuCursor) {
            skuLoading = true
            val workflows = runtime.localSessionFor(token)?.workflows
            if (workflows == null) {
                skuProblem = LocalServiceProblem.UNAVAILABLE
                skuNext = null
            } else {
                when (val res = workflows.references(LocalReferenceQuery(LocalReferenceSource(LocalRecordKind.SKU), after = skuCursor))) {
                    is LocalReferenceResult.Available -> {
                        skuChoices = if (skuCursor == null) res.page.choices else (skuChoices + res.page.choices).distinctBy { it.reference.id }
                        skuNext = res.page.nextAfter
                        skuProblem = null
                    }
                    is LocalReferenceResult.Unavailable -> {
                        skuNext = null
                        skuProblem = res.problem
                    }
                }
            }
            skuLoading = false
        }
        val productFallback = posText(Res.string.pos_w18_stp_product_fallback_en, Res.string.pos_w18_stp_product_fallback_ar)
        val pickerOptions = remember(skuChoices, language, productFallback) {
            skuChoices.map { ch ->
                PosPickerOption(
                    id = ch.reference.id.value,
                    value = ch.reference.id,
                    title = sanitizeDisplayTitle(language.text(ch.label), productFallback),
                    subtitle = null,
                )
            }
        }
        PosSearchablePickerSheet(
            visible = true,
            title = posText(Res.string.pos_setup_closure_pick_product_en, Res.string.pos_setup_closure_pick_product_ar),
            options = pickerOptions,
            selectedIds = if (skuId.isNotBlank()) setOf(skuId) else emptySet(),
            onOptionClick = { opt ->
                skuId = opt.value.value
                pickingSku = false
            },
            onDismissRequest = { pickingSku = false },
            loading = skuLoading,
            hasMore = skuNext != null,
            loadingMore = skuLoading && skuChoices.isNotEmpty(),
            onLoadMore = { skuNext?.let { skuCursor = it } },
            emptySubtitle = skuProblem?.let { localProblem(it) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpeningSection(
    runtime: UkkeraRuntime,
    checkpoints: LocalSetupCheckpointView,
    state: LocalSetupClosureState,
    controller: LocalSetupClosureController,
    token: NavigationToken,
) {
    val language = LocalAppLanguage.current
    val completed = checkpoints.opening
    if (completed != null) {
        PosCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(posText(Res.string.pos_setup_opening_checkpoint_recorded_en, Res.string.pos_setup_opening_checkpoint_recorded_ar))
                SetupInfoDetailsButton(
                    title = posText(Res.string.pos_w18_stp_opening_details_title_en, Res.string.pos_w18_stp_opening_details_title_ar),
                    entries = listOf(
                        PosTechnicalDetailEntry(
                            posText(Res.string.pos_setup_stock_manifest_digest_en, Res.string.pos_setup_stock_manifest_digest_ar),
                            completed.stockManifestDigest ?: posText(Res.string.pos_setup_none_explicit_zero_en, Res.string.pos_setup_none_explicit_zero_ar),
                        ),
                        PosTechnicalDetailEntry(
                            posText(Res.string.pos_setup_float_manifest_digest_en, Res.string.pos_setup_float_manifest_digest_ar),
                            completed.floatManifestDigest ?: posText(Res.string.pos_setup_none_explicit_zero_en, Res.string.pos_setup_none_explicit_zero_ar),
                        ),
                        PosTechnicalDetailEntry(
                            posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar),
                            completed.operationId.value,
                        ),
                        PosTechnicalDetailEntry(
                            posText(Res.string.pos_setup_recorded_at_utc_en, Res.string.pos_setup_recorded_at_utc_ar),
                            formatStoreDateTime(completed.recordedAt, language),
                            monospace = false,
                        ),
                    ),
                )
            }
            ReviewField(
                posText(Res.string.pos_setup_stock_choice_en, Res.string.pos_setup_stock_choice_ar),
                if (completed.stockExplicitZero) posText(Res.string.pos_setup_explicit_zero_en, Res.string.pos_setup_explicit_zero_ar) else posText(Res.string.pos_setup_declared_en, Res.string.pos_setup_declared_ar),
                code = false,
            )
            ReviewField(posText(Res.string.pos_setup_stock_rows_en, Res.string.pos_setup_stock_rows_ar), language.digits(completed.stockRowCount.toString()), code = false)
            ReviewField(posText(Res.string.pos_setup_stock_value_en, Res.string.pos_setup_stock_value_ar), money(completed.stockValueTotalMinor, completed.currency, language), code = false)
            ReviewField(
                posText(Res.string.pos_setup_float_choice_en, Res.string.pos_setup_float_choice_ar),
                if (completed.floatExplicitZero) posText(Res.string.pos_setup_explicit_zero_en, Res.string.pos_setup_explicit_zero_ar) else posText(Res.string.pos_setup_declared_en, Res.string.pos_setup_declared_ar),
                code = false,
            )
            ReviewField(posText(Res.string.pos_setup_float_rows_en, Res.string.pos_setup_float_rows_ar), language.digits(completed.floatRowCount.toString()), code = false)
            ReviewField(posText(Res.string.pos_setup_float_total_en, Res.string.pos_setup_float_total_ar), money(completed.floatTotalMinor, completed.currency, language), code = false)
        }
        return
    }
    if (state.openingCompleteOperation != null) {
        PosCard {
            Notice(
                posText(Res.string.pos_w12_b6_adm_pending_unresolved_hint_en, Res.string.pos_w12_b6_adm_pending_unresolved_hint_ar),
                caution = true,
                code = "POS-SET-042",
                screen = "setup.closure.screen",
            )
            PosPrimaryButton(
                text = posText(Res.string.pos_w12_b6_adm_open_pending_actions_en, Res.string.pos_w12_b6_adm_open_pending_actions_ar),
                glyph = Glyph.PENDING,
                onClick = { runtime.openPendingDrawer() },
            )
        }
        return
    }

    var stockSource by remember { mutableStateOf("") }
    var stockReceipt by remember { mutableStateOf("") }
    var stockOperation by remember { mutableStateOf("") }
    var floatSource by remember { mutableStateOf("") }
    var floatSession by remember { mutableStateOf("") }
    var floatOperation by remember { mutableStateOf("") }
    var stockChoice by remember { mutableStateOf<String?>(null) }
    var floatChoice by remember { mutableStateOf<String?>(null) }
    var confirmed by remember { mutableStateOf(false) }
    var localProblem by remember { mutableStateOf<LocalText?>(null) }
    var showMigrationModal by remember { mutableStateOf(false) }
    val preview = remember(state.openingStockRows, state.openingFloatRows) { controller.openingPreview() }

    // Primary 1-click path FIRST for normal store owners
    PosCard {
        StatusPill(posText(Res.string.pos_setup_no_opening_checkpoint_retained_en, Res.string.pos_setup_no_opening_checkpoint_retained_ar), caution = true)
        Text(
            posText(Res.string.pos_w12_b6_adm_no_opening_balances_desc_en, Res.string.pos_w12_b6_adm_no_opening_balances_desc_ar),
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
        )
        PosPrimaryButton(
            text = posText(Res.string.pos_w12_b6_adm_no_opening_balances_cta_en, Res.string.pos_w12_b6_adm_no_opening_balances_cta_ar),
            glyph = Glyph.CHECK,
            enabled = state.canMutate,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                localProblem = null
                controller.completeOpening(token, stockExplicitZero = true, floatExplicitZero = true)
            },
        )
        PosSecondaryButton(
            text = posText(Res.string.pos_w12_b6_adm_adv_migration_title_en, Res.string.pos_w12_b6_adm_adv_migration_title_ar),
            glyph = Glyph.UPLOAD,
            enabled = state.canMutate,
            modifier = Modifier.fillMaxWidth(),
            onClick = { showMigrationModal = true },
        )
    }

    // Support-only opening migration manifest tucked inside a 1-step modal sheet
    PosModalSheet(
        visible = showMigrationModal,
        onDismissRequest = { showMigrationModal = false },
        title = posText(Res.string.pos_w12_b6_adm_adv_migration_title_en, Res.string.pos_w12_b6_adm_adv_migration_title_ar),
        subtitle = posText(Res.string.pos_w12_b6_adm_adv_migration_sub_en, Res.string.pos_w12_b6_adm_adv_migration_sub_ar),
        maxDialogWidth = 640.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                posText(Res.string.pos_setup_opening_stock_and_float_cite_exact_r_en, Res.string.pos_setup_opening_stock_and_float_cite_exact_r_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            Text(posText(Res.string.pos_setup_opening_stock_en, Res.string.pos_setup_opening_stock_ar), style = MaterialTheme.typography.titleMedium)
            state.openingStockRows.forEach { row ->
                ReferenceRow(
                    row.sourceId,
                    posText(Res.string.pos_setup_receipt_en, Res.string.pos_setup_receipt_ar, row.receiptId.value),
                    posText(Res.string.pos_setup_operation_25afec_en, Res.string.pos_setup_operation_25afec_ar, row.openingOperationId.value),
                    enabled = state.canMutate,
                    remove = { controller.removeOpeningStockRow(token, row.sourceId) },
                )
            }
            ReviewField(
                posText(Res.string.pos_setup_stock_count_digest_en, Res.string.pos_setup_stock_count_digest_ar),
                "${preview.stock.rowCount} / ${preview.stock.digest ?: posText(Res.string.pos_setup_none_a4c6b4_en, Res.string.pos_setup_none_a4c6b4_ar)}",
            )
            SetupTextField(posText(Res.string.pos_setup_closure_stock_source_reference_en, Res.string.pos_setup_closure_stock_source_reference_ar), stockSource, { stockSource = it })
            SetupTextField(posText(Res.string.pos_setup_closure_stock_receipt_reference_en, Res.string.pos_setup_closure_stock_receipt_reference_ar), stockReceipt, { stockReceipt = it })
            SetupTextField(posText(Res.string.pos_setup_retained_stock_opening_operation_uui_en, Res.string.pos_setup_retained_stock_opening_operation_uui_ar), stockOperation, { stockOperation = it })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_add_retained_stock_reference_only_en, Res.string.pos_setup_add_retained_stock_reference_only_ar),
                    onClick = {
                        val row = parseStockRow(stockSource, stockReceipt, stockOperation)
                        if (row == null) localProblem = posLocalText(Res.string.pos_setup_enter_exact_stock_source_receipt_and_en, Res.string.pos_setup_enter_exact_stock_source_receipt_and_ar)
                        else { localProblem = null; controller.addOpeningStockReference(token, row) }
                    },
                    enabled = state.canMutate,
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_record_new_stock_row_en, Res.string.pos_setup_record_new_stock_row_ar),
                    onClick = {
                        val row = parseStockRow(stockSource, stockReceipt, stockOperation)
                        if (row == null) localProblem = posLocalText(Res.string.pos_setup_enter_exact_stock_source_receipt_and_en, Res.string.pos_setup_enter_exact_stock_source_receipt_and_ar)
                        else { localProblem = null; controller.recordOpeningStockRow(token, row) }
                    },
                    enabled = state.canMutate && state.openingStockOperation == null,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosChip(
                    selected = stockChoice == "DECLARED",
                    onClick = { stockChoice = "DECLARED" },
                    label = posText(Res.string.pos_setup_declared_stock_en, Res.string.pos_setup_declared_stock_ar, state.openingStockRows.size),
                )
                PosChip(
                    selected = stockChoice == "ZERO",
                    onClick = { stockChoice = "ZERO" },
                    label = posText(Res.string.pos_setup_no_opening_stock_explicit_zero_en, Res.string.pos_setup_no_opening_stock_explicit_zero_ar),
                )
            }
            if (stockChoice == "ZERO") Notice(posText(Res.string.pos_setup_explicit_zero_opening_stock_no_stock_en, Res.string.pos_setup_explicit_zero_opening_stock_no_stock_ar), info = true, screen = "setup.closure.opening")

            Text(posText(Res.string.pos_setup_opening_float_en, Res.string.pos_setup_opening_float_ar), style = MaterialTheme.typography.titleMedium)
            state.openingFloatRows.forEach { row ->
                ReferenceRow(
                    row.sourceId,
                    posText(Res.string.pos_setup_session_en, Res.string.pos_setup_session_ar, row.sessionId.value),
                    posText(Res.string.pos_setup_operation_25afec_en, Res.string.pos_setup_operation_25afec_ar, row.openingOperationId.value),
                    enabled = state.canMutate,
                    remove = { controller.removeOpeningFloatRow(token, row.sourceId) },
                )
            }
            ReviewField(
                posText(Res.string.pos_setup_float_count_digest_en, Res.string.pos_setup_float_count_digest_ar),
                "${preview.float.rowCount} / ${preview.float.digest ?: posText(Res.string.pos_setup_none_a4c6b4_en, Res.string.pos_setup_none_a4c6b4_ar)}",
            )
            SetupTextField(posText(Res.string.pos_setup_closure_opening_balance_reference_en, Res.string.pos_setup_closure_opening_balance_reference_ar), floatSource, { floatSource = it })
            SetupTextField(posText(Res.string.pos_setup_closure_cash_session_reference_en, Res.string.pos_setup_closure_cash_session_reference_ar), floatSession, { floatSession = it })
            SetupTextField(posText(Res.string.pos_setup_closure_opening_transaction_reference_en, Res.string.pos_setup_closure_opening_transaction_reference_ar), floatOperation, { floatOperation = it })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_setup_add_retained_float_reference_only_en, Res.string.pos_setup_add_retained_float_reference_only_ar),
                    onClick = {
                        val row = parseFloatRow(floatSource, floatSession, floatOperation)
                        if (row == null) localProblem = posLocalText(Res.string.pos_setup_enter_exact_float_source_cash_sessio_en, Res.string.pos_setup_enter_exact_float_source_cash_sessio_ar)
                        else { localProblem = null; controller.addOpeningFloatReference(token, row) }
                    },
                    enabled = state.canMutate,
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_record_new_float_row_en, Res.string.pos_setup_record_new_float_row_ar),
                    onClick = {
                        val row = parseFloatRow(floatSource, floatSession, floatOperation)
                        if (row == null) localProblem = posLocalText(Res.string.pos_setup_enter_exact_float_source_cash_sessio_en, Res.string.pos_setup_enter_exact_float_source_cash_sessio_ar)
                        else { localProblem = null; controller.recordOpeningFloatRow(token, row) }
                    },
                    enabled = state.canMutate && state.openingFloatOperation == null,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PosChip(
                    selected = floatChoice == "DECLARED",
                    onClick = { floatChoice = "DECLARED" },
                    label = posText(Res.string.pos_setup_declared_float_en, Res.string.pos_setup_declared_float_ar, state.openingFloatRows.size),
                )
                PosChip(
                    selected = floatChoice == "ZERO",
                    onClick = { floatChoice = "ZERO" },
                    label = posText(Res.string.pos_setup_no_opening_float_explicit_zero_en, Res.string.pos_setup_no_opening_float_explicit_zero_ar),
                )
            }
            if (floatChoice == "ZERO") Notice(posText(Res.string.pos_setup_explicit_zero_opening_float_no_float_en, Res.string.pos_setup_explicit_zero_opening_float_no_float_ar), info = true, screen = "setup.closure.opening")

            localProblem?.let { Notice(LocalAppLanguage.current.text(it), caution = true, screen = "setup.closure.opening", code = "POS-SET-041") }
            if (stockChoice == null || floatChoice == null) Notice(posText(Res.string.pos_setup_choose_both_stock_and_float_decision_en, Res.string.pos_setup_choose_both_stock_and_float_decision_ar), info = true, screen = "setup.closure.opening")
            CheckBoxRow(
                checked = confirmed,
                label = posText(Res.string.pos_setup_i_confirm_the_exact_stock_float_coun_en, Res.string.pos_setup_i_confirm_the_exact_stock_float_coun_ar),
                enabled = state.canMutate,
            ) { confirmed = it }
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_complete_opening_checkpoint_en, Res.string.pos_setup_complete_opening_checkpoint_ar),
                onClick = {
                    if (stockChoice == null || floatChoice == null) {
                        localProblem = posLocalText(Res.string.pos_setup_choose_both_stock_and_float_decision_en, Res.string.pos_setup_choose_both_stock_and_float_decision_ar)
                        return@PosPrimaryButton
                    }
                    localProblem = null
                    showMigrationModal = false
                    controller.completeOpening(
                        token,
                        stockExplicitZero = stockChoice == "ZERO",
                        floatExplicitZero = floatChoice == "ZERO",
                    )
                },
                enabled = state.canMutate && confirmed && stockChoice != null && floatChoice != null &&
                    (stockChoice == "ZERO" || state.openingStockRows.isNotEmpty()) &&
                    (floatChoice == "ZERO" || state.openingFloatRows.isNotEmpty()),
                glyph = Glyph.CHECK,
            )
        }
    }
}

@Composable
private fun CatalogRowCard(row: LocalSetupCatalogRow, enabled: Boolean, remove: () -> Unit) {
    ReferenceRow(
        row.sourceId,
        posText(Res.string.pos_setup_sku_en, Res.string.pos_setup_sku_ar, row.skuId.value),
        posText(Res.string.pos_setup_operation_25afec_en, Res.string.pos_setup_operation_25afec_ar, row.catalogOperationId.value),
        enabled = enabled,
        remove = remove,
    )
}

@Composable
private fun ReferenceRow(sourceId: DomainId, first: String, second: String, enabled: Boolean, remove: () -> Unit) {
    Surface(shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Outline)) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    posText(Res.string.pos_setup_source_en, Res.string.pos_setup_source_ar, BilingualRtlFormatting.isolateCode(sourceId.value)),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    BilingualRtlFormatting.isolateCode(first),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    BilingualRtlFormatting.isolateCode(second),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_setup_remove_en, Res.string.pos_setup_remove_ar),
                onClick = remove,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun RecordedNotice(result: LocalSetupMutationResult.Recorded) {
    val language = LocalAppLanguage.current
    Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    posText(Res.string.pos_setup_terminal_original_result_retained_en, Res.string.pos_setup_terminal_original_result_retained_ar),
                    caution = !result.committed,
                )
                val recordedEntries = buildList {
                    add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), result.operationId.value))
                    result.rowId?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_row_en, Res.string.pos_setup_row_ar), it.value)) }
                    result.manifestDigest?.let { add(PosTechnicalDetailEntry(posText(Res.string.pos_setup_manifest_digest_en, Res.string.pos_setup_manifest_digest_ar), it)) }
                }
                SetupInfoDetailsButton(
                    title = posText(Res.string.pos_w18_stp_recorded_details_title_en, Res.string.pos_w18_stp_recorded_details_title_ar),
                    entries = recordedEntries,
                )
            }
            ReviewField(posText(Res.string.pos_setup_code_en, Res.string.pos_setup_code_ar), humanClosureCode(result.code), code = false)
            if (result.rowCount > 0) ReviewField(posText(Res.string.pos_setup_rows_en, Res.string.pos_setup_rows_ar), language.digits(result.rowCount.toString()), code = false)
        }
    }
}

@Composable
private fun humanClosurePhase(rawPhase: String): String = when (rawPhase.trim().uppercase()) {
    "STAGED", "PREPARED" -> posText(Res.string.pos_w19_stp_closure_phase_staged_en, Res.string.pos_w19_stp_closure_phase_staged_ar)
    "SUBMITTED", "IN_FLIGHT", "DISPATCHED" -> posText(Res.string.pos_w19_stp_closure_phase_submitted_en, Res.string.pos_w19_stp_closure_phase_submitted_ar)
    "RECORDED", "RECORDED_UNACKNOWLEDGED", "ACKNOWLEDGED", "APPLIED" -> posText(Res.string.pos_w19_stp_closure_phase_recorded_en, Res.string.pos_w19_stp_closure_phase_recorded_ar)
    else -> posText(Res.string.pos_w19_stp_closure_phase_unresolved_en, Res.string.pos_w19_stp_closure_phase_unresolved_ar)
}

@Composable
private fun humanClosureCode(rawCode: String): String {
    val upper = rawCode.trim().uppercase()
    return when {
        upper.isEmpty() -> posText(Res.string.pos_w19_stp_closure_code_pending_en, Res.string.pos_w19_stp_closure_code_pending_ar)
        "ALREADY" in upper || "DUPLICATE" in upper -> posText(Res.string.pos_w19_stp_closure_code_already_en, Res.string.pos_w19_stp_closure_code_already_ar)
        "APPLIED" in upper || "RECORDED" in upper || "COMMITTED" in upper || "OK" == upper -> posText(Res.string.pos_w19_stp_closure_code_applied_en, Res.string.pos_w19_stp_closure_code_applied_ar)
        "REJECT" in upper || "DENIED" in upper || "INVALID" in upper || "CONFLICT" in upper -> posText(Res.string.pos_w19_stp_closure_code_rejected_en, Res.string.pos_w19_stp_closure_code_rejected_ar)
        else -> posText(Res.string.pos_w19_stp_closure_code_pending_en, Res.string.pos_w19_stp_closure_code_pending_ar)
    }
}

@Composable
private fun CheckBoxRow(checked: Boolean, label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    PosCheckboxRow(
        label = label,
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
private fun SetupTextField(label: String, value: String, onChange: (String) -> Unit, enabled: Boolean = true) {
    PosTextField(
        value = value,
        label = label,
        onChange = onChange,
        enabled = enabled,
    )
}

private fun parseCatalogRow(source: String, sku: String, operation: String): LocalSetupCatalogRow? = try {
    LocalSetupCatalogRow(DomainId(source.trim()), DomainId(sku.trim()), OperationId(operation.trim()))
} catch (_: IllegalArgumentException) { null }

private fun parseStockRow(source: String, receipt: String, operation: String): LocalSetupOpeningStockRow? = try {
    LocalSetupOpeningStockRow(DomainId(source.trim()), DomainId(receipt.trim()), OperationId(operation.trim()))
} catch (_: IllegalArgumentException) { null }

private fun parseFloatRow(source: String, session: String, operation: String): LocalSetupOpeningFloatRow? = try {
    LocalSetupOpeningFloatRow(DomainId(source.trim()), DomainId(session.trim()), OperationId(operation.trim()))
} catch (_: IllegalArgumentException) { null }

private fun money(minor: Long, currency: String, language: AppLanguage): String {
    val parsedCurrency = Currency.entries.firstOrNull { it.name.equals(currency.trim(), ignoreCase = true) }
        ?: Currency.EGP
    return formatMoneyGrouped(Money(parsedCurrency, minor), language)
}

@Composable
private fun availabilityText(value: LocalSetupClosureAvailability): String = when (value) {
    LocalSetupClosureAvailability.AVAILABLE -> ""
    LocalSetupClosureAvailability.NOT_CONFIGURED -> posText(Res.string.pos_setup_the_installed_setup_closure_provider_en, Res.string.pos_setup_the_installed_setup_closure_provider_ar)
    LocalSetupClosureAvailability.NOT_IMPLEMENTED -> posText(Res.string.pos_setup_this_connection_does_not_install_the_en, Res.string.pos_setup_this_connection_does_not_install_the_ar)
}

@Composable
private fun prerequisiteName(kind: LocalSetupPrerequisiteKind): String = when (kind) {
    LocalSetupPrerequisiteKind.NATIVE_INSTALLATION_SETTLEMENT -> posText(Res.string.pos_setup_native_installation_settlement_en, Res.string.pos_setup_native_installation_settlement_ar)
    LocalSetupPrerequisiteKind.REQUIRED_CONFIGURATION -> posText(Res.string.pos_setup_required_configuration_en, Res.string.pos_setup_required_configuration_ar)
    LocalSetupPrerequisiteKind.CATALOG_IMPORT_SETTLEMENT -> posText(Res.string.pos_setup_catalog_import_settlement_en, Res.string.pos_setup_catalog_import_settlement_ar)
    LocalSetupPrerequisiteKind.OPENING_SETTLEMENT -> posText(Res.string.pos_setup_opening_settlement_en, Res.string.pos_setup_opening_settlement_ar)
}

@Composable
private fun operationName(kind: LocalSetupOperationKind): String = when (kind) {
    LocalSetupOperationKind.ACKNOWLEDGE -> posText(Res.string.pos_setup_delivery_acknowledgement_en, Res.string.pos_setup_delivery_acknowledgement_ar)
    LocalSetupOperationKind.GO_LIVE -> posText(Res.string.pos_setup_responsible_go_live_en, Res.string.pos_setup_responsible_go_live_ar)
    LocalSetupOperationKind.CONFIGURATION -> posText(Res.string.pos_setup_configuration_checkpoint_en, Res.string.pos_setup_configuration_checkpoint_ar)
    LocalSetupOperationKind.CATALOG_IMPORT_ROW -> posText(Res.string.pos_setup_catalog_import_row_en, Res.string.pos_setup_catalog_import_row_ar)
    LocalSetupOperationKind.CATALOG_IMPORT_COMPLETE -> posText(Res.string.pos_setup_catalog_import_completion_en, Res.string.pos_setup_catalog_import_completion_ar)
    LocalSetupOperationKind.OPENING_STOCK_ROW -> posText(Res.string.pos_setup_opening_stock_row_en, Res.string.pos_setup_opening_stock_row_ar)
    LocalSetupOperationKind.OPENING_FLOAT_ROW -> posText(Res.string.pos_setup_opening_float_row_en, Res.string.pos_setup_opening_float_row_ar)
    LocalSetupOperationKind.OPENING_COMPLETE -> posText(Res.string.pos_setup_opening_completion_en, Res.string.pos_setup_opening_completion_ar)
    LocalSetupOperationKind.UNKNOWN -> posText(Res.string.pos_setup_setup_original_en, Res.string.pos_setup_setup_original_ar)
}
