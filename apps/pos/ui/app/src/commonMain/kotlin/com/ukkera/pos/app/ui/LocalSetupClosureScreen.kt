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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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

private val COMMON_IANA_TIMEZONES: List<Pair<String, String>> = listOf(
    "Africa/Cairo" to "UTC+02:00 / Cairo",
    "Asia/Riyadh" to "UTC+03:00 / Riyadh",
    "Asia/Dubai" to "UTC+04:00 / Dubai",
    "Asia/Kuwait" to "UTC+03:00 / Kuwait",
    "Asia/Qatar" to "UTC+03:00 / Doha",
    "Asia/Bahrain" to "UTC+03:00 / Manama",
    "Asia/Muscat" to "UTC+04:00 / Muscat",
    "Asia/Amman" to "UTC+03:00 / Amman",
    "Asia/Beirut" to "UTC+02:00 / Beirut",
    "Asia/Baghdad" to "UTC+03:00 / Baghdad",
    "Africa/Casablanca" to "UTC+01:00 / Casablanca",
    "Africa/Tunis" to "UTC+01:00 / Tunis",
    "Africa/Algiers" to "UTC+01:00 / Algiers",
    "Africa/Tripoli" to "UTC+02:00 / Tripoli",
    "Africa/Khartoum" to "UTC+02:00 / Khartoum",
    "Europe/London" to "UTC+00:00 / London",
    "Europe/Paris" to "UTC+01:00 / Paris",
    "Europe/Berlin" to "UTC+01:00 / Berlin",
    "Europe/Istanbul" to "UTC+03:00 / Istanbul",
    "America/New_York" to "UTC-05:00 / New York",
    "America/Chicago" to "UTC-06:00 / Chicago",
    "America/Los_Angeles" to "UTC-08:00 / Los Angeles",
    "Asia/Singapore" to "UTC+08:00 / Singapore",
    "UTC" to "UTC+00:00 / Coordinated Universal Time",
)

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
                                OutlinedButton(
                                    onClick = { controller.loadCheckpoints(token) },
                                    enabled = !state.busy,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget().testTag(PosTestTags.SETUP_CLOSURE_REFRESH_BUTTON),
                                ) {
                                    Text(posText(Res.string.pos_setup_reload_checkpoints_and_saved_rows_en, Res.string.pos_setup_reload_checkpoints_and_saved_rows_ar))
                                }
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
                        item { SetupChecklistSection(runtime, state, token) }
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
        OutlinedButton(
            onClick = { controller.refresh(token) },
            enabled = !state.busy,
            modifier = Modifier.touchTarget().testTag(PosTestTags.SETUP_CLOSURE_REFRESH_BUTTON),
        ) {
            Text(posText(Res.string.pos_setup_reload_protected_reads_en, Res.string.pos_setup_reload_protected_reads_ar))
        }
    }
}

/** Unified interactive Setup Checklist combining step status pills with direct destination links. */
@Composable
private fun SetupChecklistSection(
    runtime: UkkeraRuntime,
    state: LocalSetupClosureState,
    token: NavigationToken,
) {
    val prerequisitesByKind = remember(state.result) {
        state.result?.prerequisites?.associateBy { it.kind }.orEmpty()
    }
    PosCard {
        CardHeading(
            title = posText(Res.string.pos_w12_b6_adm_setup_checklist_title_en, Res.string.pos_w12_b6_adm_setup_checklist_title_ar),
            subtitle = posText(Res.string.pos_w12_b6_adm_setup_checklist_sub_en, Res.string.pos_w12_b6_adm_setup_checklist_sub_ar),
        )
        val nativePrereq = prerequisitesByKind[LocalSetupPrerequisiteKind.NATIVE_INSTALLATION_SETTLEMENT]
        if (nativePrereq != null) {
            SetupChecklistRow(
                title = prerequisiteName(LocalSetupPrerequisiteKind.NATIVE_INSTALLATION_SETTLEMENT),
                subtitle = nativePrereq.binding,
                settled = nativePrereq.settled,
                onClick = null,
            )
        }
        val configPrereq = prerequisitesByKind[LocalSetupPrerequisiteKind.REQUIRED_CONFIGURATION]
        SetupChecklistRow(
            title = posText(Res.string.pos_workflow_setup_tab_config_en, Res.string.pos_workflow_setup_tab_config_ar),
            subtitle = configPrereq?.binding,
            settled = configPrereq?.settled,
            onClick = { runtime.navigate(NavigationAction.Push(AppRoute.SetupConfiguration), token) },
        )
        val importPrereq = prerequisitesByKind[LocalSetupPrerequisiteKind.CATALOG_IMPORT_SETTLEMENT]
        SetupChecklistRow(
            title = posText(Res.string.pos_workflow_setup_tab_import_en, Res.string.pos_workflow_setup_tab_import_ar),
            subtitle = importPrereq?.binding,
            settled = importPrereq?.settled,
            onClick = { runtime.navigate(NavigationAction.Push(AppRoute.SetupCatalogImport), token) },
        )
        val openingPrereq = prerequisitesByKind[LocalSetupPrerequisiteKind.OPENING_SETTLEMENT]
        SetupChecklistRow(
            title = posText(Res.string.pos_workflow_setup_tab_opening_en, Res.string.pos_workflow_setup_tab_opening_ar),
            subtitle = openingPrereq?.binding,
            settled = openingPrereq?.settled,
            onClick = { runtime.navigate(NavigationAction.Push(AppRoute.SetupOpening), token) },
        )
    }
}

@Composable
private fun SetupChecklistRow(
    title: String,
    subtitle: String?,
    settled: Boolean?,
    onClick: (() -> Unit)?,
) {
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = RoundedCornerShape(12.dp),
        color = SurfaceSubtle,
        border = BorderStroke(1.dp, Outline),
        modifier = Modifier.fillMaxWidth().touchTarget(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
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
            if (onClick != null) {
                PosIcon(Glyph.CHEVRON_RIGHT, tint = Muted, modifier = Modifier.size(18.dp))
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
    SectionHeading(posText(Res.string.pos_setup_voluntary_delivery_acknowledgement_en, Res.string.pos_setup_voluntary_delivery_acknowledgement_ar))
    if (ack == null) {
        Notice(posText(Res.string.pos_setup_this_records_product_acknowledgement_en, Res.string.pos_setup_this_records_product_acknowledgement_ar))
        CheckBoxRow(
            checked = ackConfirmed,
            label = posText(Res.string.pos_setup_i_voluntarily_confirm_delivery_of_th_en, Res.string.pos_setup_i_voluntarily_confirm_delivery_of_th_ar),
            enabled = state.canMutate,
        ) { ackConfirmed = it }
        // Optional step: opening the branch below is this screen's one primary action.
        OutlinedButton(
            onClick = { controller.acknowledge(token) },
            enabled = state.canMutate && ackConfirmed && state.acknowledgeOperation == null,
            modifier = Modifier.touchTarget(),
        ) { Text(posText(Res.string.pos_setup_acknowledge_saved_result_delivery_en, Res.string.pos_setup_acknowledge_saved_result_delivery_ar)) }
        if (!state.busy) {
            state.acknowledgeOperation?.let {
                Notice(posText(Res.string.pos_setup_an_unresolved_acknowledgement_origin_en, Res.string.pos_setup_an_unresolved_acknowledgement_origin_ar, it.value), caution = true, code = "POS-SET-050", screen = "setup.closure.screen")
            }
        }
    } else {
        Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(posText(Res.string.pos_setup_delivery_acknowledged_en, Res.string.pos_setup_delivery_acknowledged_ar))
                ReviewField(posText(Res.string.pos_setup_acknowledged_at_utc_en, Res.string.pos_setup_acknowledged_at_utc_ar), formatDisplayDateTime(ack.acknowledgedAt.canonicalString(), LocalAppLanguage.current), code = false)
                ExpandableDetailsSection(
                    title = posText(Res.string.pos_w12_b6_adm_technical_details_en, Res.string.pos_w12_b6_adm_technical_details_ar),
                    initiallyExpanded = false,
                ) {
                    ReviewField(posText(Res.string.pos_setup_actor_en, Res.string.pos_setup_actor_ar), ack.actorId.value)
                    ReviewField(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), ack.operationId.value)
                    ReviewField(posText(Res.string.pos_admin_policy_revision_en, Res.string.pos_admin_policy_revision_ar), ack.policyRevision.value.toString())
                }
            }
        }
    }
    val goLive = result?.goLive
    var goLiveConfirmed by remember(result?.original?.installationId, goLive?.operationId) { mutableStateOf(false) }
    SectionHeading(posText(Res.string.pos_setup_responsible_business_go_live_en, Res.string.pos_setup_responsible_business_go_live_ar))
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
            label = posText(Res.string.pos_setup_i_am_the_responsible_current_local_a_en, Res.string.pos_setup_i_am_the_responsible_current_local_a_ar),
            enabled = state.canMutate && prerequisitesReady,
        ) { goLiveConfirmed = it }
        Button(
            onClick = { controller.goLive(token) },
            enabled = state.canMutate && prerequisitesReady && goLiveConfirmed && state.goLiveOperation == null,
            modifier = Modifier.touchTarget(),
        ) { Text(posText(Res.string.pos_setup_record_responsible_go_live_en, Res.string.pos_setup_record_responsible_go_live_ar)) }
        if (!state.busy) {
            state.goLiveOperation?.let {
                Notice(posText(Res.string.pos_setup_an_unresolved_go_live_original_is_re_en, Res.string.pos_setup_an_unresolved_go_live_original_is_re_ar, it.value), caution = true, code = "POS-SET-048", screen = "setup.closure.screen")
            }
        }
    } else {
        Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(posText(Res.string.pos_setup_business_go_live_recorded_en, Res.string.pos_setup_business_go_live_recorded_ar))
                ReviewField(posText(Res.string.pos_setup_occurred_at_utc_en, Res.string.pos_setup_occurred_at_utc_ar), formatDisplayDateTime(goLive.occurredAt.canonicalString(), LocalAppLanguage.current), code = false)
                Notice(posText(Res.string.pos_setup_this_is_a_local_responsible_business_en, Res.string.pos_setup_this_is_a_local_responsible_business_ar))
                ExpandableDetailsSection(
                    title = posText(Res.string.pos_w12_b6_adm_technical_details_en, Res.string.pos_w12_b6_adm_technical_details_ar),
                    initiallyExpanded = false,
                ) {
                    ReviewField(posText(Res.string.pos_setup_responsible_actor_en, Res.string.pos_setup_responsible_actor_ar), goLive.actorId.value)
                    ReviewField(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), goLive.operationId.value)
                    ReviewField(posText(Res.string.pos_admin_policy_revision_en, Res.string.pos_admin_policy_revision_ar), goLive.policyRevision.value.toString())
                }
            }
        }
    }
}

@Composable
private fun OriginalCard(result: LocalSetupResultView) {
    val original = result.original
    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPill(posText(Res.string.pos_setup_protected_saved_original_en, Res.string.pos_setup_protected_saved_original_ar))
                if (!original.nativeSettlement) {
                    StatusPill(
                        posText(Res.string.pos_setup_native_settlement_unavailable_en, Res.string.pos_setup_native_settlement_unavailable_ar),
                        caution = true,
                    )
                }
            }
            ReviewField(
                posText(Res.string.pos_setup_installed_at_utc_en, Res.string.pos_setup_installed_at_utc_ar),
                formatDisplayDateTime(original.installedAt.canonicalString(), LocalAppLanguage.current),
                code = false,
            )
            ExpandableDetailsSection(
                title = posText(Res.string.pos_admin_cryptographic_proof_details_en, Res.string.pos_admin_cryptographic_proof_details_ar),
                initiallyExpanded = false,
            ) {
                ReviewField(posText(Res.string.pos_setup_installation_en, Res.string.pos_setup_installation_ar), original.installationId.value)
                ReviewField(posText(Res.string.pos_admin_original_request_en, Res.string.pos_admin_original_request_ar), original.originalRequestId.value)
                ReviewField(posText(Res.string.pos_setup_issued_attempt_en, Res.string.pos_setup_issued_attempt_ar), original.issuedAttemptId.value)
                ReviewField(posText(Res.string.pos_setup_attempt_sequence_en, Res.string.pos_setup_attempt_sequence_ar), original.attemptSequence.toString())
                ReviewField(posText(Res.string.pos_setup_definition_digest_en, Res.string.pos_setup_definition_digest_ar), original.definitionDigest)
                ReviewField(posText(Res.string.pos_setup_genesis_digest_en, Res.string.pos_setup_genesis_digest_ar), original.genesisDigest)
                ReviewField(posText(Res.string.pos_setup_receipt_digest_en, Res.string.pos_setup_receipt_digest_ar), original.receiptDigest)
                ReviewField(posText(Res.string.pos_setup_current_authority_epoch_en, Res.string.pos_setup_current_authority_epoch_ar), original.currentAuthorityEpoch.value.toString())
            }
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
        Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Outline)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(operationName(entry.kind), style = MaterialTheme.typography.titleMedium)
                ReviewField(posText(Res.string.pos_setup_original_operation_en, Res.string.pos_setup_original_operation_ar), entry.operationId.value)
                ReviewField(posText(Res.string.pos_setup_phase_en, Res.string.pos_setup_phase_ar), entry.phase)
                if (entry.recorded) ReviewField(posText(Res.string.pos_setup_retained_result_en, Res.string.pos_setup_retained_result_ar), entry.recordedCode.orEmpty())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { controller.lookup(token, entry.operationId) },
                        enabled = !state.busy, modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_setup_look_up_same_original_en, Res.string.pos_setup_look_up_same_original_ar))
                    }
                    if (!entry.recorded) OutlinedButton(onClick = { controller.resume(token, entry.operationId) },
                        enabled = !state.busy, modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_setup_resume_same_original_en, Res.string.pos_setup_resume_same_original_ar))
                    }
                    if (entry.recorded) OutlinedButton(onClick = { controller.acknowledgeRecorded(token, entry.operationId) },
                        enabled = !state.busy, modifier = Modifier.touchTarget()) {
                        Text(posText(Res.string.pos_setup_archive_reviewed_result_en, Res.string.pos_setup_archive_reviewed_result_ar))
                    }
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
            StatusPill(posText(Res.string.pos_setup_configuration_checkpoint_recorded_en, Res.string.pos_setup_configuration_checkpoint_recorded_ar))
            ReviewField(posText(Res.string.pos_setup_currency_en, Res.string.pos_setup_currency_ar), configuration.currency, code = false)
            ReviewField(posText(Res.string.pos_w12_b6_adm_timezone_label_en, Res.string.pos_w12_b6_adm_timezone_label_ar), configuration.timeZone, code = false)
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
            ReviewField(posText(Res.string.pos_setup_applied_activity_en, Res.string.pos_setup_applied_activity_ar), configuration.activities.joinToString(", "), code = false)
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b6_adm_technical_details_en, Res.string.pos_w12_b6_adm_technical_details_ar),
                initiallyExpanded = false,
            ) {
                ReviewField(posText(Res.string.pos_setup_revision_en, Res.string.pos_setup_revision_ar), configuration.revision.value.toString())
                ReviewField(posText(Res.string.pos_setup_recorded_by_en, Res.string.pos_setup_recorded_by_ar), configuration.actorId.value)
                ReviewField(posText(Res.string.pos_setup_recorded_at_utc_en, Res.string.pos_setup_recorded_at_utc_ar), configuration.recordedAt.toString())
                ReviewField(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), configuration.operationId.value)
            }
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
    val timeZoneOptions = remember {
        COMMON_IANA_TIMEZONES.map { (zoneId, subtitle) ->
            PosDropdownOption(
                value = zoneId,
                label = zoneId,
                subtitle = subtitle,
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
            StatusPill(
                if (completed.explicitNoImport) posText(Res.string.pos_setup_explicit_no_import_recorded_en, Res.string.pos_setup_explicit_no_import_recorded_ar)
                else posText(Res.string.pos_setup_declared_catalog_manifest_settled_en, Res.string.pos_setup_declared_catalog_manifest_settled_ar),
                info = completed.explicitNoImport,
            )
            ReviewField(posText(Res.string.pos_setup_rows_en, Res.string.pos_setup_rows_ar), language.digits(completed.rowCount.toString()), code = false)
            ReviewField(posText(Res.string.pos_setup_recorded_at_utc_en, Res.string.pos_setup_recorded_at_utc_ar), formatDisplayDateTime(completed.recordedAt.canonicalString(), language), code = false)
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b6_adm_technical_details_en, Res.string.pos_w12_b6_adm_technical_details_ar),
                initiallyExpanded = false,
            ) {
                ReviewField(posText(Res.string.pos_setup_manifest_digest_en, Res.string.pos_setup_manifest_digest_ar), completed.manifestDigest ?: posText(Res.string.pos_setup_none_explicit_no_import_en, Res.string.pos_setup_none_explicit_no_import_ar))
                ReviewField(posText(Res.string.pos_setup_input_manifest_digest_en, Res.string.pos_setup_input_manifest_digest_ar), completed.inputManifestDigest ?: posText(Res.string.pos_setup_none_en, Res.string.pos_setup_none_ar))
                ReviewField(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), completed.operationId.value)
            }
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
    }

    // Raw-UUID migration manifest quarantined inside a collapsed support-only disclosure
    ExpandableDetailsSection(
        title = posText(Res.string.pos_w12_b6_adm_adv_migration_title_en, Res.string.pos_w12_b6_adm_adv_migration_title_ar),
        subtitle = posText(Res.string.pos_w12_b6_adm_adv_migration_sub_en, Res.string.pos_w12_b6_adm_adv_migration_sub_ar),
        initiallyExpanded = false,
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
            OutlinedButton(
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
                modifier = Modifier.touchTarget(),
            ) { Text(posText(Res.string.pos_setup_add_already_retained_reference_only_en, Res.string.pos_setup_add_already_retained_reference_only_ar)) }
            Button(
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
                modifier = Modifier.touchTarget(),
            ) { Text(posText(Res.string.pos_setup_record_new_catalog_row_en, Res.string.pos_setup_record_new_catalog_row_ar)) }
        }
        if (state.catalogRows.isEmpty()) {
            Notice(posText(Res.string.pos_setup_a_declared_manifest_needs_at_least_o_en, Res.string.pos_setup_a_declared_manifest_needs_at_least_o_ar), info = true, screen = "setup.closure.import")
        }
        CheckBoxRow(
            checked = confirmedManifest,
            label = posText(Res.string.pos_setup_i_confirm_the_exact_count_digest_and_en, Res.string.pos_setup_i_confirm_the_exact_count_digest_and_ar),
            enabled = state.canMutate && state.catalogRows.isNotEmpty(),
        ) { confirmedManifest = it }
        Button(
            onClick = {
                localProblem = null
                controller.completeCatalogImport(token, explicitNoImport = false)
            },
            enabled = state.canMutate && confirmedManifest && state.catalogRows.isNotEmpty(),
            modifier = Modifier.touchTarget(),
        ) { Text(posText(Res.string.pos_setup_complete_catalog_import_checkpoint_en, Res.string.pos_setup_complete_catalog_import_checkpoint_ar)) }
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
        val pickerOptions = remember(skuChoices, language) {
            skuChoices.map { ch ->
                PosPickerOption(
                    id = ch.reference.id.value,
                    value = ch.reference.id,
                    title = language.text(ch.label),
                    subtitle = BilingualRtlFormatting.isolateCode("…${ch.reference.id.value.takeLast(8)}"),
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
            StatusPill(posText(Res.string.pos_setup_opening_checkpoint_recorded_en, Res.string.pos_setup_opening_checkpoint_recorded_ar))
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
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b6_adm_technical_details_en, Res.string.pos_w12_b6_adm_technical_details_ar),
                initiallyExpanded = false,
            ) {
                ReviewField(posText(Res.string.pos_setup_stock_manifest_digest_en, Res.string.pos_setup_stock_manifest_digest_ar), completed.stockManifestDigest ?: posText(Res.string.pos_setup_none_explicit_zero_en, Res.string.pos_setup_none_explicit_zero_ar))
                ReviewField(posText(Res.string.pos_setup_float_manifest_digest_en, Res.string.pos_setup_float_manifest_digest_ar), completed.floatManifestDigest ?: posText(Res.string.pos_setup_none_explicit_zero_en, Res.string.pos_setup_none_explicit_zero_ar))
                ReviewField(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), completed.operationId.value)
                ReviewField(posText(Res.string.pos_setup_recorded_at_utc_en, Res.string.pos_setup_recorded_at_utc_ar), completed.recordedAt.toString())
            }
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
    }

    // All 6 raw Opening UUID inputs quarantined inside a collapsed support-only disclosure
    ExpandableDetailsSection(
        title = posText(Res.string.pos_w12_b6_adm_adv_migration_title_en, Res.string.pos_w12_b6_adm_adv_migration_title_ar),
        subtitle = posText(Res.string.pos_w12_b6_adm_adv_migration_sub_en, Res.string.pos_w12_b6_adm_adv_migration_sub_ar),
        initiallyExpanded = false,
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
            OutlinedButton(
                onClick = {
                    val row = parseStockRow(stockSource, stockReceipt, stockOperation)
                    if (row == null) localProblem = posLocalText(Res.string.pos_setup_enter_exact_stock_source_receipt_and_en, Res.string.pos_setup_enter_exact_stock_source_receipt_and_ar)
                    else { localProblem = null; controller.addOpeningStockReference(token, row) }
                },
                enabled = state.canMutate,
                modifier = Modifier.touchTarget(),
            ) { Text(posText(Res.string.pos_setup_add_retained_stock_reference_only_en, Res.string.pos_setup_add_retained_stock_reference_only_ar)) }
            Button(
                onClick = {
                    val row = parseStockRow(stockSource, stockReceipt, stockOperation)
                    if (row == null) localProblem = posLocalText(Res.string.pos_setup_enter_exact_stock_source_receipt_and_en, Res.string.pos_setup_enter_exact_stock_source_receipt_and_ar)
                    else { localProblem = null; controller.recordOpeningStockRow(token, row) }
                },
                enabled = state.canMutate && state.openingStockOperation == null,
                modifier = Modifier.touchTarget(),
            ) { Text(posText(Res.string.pos_setup_record_new_stock_row_en, Res.string.pos_setup_record_new_stock_row_ar)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = stockChoice == "DECLARED",
                onClick = { stockChoice = "DECLARED" },
                label = { Text(posText(Res.string.pos_setup_declared_stock_en, Res.string.pos_setup_declared_stock_ar, state.openingStockRows.size)) },
                modifier = Modifier.touchTarget(),
            )
            FilterChip(
                selected = stockChoice == "ZERO",
                onClick = { stockChoice = "ZERO" },
                label = { Text(posText(Res.string.pos_setup_no_opening_stock_explicit_zero_en, Res.string.pos_setup_no_opening_stock_explicit_zero_ar)) },
                modifier = Modifier.touchTarget(),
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
            OutlinedButton(
                onClick = {
                    val row = parseFloatRow(floatSource, floatSession, floatOperation)
                    if (row == null) localProblem = posLocalText(Res.string.pos_setup_enter_exact_float_source_cash_sessio_en, Res.string.pos_setup_enter_exact_float_source_cash_sessio_ar)
                    else { localProblem = null; controller.addOpeningFloatReference(token, row) }
                },
                enabled = state.canMutate,
                modifier = Modifier.touchTarget(),
            ) { Text(posText(Res.string.pos_setup_add_retained_float_reference_only_en, Res.string.pos_setup_add_retained_float_reference_only_ar)) }
            Button(
                onClick = {
                    val row = parseFloatRow(floatSource, floatSession, floatOperation)
                    if (row == null) localProblem = posLocalText(Res.string.pos_setup_enter_exact_float_source_cash_sessio_en, Res.string.pos_setup_enter_exact_float_source_cash_sessio_ar)
                    else { localProblem = null; controller.recordOpeningFloatRow(token, row) }
                },
                enabled = state.canMutate && state.openingFloatOperation == null,
                modifier = Modifier.touchTarget(),
            ) { Text(posText(Res.string.pos_setup_record_new_float_row_en, Res.string.pos_setup_record_new_float_row_ar)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = floatChoice == "DECLARED",
                onClick = { floatChoice = "DECLARED" },
                label = { Text(posText(Res.string.pos_setup_declared_float_en, Res.string.pos_setup_declared_float_ar, state.openingFloatRows.size)) },
                modifier = Modifier.touchTarget(),
            )
            FilterChip(
                selected = floatChoice == "ZERO",
                onClick = { floatChoice = "ZERO" },
                label = { Text(posText(Res.string.pos_setup_no_opening_float_explicit_zero_en, Res.string.pos_setup_no_opening_float_explicit_zero_ar)) },
                modifier = Modifier.touchTarget(),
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
        Button(
            onClick = {
                if (stockChoice == null || floatChoice == null) {
                    localProblem = posLocalText(Res.string.pos_setup_choose_both_stock_and_float_decision_en, Res.string.pos_setup_choose_both_stock_and_float_decision_ar)
                    return@Button
                }
                localProblem = null
                controller.completeOpening(
                    token,
                    stockExplicitZero = stockChoice == "ZERO",
                    floatExplicitZero = floatChoice == "ZERO",
                )
            },
            enabled = state.canMutate && confirmed && stockChoice != null && floatChoice != null &&
                (stockChoice == "ZERO" || state.openingStockRows.isNotEmpty()) &&
                (floatChoice == "ZERO" || state.openingFloatRows.isNotEmpty()),
            modifier = Modifier.touchTarget(),
        ) { Text(posText(Res.string.pos_setup_complete_opening_checkpoint_en, Res.string.pos_setup_complete_opening_checkpoint_ar)) }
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
                Text(posText(Res.string.pos_setup_source_en, Res.string.pos_setup_source_ar, sourceId.value), style = MaterialTheme.typography.bodyMedium)
                Text(first, style = MaterialTheme.typography.bodySmall, color = Muted)
                Text(second, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            OutlinedButton(onClick = remove, enabled = enabled, modifier = Modifier.touchTarget()) {
                Text(posText(Res.string.pos_setup_remove_en, Res.string.pos_setup_remove_ar))
            }
        }
    }
}

@Composable
private fun RecordedNotice(result: LocalSetupMutationResult.Recorded) {
    Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusPill(
                posText(Res.string.pos_setup_terminal_original_result_retained_en, Res.string.pos_setup_terminal_original_result_retained_ar),
                caution = !result.committed,
            )
            ReviewField(posText(Res.string.pos_setup_code_en, Res.string.pos_setup_code_ar), result.code)
            if (result.rowCount > 0) ReviewField(posText(Res.string.pos_setup_rows_en, Res.string.pos_setup_rows_ar), result.rowCount.toString())
            ExpandableDetailsSection(
                title = posText(Res.string.pos_w12_b6_adm_technical_details_en, Res.string.pos_w12_b6_adm_technical_details_ar),
                initiallyExpanded = false,
            ) {
                ReviewField(posText(Res.string.pos_setup_operation_en, Res.string.pos_setup_operation_ar), result.operationId.value)
                result.rowId?.let { ReviewField(posText(Res.string.pos_setup_row_en, Res.string.pos_setup_row_ar), it.value) }
                result.manifestDigest?.let { ReviewField(posText(Res.string.pos_setup_manifest_digest_en, Res.string.pos_setup_manifest_digest_ar), it) }
            }
        }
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
