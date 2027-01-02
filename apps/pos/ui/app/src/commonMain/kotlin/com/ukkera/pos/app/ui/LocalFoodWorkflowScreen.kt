package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val FOOD_TABLE_UNAVAILABLE_PROBLEMS = setOf(
    LocalServiceProblem.UNAVAILABLE,
    LocalServiceProblem.FOOD_TARGET_UNAVAILABLE,
)

private val FOOD_COURSE_OPTIONS: List<Int?> = listOf(null, 1, 2, 3, 4)

private enum class FoodQuickAutoPhase { REQUESTED, CONFIRMED, STAGED, SUBMITTED, ACKNOWLEDGED }

private data class FoodQuickAutoRequest(
    val controller: LocalWorkflowController,
    val workflow: LocalWorkflow,
    val action: LocalAction,
    val phase: FoodQuickAutoPhase = FoodQuickAutoPhase.REQUESTED,
)

/**
 * Ephemeral UI-only auto-advance flag for 1-tap KDS Bump and 1-tap Fire Course.
 * Never holds business data, credentials, or domain grants; every step executes the
 * controller's real durable confirm -> stage -> submit -> acknowledge lifecycle and
 * immediately hands back to standard recovery UI on any rejection or uncertainty.
 */
private object FoodQuickAutoAdvance {
    private val mutableCurrent = MutableStateFlow<FoodQuickAutoRequest?>(null)
    val current: StateFlow<FoodQuickAutoRequest?> = mutableCurrent.asStateFlow()

    fun start(controller: LocalWorkflowController, workflow: LocalWorkflow, action: LocalAction) {
        mutableCurrent.value = FoodQuickAutoRequest(controller, workflow, action, FoodQuickAutoPhase.REQUESTED)
    }

    fun advance(expected: FoodQuickAutoRequest, nextPhase: FoodQuickAutoPhase) {
        if (mutableCurrent.value == expected) {
            mutableCurrent.value = expected.copy(phase = nextPhase)
        }
    }

    fun clearIf(controller: LocalWorkflowController) {
        if (mutableCurrent.value?.controller === controller) {
            mutableCurrent.value = null
        }
    }
}

private enum class KdsStatusFilter { ALL, QUEUED, PREPARING, READY }

/** Shared localized wrapper around [PosInfoDetailsButton] for Orders, Food, Floor & Retail Physical views. */
@Composable
internal fun PosLocalizedInfoButton(
    title: String,
    entries: List<PosTechnicalDetailEntry>,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    contentDescription: String? = null,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    PosInfoDetailsButton(
        title = title,
        entries = entries,
        subtitle = subtitle,
        closeLabel = posText(Res.string.pos_w18_food_info_close_en, Res.string.pos_w18_food_info_close_ar),
        copyLabel = posText(Res.string.pos_w18_food_info_copy_en, Res.string.pos_w18_food_info_copy_ar),
        copiedLabel = posText(Res.string.pos_w18_food_info_copied_en, Res.string.pos_w18_food_info_copied_ar),
        modifier = modifier,
        testTag = testTag,
        contentDescription = contentDescription,
        extraContent = extraContent,
    )
}

@Composable
internal fun recordValuesToDetailEntries(values: List<LocalRecordValue>): List<PosTechnicalDetailEntry> {
    val language = LocalAppLanguage.current
    return values.map { entry ->
        val raw = language.text(entry.value)
        PosTechnicalDetailEntry(
            label = language.text(entry.label),
            value = raw,
            monospace = entry.value.english == entry.value.arabic || raw.any { it.isDigit() },
        )
    }
}

@Composable
private fun checkReferenceEntries(
    check: LocalFoodUiCheck,
    financial: LocalFoodUiFinancial? = null,
): List<PosTechnicalDetailEntry> = buildList {
    add(PosTechnicalDetailEntry(foodCopy(FoodCopy.ORDER_ID), check.orderId.value))
    add(PosTechnicalDetailEntry(foodCopy(FoodCopy.OWNER_ID), check.ownerId.value))
    check.handoffId?.let { add(PosTechnicalDetailEntry(foodCopy(FoodCopy.HANDOFF_ID), it.value)) }
    check.recipientId?.let { add(PosTechnicalDetailEntry(foodCopy(FoodCopy.RECIPIENT_ID), it.value)) }
    check.collectionId?.let { add(PosTechnicalDetailEntry(foodCopy(FoodCopy.COLLECTION_ID), it.value)) }
    add(PosTechnicalDetailEntry(foodCopy(FoodCopy.ORDER_STORAGE), check.orderStorageRevision.value.toString()))
    financial?.let { fin ->
        if (check.collectionId != fin.collectionId) {
            add(PosTechnicalDetailEntry(foodCopy(FoodCopy.COLLECTION_ID), fin.collectionId.value))
        }
        add(PosTechnicalDetailEntry(foodCopy(FoodCopy.COLLECTION_REVISION), fin.collectionDomainRevision.value.toString()))
    }
}

@Composable
private fun portionReferenceEntries(portion: LocalFoodUiPortion): List<PosTechnicalDetailEntry> = listOf(
    PosTechnicalDetailEntry(
        posText(Res.string.pos_food_original_commercial_line_id_en, Res.string.pos_food_original_commercial_line_id_ar),
        portion.commercialLineId.value,
    ),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.PORTION_ID), portion.portionId.value),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.UNIT_ID), portion.quantity.unitId.value),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.PORTION_DOMAIN), portion.preparationDomainRevision.value.toString()),
)

@Composable
private fun taskReferenceEntries(task: LocalFoodUiTask): List<PosTechnicalDetailEntry> = listOf(
    PosTechnicalDetailEntry(foodCopy(FoodCopy.STATION_ID), task.stationId.value),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.TASK_ID), task.taskId.value),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.ORDER_ID), task.orderId.value),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.PORTION_ID), task.portionId.value),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.UNIT_ID), task.quantity.unitId.value),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.ORDER_STORAGE), task.orderStorageRevision.value.toString()),
    PosTechnicalDetailEntry(foodCopy(FoodCopy.PORTION_DOMAIN), task.preparationDomainRevision.value.toString()),
)

@Composable
private fun FoodQuickAutoAdvanceEffect(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
) {
    val activeReq by FoodQuickAutoAdvance.current.collectAsState()
    val req = activeReq?.takeIf { it.controller === controller }

    DisposableEffect(controller) {
        onDispose { FoodQuickAutoAdvance.clearIf(controller) }
    }

    LaunchedEffect(
        req,
        state.workflow,
        state.form,
        state.formFrozen,
        state.operation,
        state.operationId,
        state.recordedAcknowledged,
        state.working,
        state.readProblem,
        state.stageProblem,
        state.acknowledgementProblem,
        state.stageUncertain,
        state.issue,
        token,
    ) {
        val current = req ?: return@LaunchedEffect
        val aborted = state.workflow != current.workflow ||
            state.readProblem != null ||
            state.stageProblem != null ||
            state.acknowledgementProblem != null ||
            state.stageUncertain ||
            state.issue != null ||
            state.operation is LocalOperationResult.Unresolved ||
            (state.operation is LocalOperationResult.Recorded && state.operation.decision != LocalRecordedDecision.APPLIED) ||
            (state.form != null && state.form.descriptor.action != current.action)
        if (aborted) {
            FoodQuickAutoAdvance.clearIf(controller)
            return@LaunchedEffect
        }
        if (state.working) return@LaunchedEffect
        when (current.phase) {
            FoodQuickAutoPhase.REQUESTED -> {
                val form = state.form
                if (form != null && form.descriptor.action == current.action && !state.formFrozen && state.operationId == null) {
                    if (form.descriptor.confirmation != null && !form.confirmed) {
                        FoodQuickAutoAdvance.advance(current, FoodQuickAutoPhase.CONFIRMED)
                        controller.confirmForm(true, token)
                    } else {
                        FoodQuickAutoAdvance.advance(current, FoodQuickAutoPhase.STAGED)
                        controller.stage(token)
                    }
                }
            }
            FoodQuickAutoPhase.CONFIRMED -> {
                val form = state.form
                if (form != null && form.confirmed && !state.formFrozen && state.operationId == null) {
                    FoodQuickAutoAdvance.advance(current, FoodQuickAutoPhase.STAGED)
                    controller.stage(token)
                }
            }
            FoodQuickAutoPhase.STAGED -> {
                val pending = (state.operation as? LocalOperationResult.Pending)?.operation
                if (pending != null && pending.submitAllowed && pending.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                    FoodQuickAutoAdvance.advance(current, FoodQuickAutoPhase.SUBMITTED)
                    controller.submit(pending.operationId, token)
                }
            }
            FoodQuickAutoPhase.SUBMITTED -> {
                val recorded = state.operation as? LocalOperationResult.Recorded
                if (recorded != null && recorded.decision == LocalRecordedDecision.APPLIED && !state.recordedAcknowledged) {
                    FoodQuickAutoAdvance.advance(current, FoodQuickAutoPhase.ACKNOWLEDGED)
                    controller.acknowledgeRecorded(recorded.operationId, token)
                }
            }
            FoodQuickAutoPhase.ACKNOWLEDGED -> {
                if (state.operation == null || state.recordedAcknowledged) {
                    FoodQuickAutoAdvance.clearIf(controller)
                }
            }
        }
    }

    if (req != null) {
        StatusPill(
            text = posText(Res.string.pos_w12_b5_auto_submitting_en, Res.string.pos_w12_b5_auto_submitting_ar),
            info = true,
        )
    }
}

/**
 * Clean single-row header action bar for Dining & Kitchen views (matching Returns' `+ Start Return` pattern).
 * Eliminates persistent Level-2 horizontal chip sub-tab bars beneath the Orders [PosTabBar] while
 * keeping Dining `My Checks` primary with top-right action buttons (`Floors`, `Menu`, compact `More` menu,
 * `LiveSyncStatusPill`, and `ⓘ` diagnostics trigger).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodHeaderActionBar(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    sessionProblem: LocalServiceProblem? = null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val page = state.page?.food
    val isKitchen = state.workflow == LocalWorkflow.KITCHEN
    val browse = !state.working && state.form == null && !state.formFrozen &&
        (!controller.foodCashFinancialOnly || state.formInput == null)

    val diagnosticsTrigger: @Composable () -> Unit = {
        if (page != null) {
            val updatedTime = formatFoodObservedTime(page.observedAt)
            val revIso = BilingualRtlFormatting.isolateCode(page.branchRevision.value.toString())
            val diagTitle = if (isKitchen) {
                posResolvedText(language, Res.string.pos_food_station_controls_diagnostics_en, Res.string.pos_food_station_controls_diagnostics_ar)
            } else {
                posResolvedText(language, Res.string.pos_food_station_source_details_en, Res.string.pos_food_station_source_details_ar)
            }
            val diagSubtitle = posResolvedText(language, Res.string.pos_food_updated_lookup_source_controls_en, Res.string.pos_food_updated_lookup_source_controls_ar, updatedTime)
            val diagEntries = buildList {
                add(
                    PosTechnicalDetailEntry(
                        label = posResolvedText(language, Res.string.pos_food_updated_en, Res.string.pos_food_updated_ar, updatedTime),
                        value = page.branchRevision.value.toString(),
                    ),
                )
                if (isKitchen) {
                    val activeStationId = when (val query = page.query) {
                        is LocalFoodUiQuery.StationTasks -> query.stationId
                        is LocalFoodUiQuery.Task -> query.stationId
                        else -> null
                    }
                    activeStationId?.let { add(PosTechnicalDetailEntry(foodCopy(FoodCopy.STATION_ID), it.value)) }
                }
            }
            PosLocalizedInfoButton(
                title = diagTitle,
                subtitle = diagSubtitle,
                entries = diagEntries,
                testTag = if (isKitchen) "kitchen-station-diagnostics" else "food-station-source-details",
                extraContent = {
                    Text(
                        posResolvedText(language, Res.string.pos_food_updated_branch_revision_en, Res.string.pos_food_updated_branch_revision_ar, updatedTime, page.branchRevision.value, revIso),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                    if (isKitchen) {
                        Text(foodCopy(FoodCopy.STATION_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
                        if (state.form == null) {
                            KitchenStationLookupFields(state, controller, token, browse)
                        }
                    } else {
                        if (controller.foodCashFinancialOnly) {
                            Notice(posResolvedText(language, Res.string.pos_food_financial_accounting_only_apply_a_ge_en, Res.string.pos_food_financial_accounting_only_apply_a_ge_ar), info = true, screen = "food.diagnostics")
                        } else if (state.workflow == LocalWorkflow.FOOD && !controller.foodChecksOnly && !controller.foodTableAssignmentsOnly) {
                            Notice(foodCopy(FoodCopy.PAYMENT_HELD), info = true, screen = "food.diagnostics")
                        }
                        if (state.form == null) {
                            if (!controller.foodCashFinancialOnly || (state.formInput == null && !state.formFrozen)) {
                                if (controller.foodCashFinancialOnly) {
                                    FoodCashFinancialLookupFields(state, controller, token, browse)
                                } else {
                                    FoodExactLookupFields(state, controller, token, browse)
                                }
                            }
                        }
                    }
                },
            )
        }
    }

    if (controller.foodCashFinancialOnly) {
        val q = state.foodQuery
        val viewingPendingPayments = q is LocalFoodUiQuery.OwnPendingPayments
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                posText(Res.string.pos_w18_food_header_cash_checks_hint_en, Res.string.pos_w18_food_header_cash_checks_hint_ar),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (viewingPendingPayments) {
                    PosSecondaryButton(
                        text = foodCopy(FoodCopy.MY_CHECKS),
                        onClick = { controller.selectFood(LocalFoodUiQuery.MyChecks(), token) },
                        enabled = browse,
                        glyph = Glyph.BACK,
                    )
                } else {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_food_nav_pending_payments_en, Res.string.pos_food_nav_pending_payments_ar),
                        onClick = { controller.selectFood(LocalFoodUiQuery.OwnPendingPayments(), token) },
                        enabled = browse,
                        glyph = Glyph.WALLET,
                    )
                }
                LiveSyncStatusPill(
                    readProblem = state.readProblem,
                    sessionProblem = sessionProblem,
                    working = state.working,
                    onlineText = posText(Res.string.pos_workflow_live_auto_sync_en, Res.string.pos_workflow_live_auto_sync_ar),
                    wasOffline = state.reconnectingFromOffline,
                )
                diagnosticsTrigger()
            }
        }
        return
    }

    if (isKitchen) {
        val q = state.foodQuery
        val onStationsRoot = q is LocalFoodUiQuery.ConfiguredStations || q is LocalFoodUiQuery.StationLabel
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (onStationsRoot) {
                Text(
                    posText(Res.string.pos_w18_food_header_kitchen_hint_en, Res.string.pos_w18_food_header_kitchen_hint_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_food_stations_en, Res.string.pos_food_stations_ar),
                        onClick = { controller.selectFood(LocalFoodUiQuery.ConfiguredStations(), token) },
                        enabled = browse,
                        glyph = Glyph.BACK,
                    )
                    if (q is LocalFoodUiQuery.Task) {
                        PosSecondaryButton(
                            text = posResolvedText(language, Res.string.pos_food_back_to_queue_en, Res.string.pos_food_back_to_queue_ar),
                            onClick = { controller.returnKitchenBoard(token) },
                            enabled = browse,
                            glyph = Glyph.BACK,
                        )
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiveSyncStatusPill(
                    readProblem = state.readProblem,
                    sessionProblem = sessionProblem,
                    working = state.working,
                    onlineText = posText(Res.string.pos_workflow_live_auto_sync_en, Res.string.pos_workflow_live_auto_sync_ar),
                    wasOffline = state.reconnectingFromOffline,
                )
                diagnosticsTrigger()
            }
        }
        return
    }

    val fulfillment = state.workflow == LocalWorkflow.FULFILLMENT
    val checksOnly = controller.foodChecksOnly
    val tablesOnly = controller.foodTableAssignmentsOnly
    val fullFoodNav = !fulfillment && !checksOnly && !tablesOnly
    val q = state.foodQuery
    var moreExpanded by remember(browse, q) { mutableStateOf(false) }

    val checksLabel = foodCopy(FoodCopy.MY_CHECKS)
    val menuLabel = posText(Res.string.pos_food_nav_menu_en, Res.string.pos_food_nav_menu_ar)
    val floorsLabel = posText(Res.string.pos_food_nav_floors_en, Res.string.pos_food_nav_floors_ar)
    val moreLabel = posText(Res.string.pos_food_nav_more_en, Res.string.pos_food_nav_more_ar)

    val moreOptions = listOf(
        LocalFoodUiQuery.Incoming() to posText(Res.string.pos_w12_b5_tab_incoming_en, Res.string.pos_w12_b5_tab_incoming_ar),
        LocalFoodUiQuery.OwnPendingPayments() to posText(Res.string.pos_food_nav_pending_payments_en, Res.string.pos_food_nav_pending_payments_ar),
        LocalFoodUiQuery.OwnClaims() to posText(Res.string.pos_w12_b5_tab_claims_en, Res.string.pos_w12_b5_tab_claims_ar),
    )

    val isChecksRoot = q is LocalFoodUiQuery.MyChecks
    val isMenu = q is LocalFoodUiQuery.Menu
    val isFloors = q is LocalFoodUiQuery.FloorDirectory || q is LocalFoodUiQuery.FloorTables ||
        q is LocalFoodUiQuery.TableDefinition || q is LocalFoodUiQuery.TableAssignment
    val isMoreSubView = q is LocalFoodUiQuery.Incoming || q is LocalFoodUiQuery.IncomingKnownOrder ||
        q is LocalFoodUiQuery.OwnPendingPayments || q is LocalFoodUiQuery.OwnClaims ||
        q is LocalFoodUiQuery.Collection || q is LocalFoodUiQuery.Receipt ||
        q is LocalFoodUiQuery.Refund || q is LocalFoodUiQuery.Claim ||
        q is LocalFoodUiQuery.PaymentOriginal || q is LocalFoodUiQuery.PaymentAttempt

    val activeMoreLabel = when {
        q is LocalFoodUiQuery.Incoming || q is LocalFoodUiQuery.IncomingKnownOrder ->
            posText(Res.string.pos_w12_b5_tab_incoming_en, Res.string.pos_w12_b5_tab_incoming_ar)
        q is LocalFoodUiQuery.OwnPendingPayments ->
            posText(Res.string.pos_food_nav_pending_payments_en, Res.string.pos_food_nav_pending_payments_ar)
        q is LocalFoodUiQuery.OwnClaims || q is LocalFoodUiQuery.Claim ->
            posText(Res.string.pos_w12_b5_tab_claims_en, Res.string.pos_w12_b5_tab_claims_ar)
        else -> moreLabel
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (fulfillment) {
            Text(
                posText(Res.string.pos_food_record_dine_in_serving_and_paid_coun_en, Res.string.pos_food_record_dine_in_serving_and_paid_coun_ar),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
            )
        } else if (!isChecksRoot) {
            PosSecondaryButton(
                text = checksLabel,
                onClick = { controller.selectFood(LocalFoodUiQuery.MyChecks(), token) },
                enabled = browse,
                glyph = Glyph.BACK,
            )
        } else {
            Text(
                posText(Res.string.pos_w18_food_header_checks_hint_en, Res.string.pos_w18_food_header_checks_hint_ar),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (fulfillment && !isChecksRoot) {
                PosSecondaryButton(
                    text = checksLabel,
                    onClick = { controller.selectFood(LocalFoodUiQuery.MyChecks(), token) },
                    enabled = browse,
                    glyph = Glyph.BACK,
                )
            }
            if (!fulfillment && !checksOnly && !isFloors) {
                PosSecondaryButton(
                    text = floorsLabel,
                    onClick = { controller.browseFood(LocalFoodUiQuery.FloorDirectory(), token) },
                    enabled = browse,
                    glyph = Glyph.GRID,
                )
            }
            if (!fulfillment && !tablesOnly && !isMenu) {
                PosPrimaryButton(
                    text = menuLabel,
                    onClick = { controller.openFoodMenu(token) },
                    enabled = browse,
                    glyph = Glyph.PLUS,
                )
            }
            if (fullFoodNav) {
                Box {
                    PosSecondaryButton(
                        text = if (isMoreSubView) activeMoreLabel else moreLabel,
                        onClick = { moreExpanded = true },
                        enabled = browse,
                        glyph = Glyph.CHEVRON_DOWN,
                    )
                    DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                        moreOptions.forEach { (query, label) ->
                            val isSelectedOption = when (query) {
                                is LocalFoodUiQuery.Incoming -> q is LocalFoodUiQuery.Incoming || q is LocalFoodUiQuery.IncomingKnownOrder
                                is LocalFoodUiQuery.OwnPendingPayments -> q is LocalFoodUiQuery.OwnPendingPayments
                                is LocalFoodUiQuery.OwnClaims -> q is LocalFoodUiQuery.OwnClaims || q is LocalFoodUiQuery.Claim
                                else -> false
                            }
                            DropdownMenuItem(
                                text = { Text(label) },
                                trailingIcon = if (isSelectedOption) ({
                                    PosIcon(Glyph.CHECK, tint = tokens.brand.action, size = 16.dp)
                                }) else null,
                                onClick = {
                                    moreExpanded = false
                                    controller.selectFood(query, token)
                                },
                                enabled = browse,
                            )
                        }
                    }
                }
            }
            LiveSyncStatusPill(
                readProblem = state.readProblem,
                sessionProblem = sessionProblem,
                working = state.working,
                onlineText = posText(Res.string.pos_workflow_live_auto_sync_en, Res.string.pos_workflow_live_auto_sync_ar),
                wasOffline = state.reconnectingFromOffline,
            )
            diagnosticsTrigger()
        }
    }
}

/** Content in the existing recovery/form LazyColumn; no gateway, mutation or second lifecycle. */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.localFoodContent(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    sessionProblem: LocalServiceProblem? = null,
) {
    item("food-navigation") {
        Column(
            modifier = Modifier.fillMaxWidth().testTag(PosTestTags.FOOD_SCREEN),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FoodHeaderActionBar(state, controller, token, sessionProblem = sessionProblem)
            FoodQuickAutoAdvanceEffect(state, controller, token)
        }
    }
    if (controller.foodTableAssignmentsOnly && state.foodQuery is LocalFoodUiQuery.Check &&
        state.readProblem in FOOD_TABLE_UNAVAILABLE_PROBLEMS)
        item("food-table-check-unavailable") { Notice(posText(Res.string.pos_food_this_check_s_detail_is_unavailable_t_en, Res.string.pos_food_this_check_s_detail_is_unavailable_t_ar), caution = true, code = "POS-FOD-020", screen = "food.workflow.screen") }
    val page = state.page?.food ?: return
    val forms = state.page.forms
    val browse = !state.working && state.form == null && !state.formFrozen
    val isKitchen = state.workflow == LocalWorkflow.KITCHEN
    when (val body = page.body) {
        is LocalFoodUiBody.Floors, is LocalFoodUiBody.Tables, is LocalFoodUiBody.Table ->
            localFoodFloorContent(body, controller, token, browse, page.query.tableAssignmentTarget())
        is LocalFoodUiBody.TableAssignment -> item("food-table-assignment") {
            FoodPanel {
                val language = LocalAppLanguage.current
                val assignedTableId = body.tableId
                val assignmentEntries = buildList {
                    add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_check_id_en, Res.string.pos_food_check_id_ar), body.target.orderId.value))
                    if (assignedTableId != null) {
                        add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_assigned_floor_id_en, Res.string.pos_food_assigned_floor_id_ar), checkNotNull(body.floorId).value))
                        add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_assigned_table_id_en, Res.string.pos_food_assigned_table_id_ar), assignedTableId.value))
                        body.target.expectedAssignmentStorageRevision?.let { rev ->
                            add(
                                PosTechnicalDetailEntry(
                                    label = posResolvedText(language, Res.string.pos_w18_food_table_version_en, Res.string.pos_w18_food_table_version_ar),
                                    value = rev.value.toString(),
                                ),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        posResolvedText(language, Res.string.pos_w12_b5_assigned_table_title_en, Res.string.pos_w12_b5_assigned_table_title_ar),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        text = if (assignedTableId != null) posResolvedText(language, Res.string.pos_w12_b5_table_assigned_badge_en, Res.string.pos_w12_b5_table_assigned_badge_ar)
                        else posResolvedText(language, Res.string.pos_w12_b5_table_unassigned_badge_en, Res.string.pos_w12_b5_table_unassigned_badge_ar),
                        info = assignedTableId != null,
                    )
                    PosLocalizedInfoButton(
                        title = posResolvedText(language, Res.string.pos_w18_food_info_table_details_en, Res.string.pos_w18_food_info_table_details_ar),
                        entries = assignmentEntries,
                        extraContent = {
                            Text(
                                posResolvedText(language, Res.string.pos_food_assignment_changes_only_the_typed_ta_en, Res.string.pos_food_assignment_changes_only_the_typed_ta_ar),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                            )
                        },
                    )
                }
                Text(
                    if (assignedTableId != null) posResolvedText(
                        language,
                        Res.string.pos_w17_food_table_assigned_summary_en,
                        Res.string.pos_w17_food_table_assigned_summary_ar,
                    ) else posResolvedText(
                        language,
                        Res.string.pos_w12_b5_table_unassigned_summary_en,
                        Res.string.pos_w12_b5_table_unassigned_summary_ar,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted,
                )
                if (!body.eligible) Notice(posResolvedText(language, Res.string.pos_food_closed_work_or_a_pending_ownership_h_en, Res.string.pos_food_closed_work_or_a_pending_ownership_h_ar), info = true)
                else if (!body.assignmentAllowed) Notice(posResolvedText(language, Res.string.pos_food_table_assignment_is_not_currently_av_en, Res.string.pos_food_table_assignment_is_not_currently_av_ar), info = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (body.eligible && body.assignmentAllowed) {
                        PosPrimaryButton(
                            text = if (assignedTableId != null) posResolvedText(language, Res.string.pos_w12_b5_change_table_en, Res.string.pos_w12_b5_change_table_ar)
                            else posResolvedText(language, Res.string.pos_w12_b5_assign_table_en, Res.string.pos_w12_b5_assign_table_ar),
                            onClick = { controller.selectFood(LocalFoodUiQuery.FloorDirectory(assignment = body.target), token) },
                            enabled = browse,
                            glyph = Glyph.GRID,
                        )
                    }
                    PosSecondaryButton(
                        text = posResolvedText(language, Res.string.pos_food_back_to_check_en, Res.string.pos_food_back_to_check_ar),
                        onClick = { controller.selectFood(LocalFoodUiQuery.Check(body.target.orderId), token) },
                        enabled = browse,
                        glyph = Glyph.BACK,
                    )
                }
            }
        }
        is LocalFoodUiBody.Financial -> {
            if (body.groups.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.WALLET, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            items(body.groups, key = { "food-financial-${it.key}" }, contentType = { "food-financial" }) { group ->
                val language = LocalAppLanguage.current
                val tokens = LocalUkkeraTokens.current
                val (techValues, primaryValues) = remember(group.values) {
                    group.values.partition { isTechnicalRecordValue(it) }
                }
                val techEntries = recordValuesToDetailEntries(techValues)
                val cleanGroupTitle = sanitizeDisplayTitle(language.text(group.title), language.text(group.title))
                PosCard(padding = PaddingValues(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(color = tokens.brand.container, shape = RoundedCornerShape(10.dp)) {
                            PosIcon(Glyph.WALLET, tint = tokens.brand.action, modifier = Modifier.padding(8.dp).size(18.dp))
                        }
                        CardHeading(cleanGroupTitle, modifier = Modifier.weight(1f))
                        if (techEntries.isNotEmpty()) {
                            PosLocalizedInfoButton(
                                title = posText(Res.string.pos_w17_records_reference_details_en, Res.string.pos_w17_records_reference_details_ar),
                                entries = techEntries,
                            )
                        }
                    }
                    if (primaryValues.isNotEmpty()) {
                        HorizontalDivider(color = tokens.border.subtle)
                        RecordValues(primaryValues)
                    }
                }
            }
            val links = body.links.filter { it.query.canAppearIn(state.workflow) &&
                (!controller.foodCashFinancialOnly || it.query.isFoodCashFinancialUiQuery()) }
            if (links.isNotEmpty()) item("food-financial-links") {
                PosCard(padding = PaddingValues(16.dp)) {
                    val language = LocalAppLanguage.current
                    CardHeading(posText(Res.string.pos_w17_food_financial_links_heading_en, Res.string.pos_w17_food_financial_links_heading_ar))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        links.forEach { link ->
                            PosSecondaryButton(
                                text = language.text(link.title),
                                onClick = { controller.selectFood(link.query, token) },
                                enabled = browse,
                                glyph = Glyph.ARROW_FORWARD,
                            )
                        }
                    }
                }
            }
        }
        is LocalFoodUiBody.Checks -> {
            if (body.checks.isEmpty() && state.readProblem == null) {
                item("food-empty") {
                    PosEmptyState(
                        glyph = Glyph.ORDER,
                        title = posText(Res.string.pos_w12_b5_no_open_checks_en, Res.string.pos_w12_b5_no_open_checks_ar),
                        subtitle = posText(Res.string.pos_w12_b5_no_open_checks_sub_en, Res.string.pos_w12_b5_no_open_checks_sub_ar),
                    )
                }
            } else if (body.checks.isNotEmpty()) {
                item("food-checks-list-and-filters") {
                    val language = LocalAppLanguage.current
                    var searchQuery by remember(page.query) { mutableStateOf("") }
                    var selectedChannel by remember(page.query) { mutableStateOf<String?>(null) }
                    val hasCounter = remember(body.checks) { body.checks.any { it.service.channel == "COUNTER" } }
                    val channels = remember(hasCounter) {
                        buildList {
                            add(null)
                            add("DINE_IN")
                            add("TAKEAWAY")
                            add("DELIVERY")
                            if (hasCounter) add("COUNTER")
                        }
                    }
                    val trimmed = searchQuery.trim()
                    val filteredChecks = remember(body.checks, trimmed, selectedChannel) {
                        body.checks.filter { check ->
                            val matchesChannel = selectedChannel == null || check.service.channel == selectedChannel
                            val matchesQuery = trimmed.isEmpty() ||
                                check.service.reference.contains(trimmed, ignoreCase = true) ||
                                check.service.seatNote.contains(trimmed, ignoreCase = true) ||
                                check.orderId.value.take(8).contains(trimmed, ignoreCase = true)
                            matchesChannel && matchesQuery
                        }
                    }
                    val channelOptions = remember(channels, language) {
                        channels.map { channel ->
                            val label = if (channel == null) posResolvedText(language, Res.string.pos_w12_b5_filter_all_en, Res.string.pos_w12_b5_filter_all_ar)
                            else language.text(foodChannelText(channel))
                            PosDropdownOption(value = channel.orEmpty(), label = label)
                        }
                    }
                    val checksSearchField: @Composable (Modifier) -> Unit = { mod ->
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { if (it.length <= 80) searchQuery = it },
                            singleLine = true,
                            leadingIcon = { PosIcon(Glyph.SEARCH, size = 18.dp, tint = Muted) },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        PosIcon(Glyph.CLOSE, size = 18.dp, tint = Muted)
                                    }
                                }
                            } else null,
                            placeholder = {
                                Text(posResolvedText(language, Res.string.pos_w12_b5_search_checks_placeholder_en, Res.string.pos_w12_b5_search_checks_placeholder_ar))
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = mod,
                        )
                    }
                    val channelFilterDropdown: @Composable (Modifier) -> Unit = { mod ->
                        PosDropdownField(
                            selected = selectedChannel.orEmpty(),
                            options = channelOptions,
                            onSelect = { code -> selectedChannel = code.takeIf { it.isNotEmpty() } },
                            label = posText(Res.string.pos_w18_food_channel_filter_label_en, Res.string.pos_w18_food_channel_filter_label_ar),
                            placeholder = posResolvedText(language, Res.string.pos_w12_b5_filter_all_en, Res.string.pos_w12_b5_filter_all_ar),
                            modifier = mod,
                        )
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            if (maxWidth >= 600.dp) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    checksSearchField(Modifier.weight(1f))
                                    channelFilterDropdown(Modifier.width(190.dp))
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    checksSearchField(Modifier.fillMaxWidth())
                                    channelFilterDropdown(Modifier.fillMaxWidth())
                                }
                            }
                        }
                        if (filteredChecks.isEmpty()) {
                            PosEmptyState(
                                glyph = Glyph.FILTER,
                                title = posResolvedText(language, Res.string.pos_w12_b5_no_matching_checks_en, Res.string.pos_w12_b5_no_matching_checks_ar),
                                actionLabel = posResolvedText(language, Res.string.pos_w12_b5_clear_filters_en, Res.string.pos_w12_b5_clear_filters_ar),
                                onAction = { searchQuery = ""; selectedChannel = null },
                            )
                        } else {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val columns = if (maxWidth >= 720.dp) 2 else 1
                                val checkRows = remember(filteredChecks, columns) { filteredChecks.chunked(columns) }
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    checkRows.forEach { rowChecks ->
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            rowChecks.forEach { check ->
                                                key("food-check-${check.orderId.value}") {
                                                    Surface(
                                                        modifier = Modifier.weight(1f),
                                                        color = SurfaceWhite,
                                                        shape = RoundedCornerShape(16.dp),
                                                        border = BorderStroke(1.dp, Outline),
                                                        shadowElevation = 1.dp,
                                                    ) {
                                                        Column(
                                                            Modifier.fillMaxWidth().padding(16.dp),
                                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                verticalAlignment = Alignment.Top,
                                                            ) {
                                                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                    FoodCheckHeader(check, compact = true, showReferenceDetails = false)
                                                                }
                                                                PosLocalizedInfoButton(
                                                                    title = posResolvedText(language, Res.string.pos_w18_food_info_check_details_en, Res.string.pos_w18_food_info_check_details_ar),
                                                                    entries = checkReferenceEntries(check),
                                                                )
                                                            }
                                                            PosPrimaryButton(
                                                                text = posResolvedText(language, Res.string.pos_food_open_check_decfcf_en, Res.string.pos_food_open_check_decfcf_ar),
                                                                onClick = { controller.browseFood(LocalFoodUiQuery.Check(check.orderId), token) },
                                                                enabled = browse,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            repeat(columns - rowChecks.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        is LocalFoodUiBody.Check -> {
            item("food-check-header") {
                val language = LocalAppLanguage.current
                FoodPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FoodCheckHeader(body.check, compact = false, showReferenceDetails = false)
                        }
                        PosLocalizedInfoButton(
                            title = posResolvedText(language, Res.string.pos_w12_b5_order_reference_details_en, Res.string.pos_w12_b5_order_reference_details_ar),
                            subtitle = posResolvedText(language, Res.string.pos_w12_b5_order_reference_details_sub_en, Res.string.pos_w12_b5_order_reference_details_sub_ar),
                            entries = checkReferenceEntries(body.check, body.financial),
                            extraContent = {
                                Text(foodCopy(FoodCopy.TABLE_REFERENCE), style = MaterialTheme.typography.bodySmall, color = Muted)
                                if (body.check.portionCount > 0) {
                                    Text(foodCopy(FoodCopy.QUOTE_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                                if (!controller.foodTableAssignmentsOnly && body.currentUnpaidPayable != null) {
                                    Text(foodCopy(FoodCopy.CURRENT_UNPAID_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                                if (body.delivery != null) {
                                    Text(language.text(foodDeliveryDraftNoticeText()), style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                                if (!controller.foodTableAssignmentsOnly) {
                                    Text(
                                        language.text(if (controller.foodCashFinancialOnly) foodCashFinancialKitchenNoticeText(body) else foodKitchenNoticeText(body)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                    Text(foodCopy(FoodCopy.PREPARATION_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                            },
                        )
                    }
                    body.delivery?.let { observation ->
                        HorizontalDivider(color = Outline)
                        FoodDeliveryDetails(observation.details)
                    }
                    if (body.check.portionCount == 0) {
                        Text(
                            language.text(if (controller.foodTableAssignmentsOnly || controller.foodCashFinancialOnly) posLocalText(Res.string.pos_food_this_check_has_no_items_en, Res.string.pos_food_this_check_has_no_items_ar) else posLocalText(Res.string.pos_food_empty_unpaid_check_no_items_or_captu_en, Res.string.pos_food_empty_unpaid_check_no_items_or_captu_ar)),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    } else {
                        FoodQuote(body.originalQuotedTotal, body.chargeResolutionRequired, showDisclaimer = false)
                    }
                    if (!controller.foodTableAssignmentsOnly) {
                        FoodCurrentUnpaid(body.currentUnpaidPayable, showDisclaimer = false)
                    }
                    body.financial?.let { FoodFinancialResponsibility(it, showDisclosure = false) }
                    if (!controller.foodTableAssignmentsOnly) {
                        val kitchenPillLabel = when (body.kitchen?.status) {
                            LocalFoodUiKitchenStatus.NO_UNSENT_WORK -> posResolvedText(language, Res.string.pos_w12_b5_kitchen_status_no_unsent_en, Res.string.pos_w12_b5_kitchen_status_no_unsent_ar)
                            LocalFoodUiKitchenStatus.UNAVAILABLE -> posResolvedText(language, Res.string.pos_w12_b5_kitchen_status_unavailable_en, Res.string.pos_w12_b5_kitchen_status_unavailable_ar)
                            LocalFoodUiKitchenStatus.UNKNOWN, null -> posResolvedText(language, Res.string.pos_w12_b5_kitchen_status_unknown_en, Res.string.pos_w12_b5_kitchen_status_unknown_ar)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StatusPill(
                                text = kitchenPillLabel,
                                caution = body.kitchen?.status == LocalFoodUiKitchenStatus.UNAVAILABLE,
                                info = body.kitchen?.status != LocalFoodUiKitchenStatus.UNAVAILABLE,
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!controller.foodChecksOnly && !controller.foodCashFinancialOnly && state.workflow == LocalWorkflow.FOOD && body.tableAssignmentAvailable && body.check.service.channel == "DINE_IN" &&
                            !body.check.workClosed && body.check.handoffId == null) PosSecondaryButton(
                            text = posText(Res.string.pos_food_review_or_change_assigned_table_en, Res.string.pos_food_review_or_change_assigned_table_ar),
                            onClick = {
                                controller.selectFood(LocalFoodUiQuery.TableAssignment(body.check.orderId,
                                    body.check.orderStorageRevision), token)
                            },
                            enabled = browse,
                            glyph = Glyph.GRID,
                        )
                        body.check.collectionId?.takeUnless { controller.foodChecksOnly || controller.foodTableAssignmentsOnly }?.let { collectionId ->
                            PosSecondaryButton(
                                text = foodCopy(FoodCopy.OPEN_COLLECTION),
                                onClick = { controller.selectFood(LocalFoodUiQuery.Collection(collectionId), token) },
                                enabled = browse,
                                glyph = Glyph.WALLET,
                            )
                        }
                        if (!controller.foodTableAssignmentsOnly && !controller.foodCashFinancialOnly && state.workflow == LocalWorkflow.FOOD && !body.check.workClosed && body.check.collectionId == null && body.financial == null &&
                            body.check.handoffId == null && body.check.portionCount < 32) PosPrimaryButton(
                            text = foodCopy(FoodCopy.ADD_SERVINGS),
                            onClick = { controller.selectFood(LocalFoodUiQuery.Menu(orderId = body.check.orderId,
                                expectedOrderStorageRevision = body.check.orderStorageRevision), token) },
                            enabled = browse,
                            glyph = Glyph.PLUS,
                        )
                        if (!controller.foodChecksOnly && !controller.foodCashFinancialOnly && !controller.foodTableAssignmentsOnly && body.check.handoffId == null && forms.any { it.action == LocalAction.FOOD_OFFER_HANDOFF }) PosSecondaryButton(
                            text = foodCopy(FoodCopy.CHOOSE_RECIPIENT),
                            onClick = { controller.openForm(LocalAction.FOOD_OFFER_HANDOFF, token) },
                            enabled = state.canStart,
                            glyph = Glyph.PERSON,
                        )
                    }
                }
            }
            val unsentByCourse = if (forms.any { it.action == LocalAction.FOOD_SEND }) {
                body.portions
                    .filter { it.preparation == LocalFoodPreparation.NOT_SENT }
                    .groupBy { it.course }
                    .entries
                    .sortedWith(compareBy<Map.Entry<Int?, List<LocalFoodUiPortion>>> { it.key == null }.thenBy { it.key ?: Int.MAX_VALUE })
            } else emptyList()
            if (unsentByCourse.isNotEmpty() && !controller.foodTableAssignmentsOnly && !controller.foodCashFinancialOnly && !controller.foodChecksOnly) {
                item("food-course-pacing") {
                    val language = LocalAppLanguage.current
                    val visibleUnsentCount = body.portions.count { it.preparation == LocalFoodPreparation.NOT_SENT }
                    val totalUnsentCount = body.kitchen?.unsentPortionCount ?: visibleUnsentCount
                    FoodPanel {
                        CardHeading(posResolvedText(language, Res.string.pos_r2_food_course_pacing_heading_en, Res.string.pos_r2_food_course_pacing_heading_ar))
                        if (totalUnsentCount > visibleUnsentCount) {
                            Text(
                                posResolvedText(
                                    language,
                                    Res.string.pos_w12_b5_fire_course_page_remaining_en,
                                    Res.string.pos_w12_b5_fire_course_page_remaining_ar,
                                    language.digits(visibleUnsentCount.toString()),
                                    language.digits(totalUnsentCount.toString()),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberText,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            unsentByCourse.forEach { (courseNum, coursePortions) ->
                                val courseLabel = foodCourseText(courseNum)
                                val heldCount = coursePortions.count { it.held }
                                val batchCount = coursePortions.size.coerceAtMost(8)
                                val remainingCount = (coursePortions.size - batchCount).coerceAtLeast(0)
                                val countStr = batchCount.toString()
                                val buttonText = posResolvedText(
                                    language,
                                    Res.string.pos_r2_food_fire_course_button_en,
                                    Res.string.pos_r2_food_fire_course_button_ar,
                                    courseLabel,
                                    countStr,
                                    language.digits(countStr),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PosPrimaryButton(
                                            text = buttonText,
                                            onClick = {
                                                FoodQuickAutoAdvance.start(controller, state.workflow, LocalAction.FOOD_SEND)
                                                controller.openFoodFireCourseForm(courseNum, token)
                                            },
                                            enabled = state.canStart,
                                        )
                                        PosSecondaryButton(
                                            text = posResolvedText(language, Res.string.pos_w12_b5_fire_course_review_en, Res.string.pos_w12_b5_fire_course_review_ar),
                                            onClick = {
                                                FoodQuickAutoAdvance.clearIf(controller)
                                                controller.openFoodFireCourseForm(courseNum, token)
                                            },
                                            enabled = state.canStart,
                                        )
                                    }
                                    if (remainingCount > 0) {
                                        Text(
                                            posResolvedText(
                                                language,
                                                Res.string.pos_w12_b5_fire_course_batch_remaining_en,
                                                Res.string.pos_w12_b5_fire_course_batch_remaining_ar,
                                                language.digits(batchCount.toString()),
                                                language.digits(remainingCount.toString()),
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AmberText,
                                        )
                                    }
                                    if (heldCount > 0) {
                                        Text(
                                            posResolvedText(language, Res.string.pos_r2_food_course_held_summary_en, Res.string.pos_r2_food_course_held_summary_ar, heldCount.toString(), language.digits(heldCount.toString())),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AmberText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val completeLines = if ((page.query as? LocalFoodUiQuery.Check)?.afterPortionId == null && page.next == null)
                body.completeCommercialLines() else null
            val canSplitCommercialLine = forms.any { it.action == LocalAction.FOOD_SPLIT_COMMERCIAL_LINE }
            if (completeLines != null) {
                val membersByLine = body.portions.groupBy { it.commercialLineId }
                if (completeLines.isEmpty() && state.readProblem == null) item("food-empty") {
                    PosEmptyState(glyph = Glyph.ORDER, title = posText(Res.string.pos_food_this_check_has_no_items_en, Res.string.pos_food_this_check_has_no_items_ar))
                }
                items(completeLines, key = { "food-commercial-${it.lineId.value}" }, contentType = { "food-commercial" }) { line ->
                    val members = membersByLine[line.lineId].orEmpty()
                    FoodPanel {
                        val language = LocalAppLanguage.current
                        var showServings by remember(line.lineId) { mutableStateOf(false) }
                        val lineEntries = buildList {
                            add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_original_line_id_en, Res.string.pos_food_original_line_id_ar), line.lineId.value))
                            add(PosTechnicalDetailEntry(foodCopy(FoodCopy.UNIT_ID), line.quantity.unitId.value))
                            members.forEachIndexed { idx, portion ->
                                val num = language.digits((idx + 1).toString())
                                val servingPrefix = posResolvedText(language, Res.string.pos_w12_b5_serving_number_en, Res.string.pos_w12_b5_serving_number_ar, num)
                                add(PosTechnicalDetailEntry("$servingPrefix · ${foodCopy(FoodCopy.PORTION_ID)}", portion.portionId.value))
                                add(PosTechnicalDetailEntry("$servingPrefix · ${foodCopy(FoodCopy.PORTION_DOMAIN)}", portion.preparationDomainRevision.value.toString()))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                sanitizeDisplayTitle(line.description, line.description),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            FoodQuantity(line.quantity)
                            if (line.portionCount > 1) {
                                StatusPill(posResolvedText(language, Res.string.pos_food_servings_en, Res.string.pos_food_servings_ar, line.portionCount, language.digits(line.portionCount.toString())))
                            }
                            PosLocalizedInfoButton(
                                title = posResolvedText(language, Res.string.pos_w18_food_info_item_ref_en, Res.string.pos_w18_food_info_item_ref_ar),
                                entries = lineEntries,
                            )
                        }
                        if (members.size == 1) {
                            FoodPortion(members.single(), showTitle = false, showDisclosure = false)
                        } else {
                            if (members.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    members.map { it.preparation }.distinct().forEach { prep ->
                                        StatusPill(
                                            text = language.text(foodPreparationText(prep)),
                                            info = prep in setOf(LocalFoodPreparation.QUEUED, LocalFoodPreparation.PREPARING),
                                            caution = prep == LocalFoodPreparation.CANCEL_PENDING,
                                            error = prep in setOf(LocalFoodPreparation.CANCELLED_BEFORE_START, LocalFoodPreparation.WASTE_AFTER_START),
                                        )
                                    }
                                    members.mapNotNull { it.course }.distinct().forEach { courseNum ->
                                        StatusPill(foodCourseText(courseNum), info = true)
                                    }
                                    if (members.any { it.held && it.preparation == LocalFoodPreparation.NOT_SENT }) {
                                        StatusPill(posResolvedText(language, Res.string.pos_r2_food_held_badge_en, Res.string.pos_r2_food_held_badge_ar), caution = true)
                                    }
                                }
                            }
                            if (line.itemNote.isNotEmpty()) Text("${foodCopy(FoodCopy.ITEM_NOTE)}: ${line.itemNote}", style = MaterialTheme.typography.bodySmall, color = Muted)
                            if (line.seatNote.isNotEmpty()) Text("${posResolvedText(language, Res.string.pos_food_line_seat_note_en, Res.string.pos_food_line_seat_note_ar)}: ${isolateIdentifiersInRtl(line.seatNote, language)}", style = MaterialTheme.typography.bodySmall, color = Muted)
                            val lineUnsentMembers = members.filter { it.preparation == LocalFoodPreparation.NOT_SENT }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (canSplitCommercialLine && line.portionCount >= 2 && lineUnsentMembers.size == line.portionCount) {
                                    PosSecondaryButton(
                                        text = posResolvedText(language, Res.string.pos_r2_food_split_servings_en, Res.string.pos_r2_food_split_servings_ar),
                                        onClick = { controller.openFoodSplitLineForm(line.lineId, token) },
                                        enabled = state.canStart,
                                    )
                                }
                                if (members.size > 1) {
                                    PosChip(
                                        selected = showServings,
                                        onClick = { showServings = !showServings },
                                        label = posResolvedText(
                                            language,
                                            Res.string.pos_w12_b5_servings_group_toggle_en,
                                            Res.string.pos_w12_b5_servings_group_toggle_ar,
                                            language.digits(members.size.toString()),
                                        ),
                                        leadingGlyph = if (showServings) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                                    )
                                }
                            }
                            if (members.size > 1 && showServings) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    members.forEachIndexed { idx, portion ->
                                        if (idx > 0) HorizontalDivider(color = Outline)
                                        Text(
                                            posResolvedText(
                                                language,
                                                Res.string.pos_w12_b5_serving_number_en,
                                                Res.string.pos_w12_b5_serving_number_ar,
                                                language.digits((idx + 1).toString()),
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary,
                                        )
                                        FoodPortion(portion, showTitle = false, showDisclosure = false)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (body.check.portionCount > 0) item("food-incomplete-commercial-quantity") {
                    Notice(posText(Res.string.pos_food_this_page_is_not_a_complete_commerci_en, Res.string.pos_food_this_page_is_not_a_complete_commerci_ar), info = true)
                }
                if (body.portions.isEmpty() && state.readProblem == null) item("food-empty") {
                    PosEmptyState(glyph = Glyph.ORDER, title = posText(Res.string.pos_food_this_check_has_no_items_en, Res.string.pos_food_this_check_has_no_items_ar))
                }
                items(body.portions, key = { "food-portion-${it.portionId.value}" }, contentType = { "food-portion" }) { portion ->
                    FoodPanel {
                        val language = LocalAppLanguage.current
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                sanitizeDisplayTitle(portion.description, portion.description),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            FoodQuantity(portion.quantity)
                            PosLocalizedInfoButton(
                                title = posResolvedText(language, Res.string.pos_w18_food_info_item_ref_en, Res.string.pos_w18_food_info_item_ref_ar),
                                entries = portionReferenceEntries(portion),
                            )
                        }
                        FoodPortion(portion, showTitle = false, showDisclosure = false)
                    }
                }
            }
        }
        is LocalFoodUiBody.Menu -> {
            item("food-menu-grid-and-search") {
                val language = LocalAppLanguage.current
                var searchQuery by remember(page.query) { mutableStateOf("") }
                var customizingRecipeId by remember(body.recipes) { mutableStateOf<DomainId?>(null) }
                val remainingCapacity = (8 - (state.form?.takeIf { it.descriptor.action in foodSelectionActions }?.foodServingCount() ?: 0)).coerceAtLeast(0)
                val menuWritable = !state.working && !state.recoveryRequired && !state.formFrozen &&
                    forms.any { it.action in foodSelectionActions } &&
                    (state.form == null || state.form.descriptor.action in foodSelectionActions &&
                        state.form.lines.size < 8 && remainingCapacity > 0)
                val trimmed = searchQuery.trim()
                val filteredRecipes = remember(body.recipes, trimmed) {
                    if (trimmed.isEmpty()) body.recipes else body.recipes.filter { recipe ->
                        recipe.choices.any { choice ->
                            choice.names.english.contains(trimmed, ignoreCase = true) ||
                                choice.names.arabic.contains(trimmed, ignoreCase = true)
                        }
                    }
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CardHeading(foodCopy(FoodCopy.MENU), modifier = Modifier.weight(1f))
                        state.form?.takeIf { it.descriptor.action in foodSelectionActions }?.let {
                            StatusPill(
                                text = "${foodCopy(FoodCopy.SELECTED_COUNT)}: ${it.foodServingCount()?.let { count -> language.digits(count.toString()) } ?: "—"} / ${language.digits("8")}",
                                info = true,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { if (it.length <= 80) searchQuery = it },
                        singleLine = true,
                        leadingIcon = { PosIcon(Glyph.SEARCH, size = 18.dp, tint = Muted) },
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    PosIcon(Glyph.CLOSE, size = 18.dp, tint = Muted)
                                }
                            }
                        } else null,
                        placeholder = {
                            Text(posResolvedText(language, Res.string.pos_w12_b5_search_menu_placeholder_en, Res.string.pos_w12_b5_search_menu_placeholder_ar))
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (body.recipes.isEmpty() && state.readProblem == null) {
                        PosEmptyState(glyph = Glyph.GRID, title = foodCopy(FoodCopy.EMPTY_PAGE))
                    } else if (filteredRecipes.isEmpty()) {
                        PosEmptyState(
                            glyph = Glyph.SEARCH,
                            title = posResolvedText(language, Res.string.pos_w12_b5_no_matching_dishes_en, Res.string.pos_w12_b5_no_matching_dishes_ar),
                            actionLabel = posResolvedText(language, Res.string.pos_w12_b5_clear_search_en, Res.string.pos_w12_b5_clear_search_ar),
                            onAction = { searchQuery = "" },
                        )
                    } else {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val columns = when {
                                maxWidth >= 860.dp -> 3
                                maxWidth >= 520.dp -> 2
                                else -> 1
                            }
                            val recipeRows = remember(filteredRecipes, columns) { filteredRecipes.chunked(columns) }
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                recipeRows.forEach { rowRecipes ->
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        rowRecipes.forEach { recipe ->
                                            key("food-recipe-${recipe.recipeId.value}") {
                                                val canSelect = menuWritable && recipe.active
                                                val defaultChoice = recipe.choices.first()
                                                val rawDishName = language.text(defaultChoice.names).ifBlank {
                                                    if (language == AppLanguage.ARABIC) defaultChoice.names.english else defaultChoice.names.arabic
                                                }
                                                val dishName = sanitizeDisplayTitle(rawDishName, rawDishName)
                                                Surface(
                                                    modifier = Modifier.weight(1f),
                                                    color = SurfaceWhite,
                                                    shape = RoundedCornerShape(16.dp),
                                                    border = BorderStroke(1.dp, if (recipe.active) Outline else AmberBorder),
                                                    shadowElevation = 1.dp,
                                                ) {
                                                    Column(
                                                        Modifier.fillMaxWidth().padding(14.dp),
                                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        Row(
                                                            Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.Top,
                                                        ) {
                                                            Text(
                                                                dishName,
                                                                style = MaterialTheme.typography.titleMedium,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = TextPrimary,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            StatusPill(
                                                                text = foodCopy(if (recipe.active) FoodCopy.ACTIVE else FoodCopy.INACTIVE),
                                                                caution = !recipe.active,
                                                            )
                                                        }
                                                        FlowRow(
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                                        ) {
                                                            StatusPill(BilingualRtlFormatting.isolateCode("${language.foodQuantity(recipe.portionQuantity)} ×"))
                                                            if (recipe.choices.size > 1) {
                                                                StatusPill(
                                                                    posResolvedText(
                                                                        language,
                                                                        Res.string.pos_w12_b5_variants_count_en,
                                                                        Res.string.pos_w12_b5_variants_count_ar,
                                                                        language.digits(recipe.choices.size.toString()),
                                                                    ),
                                                                    info = true,
                                                                )
                                                            }
                                                            if (defaultChoice.modifierIds.isNotEmpty()) {
                                                                StatusPill(foodModifierCountLabel(defaultChoice.modifierIds.size, language), info = true)
                                                            }
                                                        }
                                                        Row(
                                                            Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            val quickAddLabel = posResolvedText(language, Res.string.pos_w12_b5_quick_add_en, Res.string.pos_w12_b5_quick_add_ar)
                                                            PosPrimaryButton(
                                                                text = quickAddLabel,
                                                                onClick = {
                                                                    controller.chooseFood(recipe.recipeId, defaultChoice.choiceId, token, 1, "", "", null, false)
                                                                },
                                                                enabled = canSelect,
                                                                glyph = Glyph.PLUS,
                                                                modifier = Modifier.weight(1f).semantics { contentDescription = "$quickAddLabel · $dishName" },
                                                            )
                                                            PosSecondaryButton(
                                                                text = posResolvedText(language, Res.string.pos_w12_b5_customize_dish_en, Res.string.pos_w12_b5_customize_dish_ar),
                                                                onClick = { customizingRecipeId = recipe.recipeId },
                                                                enabled = recipe.active,
                                                                glyph = Glyph.EDIT,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        repeat(columns - rowRecipes.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }
                val customizingRecipe = body.recipes.firstOrNull { it.recipeId == customizingRecipeId }
                if (customizingRecipe != null) {
                    FoodMenuCustomizeModalSheet(
                        recipe = customizingRecipe,
                        canSelect = menuWritable && customizingRecipe.active,
                        maxServings = remainingCapacity.coerceIn(1, 8),
                        onDismiss = { customizingRecipeId = null },
                        onAdd = { choiceId, count, itemNote, seatNote, course, held ->
                            controller.chooseFood(customizingRecipe.recipeId, choiceId, token, count, itemNote, seatNote, course, held)
                            customizingRecipeId = null
                        },
                    )
                }
            }
        }
        is LocalFoodUiBody.Stations -> {
            if (body.stations.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.PRINTER, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            if (body.stations.isNotEmpty()) {
                item("kitchen-stations-grid") {
                    val language = LocalAppLanguage.current
                    val updatedTime = formatFoodObservedTime(page.observedAt)
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = if (maxWidth >= 600.dp) 2 else 1
                        val stationRows = remember(body.stations, columns) { body.stations.chunked(columns) }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            stationRows.forEach { rowStations ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    rowStations.forEach { station ->
                                        key("kitchen-station-${station.stationId.value}") {
                                            val rawStationName = language.text(station.names).ifBlank {
                                                if (language == AppLanguage.ARABIC) station.names.english else station.names.arabic
                                            }
                                            val stationName = sanitizeDisplayTitle(rawStationName, rawStationName)
                                            val isPaper = station.deliveryMode == LocalFoodDeliveryMode.PAPER
                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                color = SurfaceWhite,
                                                shape = RoundedCornerShape(16.dp),
                                                border = BorderStroke(1.dp, if (station.active) Outline else AmberBorder),
                                                shadowElevation = 1.dp,
                                            ) {
                                                Column(Modifier.fillMaxWidth()) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .height(4.dp)
                                                            .background(if (station.active) PrimaryEmerald else AmberText),
                                                    )
                                                    Column(
                                                        Modifier.fillMaxWidth().padding(18.dp),
                                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                                    ) {
                                                        Row(
                                                            Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Text(
                                                                stationName,
                                                                style = MaterialTheme.typography.titleLarge,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = TextPrimary,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            StatusPill(
                                                                text = language.text(if (station.active) posLocalText(Res.string.pos_food_online_en, Res.string.pos_food_online_ar) else posLocalText(Res.string.pos_food_offline_en, Res.string.pos_food_offline_ar)),
                                                                caution = !station.active,
                                                            )
                                                            PosLocalizedInfoButton(
                                                                title = posResolvedText(language, Res.string.pos_w18_food_info_details_title_en, Res.string.pos_w18_food_info_details_title_ar),
                                                                entries = listOf(
                                                                    PosTechnicalDetailEntry(foodCopy(FoodCopy.STATION_ID), station.stationId.value),
                                                                ),
                                                            )
                                                        }
                                                        Row(
                                                            Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            StatusPill(
                                                                text = language.text(if (isPaper) posLocalText(Res.string.pos_food_ticket_printer_en, Res.string.pos_food_ticket_printer_ar) else posLocalText(Res.string.pos_food_kitchen_screen_en, Res.string.pos_food_kitchen_screen_ar)),
                                                                info = true,
                                                            )
                                                            Text(
                                                                posResolvedText(language, Res.string.pos_food_updated_en, Res.string.pos_food_updated_ar, updatedTime),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = Muted,
                                                            )
                                                        }
                                                        PosPrimaryButton(
                                                            text = posResolvedText(language, Res.string.pos_food_open_station_queue_en, Res.string.pos_food_open_station_queue_ar),
                                                            onClick = { controller.selectFood(LocalFoodUiQuery.StationTasks(station.stationId), token) },
                                                            enabled = browse,
                                                            modifier = Modifier.fillMaxWidth(),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    repeat(columns - rowStations.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        is LocalFoodUiBody.Tasks -> {
            if (body.tasks.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(
                    glyph = Glyph.ORDER,
                    title = languageEmptyKitchenTitle(isKitchen),
                    subtitle = if (isKitchen) posText(Res.string.pos_food_new_orders_sent_to_this_station_will_en, Res.string.pos_food_new_orders_sent_to_this_station_will_ar) else null,
                )
            }
            if (body.tasks.isNotEmpty()) {
                item("kitchen-kds-ticket-grid") {
                    val language = LocalAppLanguage.current
                    val updatedTime = formatFoodObservedTime(page.observedAt)
                    var statusFilter by remember(page.query) { mutableStateOf(KdsStatusFilter.ALL) }
                    val isBoard = page.query is LocalFoodUiQuery.StationTasks
                    val queuedCount = remember(body.tasks) { body.tasks.count { it.taskState == LocalFoodTaskState.QUEUED } }
                    val preparingCount = remember(body.tasks) { body.tasks.count { it.taskState == LocalFoodTaskState.STARTED } }
                    val readyCount = remember(body.tasks) { body.tasks.count { it.taskState == LocalFoodTaskState.READY } }
                    val visibleTasks = remember(body.tasks, statusFilter, isBoard) {
                        if (!isBoard) body.tasks else when (statusFilter) {
                            KdsStatusFilter.ALL -> body.tasks
                            KdsStatusFilter.QUEUED -> body.tasks.filter { it.taskState == LocalFoodTaskState.QUEUED }
                            KdsStatusFilter.PREPARING -> body.tasks.filter { it.taskState == LocalFoodTaskState.STARTED }
                            KdsStatusFilter.READY -> body.tasks.filter { it.taskState == LocalFoodTaskState.READY }
                        }
                    }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (isBoard) {
                            // Single-row compact KDS status filter pills inline in the KDS header (never a second tab bar).
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PosChip(
                                    selected = statusFilter == KdsStatusFilter.ALL,
                                    onClick = { statusFilter = KdsStatusFilter.ALL },
                                    label = posResolvedText(language, Res.string.pos_w12_b5_kds_filter_all_en, Res.string.pos_w12_b5_kds_filter_all_ar, language.digits(body.tasks.size.toString())),
                                )
                                PosChip(
                                    selected = statusFilter == KdsStatusFilter.QUEUED,
                                    onClick = { statusFilter = KdsStatusFilter.QUEUED },
                                    label = posResolvedText(language, Res.string.pos_w12_b5_kds_filter_queued_en, Res.string.pos_w12_b5_kds_filter_queued_ar, language.digits(queuedCount.toString())),
                                )
                                PosChip(
                                    selected = statusFilter == KdsStatusFilter.PREPARING,
                                    onClick = { statusFilter = KdsStatusFilter.PREPARING },
                                    label = posResolvedText(language, Res.string.pos_w12_b5_kds_filter_preparing_en, Res.string.pos_w12_b5_kds_filter_preparing_ar, language.digits(preparingCount.toString())),
                                )
                                PosChip(
                                    selected = statusFilter == KdsStatusFilter.READY,
                                    onClick = { statusFilter = KdsStatusFilter.READY },
                                    label = posResolvedText(language, Res.string.pos_w12_b5_kds_filter_ready_en, Res.string.pos_w12_b5_kds_filter_ready_ar, language.digits(readyCount.toString())),
                                )
                            }
                        }
                        if (visibleTasks.isEmpty()) {
                            PosEmptyState(
                                glyph = Glyph.FILTER,
                                title = posResolvedText(language, Res.string.pos_w12_b5_kds_filter_empty_en, Res.string.pos_w12_b5_kds_filter_empty_ar),
                                actionLabel = posResolvedText(language, Res.string.pos_w12_b5_kds_show_all_en, Res.string.pos_w12_b5_kds_show_all_ar),
                                onAction = { statusFilter = KdsStatusFilter.ALL },
                            )
                        } else if (isKitchen) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val columns = when {
                                    maxWidth >= 900.dp -> 3
                                    maxWidth >= 560.dp -> 2
                                    else -> 1
                                }
                                val taskRows = remember(visibleTasks, columns) { visibleTasks.chunked(columns) }
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    taskRows.forEachIndexed { rowIdx, rowTasks ->
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            rowTasks.forEachIndexed { colIdx, task ->
                                                val isFirstTask = rowIdx == 0 && colIdx == 0
                                                key("kitchen-task-${task.taskId.value}") {
                                                    val isQueued = task.taskState == LocalFoodTaskState.QUEUED
                                                    val isPreparing = task.taskState == LocalFoodTaskState.STARTED
                                                    val isReady = task.taskState == LocalFoodTaskState.READY
                                                    val isCancelled = task.taskState == LocalFoodTaskState.CANCELLED || task.taskState == LocalFoodTaskState.CANCEL_CONFIRMED
                                                    val accentColor = when {
                                                        isCancelled -> ErrorText
                                                        isQueued -> AmberText
                                                        isPreparing -> InfoText
                                                        else -> PrimaryEmerald
                                                    }
                                                    val borderColor = when {
                                                        isCancelled -> ErrorBorder
                                                        isQueued -> AmberBorder
                                                        isPreparing -> InfoBorder
                                                        else -> SuccessBorder
                                                    }
                                                    val statusLabel = when {
                                                        isQueued -> posResolvedText(language, Res.string.pos_food_queued_en, Res.string.pos_food_queued_ar)
                                                        isPreparing -> posResolvedText(language, Res.string.pos_food_preparing_en, Res.string.pos_food_preparing_ar)
                                                        isReady -> posResolvedText(language, Res.string.pos_food_ready_en, Res.string.pos_food_ready_ar)
                                                        else -> language.text(foodTaskText(task.taskState))
                                                    }
                                                    val cleanRef = sanitizeDisplayTitle(task.serviceReference, task.serviceReference)
                                                    Surface(
                                                        modifier = Modifier.weight(1f).heightIn(min = 248.dp),
                                                        color = SurfaceWhite,
                                                        shape = RoundedCornerShape(16.dp),
                                                        border = BorderStroke(1.5.dp, borderColor),
                                                        shadowElevation = 2.dp,
                                                    ) {
                                                        Column(Modifier.fillMaxWidth()) {
                                                            Box(Modifier.fillMaxWidth().height(5.dp).background(accentColor))
                                                            Column(
                                                                Modifier.fillMaxWidth().padding(16.dp),
                                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                ) {
                                                                    FlowRow(
                                                                        modifier = Modifier.weight(1f),
                                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                                                        itemVerticalAlignment = Alignment.CenterVertically,
                                                                    ) {
                                                                        Surface(
                                                                            color = SurfaceSubtle,
                                                                            shape = RoundedCornerShape(8.dp),
                                                                        ) {
                                                                            Text(
                                                                                isolateIdentifiersInRtl(cleanRef, language),
                                                                                style = MaterialTheme.typography.titleMedium,
                                                                                fontWeight = FontWeight.Bold,
                                                                                color = TextPrimary,
                                                                                maxLines = 2,
                                                                                overflow = TextOverflow.Ellipsis,
                                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                                            )
                                                                        }
                                                                        StatusPill(
                                                                            text = statusLabel,
                                                                            caution = isQueued,
                                                                            info = isPreparing,
                                                                            error = isCancelled,
                                                                        )
                                                                        task.course?.let { courseNum ->
                                                                            StatusPill(text = foodCourseText(courseNum), info = true)
                                                                        }
                                                                    }
                                                                    PosLocalizedInfoButton(
                                                                        title = posResolvedText(language, Res.string.pos_w18_food_info_ticket_details_en, Res.string.pos_w18_food_info_ticket_details_ar),
                                                                        entries = taskReferenceEntries(task),
                                                                    )
                                                                }
                                                                Row(
                                                                    Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                ) {
                                                                    Text(
                                                                        posResolvedText(language, Res.string.pos_food_updated_en, Res.string.pos_food_updated_ar, updatedTime),
                                                                        style = MaterialTheme.typography.bodySmall,
                                                                        color = Muted,
                                                                    )
                                                                    Text("·", style = MaterialTheme.typography.bodySmall, color = Muted)
                                                                    Text(
                                                                        language.text(if (task.deliveryMode == LocalFoodDeliveryMode.PAPER) posLocalText(Res.string.pos_food_paper_en, Res.string.pos_food_paper_ar) else posLocalText(Res.string.pos_food_display_en, Res.string.pos_food_display_ar)),
                                                                        style = MaterialTheme.typography.bodySmall,
                                                                        color = Muted,
                                                                    )
                                                                }
                                                                HorizontalDivider(color = Outline)
                                                                Row(
                                                                    Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                                    verticalAlignment = Alignment.Top,
                                                                ) {
                                                                    Surface(
                                                                        color = Mint,
                                                                        shape = RoundedCornerShape(8.dp),
                                                                    ) {
                                                                        Text(
                                                                            BilingualRtlFormatting.isolateCode("${language.foodQuantity(task.quantity)}×"),
                                                                            style = MaterialTheme.typography.titleMedium,
                                                                            fontWeight = FontWeight.Bold,
                                                                            color = OnMint,
                                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                                        )
                                                                    }
                                                                    Text(
                                                                        sanitizeDisplayTitle(task.description, task.description),
                                                                        style = MaterialTheme.typography.titleMedium,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = TextPrimary,
                                                                        modifier = Modifier.weight(1f),
                                                                    )
                                                                }
                                                                if (task.itemNote.isNotEmpty() || task.seatNote.isNotEmpty()) {
                                                                    Surface(
                                                                        color = AmberSurface,
                                                                        shape = RoundedCornerShape(10.dp),
                                                                        border = BorderStroke(1.dp, AmberBorder),
                                                                        modifier = Modifier.fillMaxWidth(),
                                                                    ) {
                                                                        Column(
                                                                            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                                                        ) {
                                                                            if (task.itemNote.isNotEmpty()) {
                                                                                Text(
                                                                                    task.itemNote,
                                                                                    style = MaterialTheme.typography.bodyMedium,
                                                                                    fontWeight = FontWeight.Medium,
                                                                                    color = AmberText,
                                                                                )
                                                                            }
                                                                            if (task.seatNote.isNotEmpty()) {
                                                                                Text(
                                                                                    isolateIdentifiersInRtl(task.seatNote, language),
                                                                                    style = MaterialTheme.typography.bodySmall,
                                                                                    color = AmberText,
                                                                                )
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                                if (task.preparation == LocalFoodPreparation.CANCEL_PENDING) {
                                                                    Notice(
                                                                        posResolvedText(language, Res.string.pos_food_cancellation_pending_verify_whether_en, Res.string.pos_food_cancellation_pending_verify_whether_ar),
                                                                        caution = true, code = "POS-FOD-017", screen = "food.workflow.screen")
                                                                }
                                                                FlowRow(
                                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                                ) {
                                                                    if (page.query is LocalFoodUiQuery.StationTasks) {
                                                                        task.kitchenBoardAction()?.let { action ->
                                                                            val start = action == LocalAction.FOOD_STATION_START
                                                                            val label = language.text(if (start) posLocalText(Res.string.pos_food_start_preparing_en, Res.string.pos_food_start_preparing_ar)
                                                                                else posLocalText(Res.string.pos_food_mark_ready_en, Res.string.pos_food_mark_ready_ar))
                                                                            val accessibleLabel = language.text(if (start)
                                                                                posLocalText(Res.string.pos_food_start_preparation_for_en, Res.string.pos_food_start_preparation_for_ar, cleanRef)
                                                                                else posLocalText(Res.string.pos_food_mark_ready_22ec6a_en, Res.string.pos_food_mark_ready_22ec6a_ar, cleanRef))
                                                                            PosPrimaryButton(
                                                                                text = label,
                                                                                onClick = {
                                                                                    FoodQuickAutoAdvance.start(controller, state.workflow, action)
                                                                                    controller.chooseKitchenTask(task, action, token)
                                                                                },
                                                                                enabled = state.canStart,
                                                                                glyph = if (start) null else Glyph.CHECK,
                                                                                modifier = Modifier
                                                                                    .semantics { contentDescription = accessibleLabel }
                                                                                    .then(if (isFirstTask) Modifier.spotlightAnchor(TrainingAnchorIds.ORDERS_KITCHEN_BUMP) else Modifier),
                                                                            )
                                                                        }
                                                                    }
                                                                    if (page.query !is LocalFoodUiQuery.Task) {
                                                                        PosSecondaryButton(
                                                                            text = posResolvedText(language, Res.string.pos_food_details_en, Res.string.pos_food_details_ar),
                                                                            onClick = {
                                                                                FoodQuickAutoAdvance.clearIf(controller)
                                                                                controller.selectFood(LocalFoodUiQuery.Task(task.stationId, task.taskId), token)
                                                                            },
                                                                            enabled = browse,
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            repeat(columns - rowTasks.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                visibleTasks.forEach { task ->
                                    key("food-task-${task.taskId.value}") {
                                        val cleanRef = sanitizeDisplayTitle(task.serviceReference, task.serviceReference)
                                        FoodPanel {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(isolateIdentifiersInRtl(cleanRef, language), style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.weight(1f))
                                                StatusPill(
                                                    text = language.text(foodTaskText(task.taskState)),
                                                    caution = task.taskState == LocalFoodTaskState.QUEUED,
                                                    info = task.taskState == LocalFoodTaskState.STARTED,
                                                    error = task.taskState == LocalFoodTaskState.CANCELLED || task.taskState == LocalFoodTaskState.CANCEL_CONFIRMED,
                                                )
                                                StatusPill(foodCopy(if (task.deliveryMode == LocalFoodDeliveryMode.PAPER) FoodCopy.PAPER else FoodCopy.DISPLAY), info = true)
                                                task.course?.let { courseNum -> StatusPill(foodCourseText(courseNum), info = true) }
                                                PosLocalizedInfoButton(
                                                    title = posResolvedText(language, Res.string.pos_w18_food_info_ticket_details_en, Res.string.pos_w18_food_info_ticket_details_ar),
                                                    entries = taskReferenceEntries(task),
                                                )
                                            }
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(sanitizeDisplayTitle(task.description, task.description), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
                                                FoodQuantity(task.quantity)
                                            }
                                            Text("${foodCopy(FoodCopy.PREPARATION)}: ${language.text(foodPreparationText(task.preparation))}", style = MaterialTheme.typography.bodyMedium, color = Muted)
                                            if (task.itemNote.isNotEmpty()) Text("${foodCopy(FoodCopy.ITEM_NOTE)}: ${task.itemNote}", style = MaterialTheme.typography.bodySmall, color = Muted)
                                            if (task.seatNote.isNotEmpty()) Text("${posResolvedText(language, Res.string.pos_food_line_seat_note_en, Res.string.pos_food_line_seat_note_ar)}: ${isolateIdentifiersInRtl(task.seatNote, language)}", style = MaterialTheme.typography.bodySmall, color = Muted)
                                            if (page.query !is LocalFoodUiQuery.Task) {
                                                PosSecondaryButton(
                                                    text = foodCopy(FoodCopy.OPEN_TASK),
                                                    onClick = { controller.selectFood(LocalFoodUiQuery.Task(task.stationId, task.taskId), token) },
                                                    enabled = browse,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        is LocalFoodUiBody.Recipients -> {
            item("food-recipients-help") {
                val language = LocalAppLanguage.current
                val recipientHeaderEntries = buildList {
                    add(PosTechnicalDetailEntry(foodCopy(FoodCopy.ORDER_ID), body.orderId.value))
                    add(PosTechnicalDetailEntry(foodCopy(FoodCopy.ORDER_STORAGE), body.orderStorageRevision.value.toString()))
                    body.financial?.let { fin ->
                        add(PosTechnicalDetailEntry(foodCopy(FoodCopy.COLLECTION_ID), fin.collectionId.value))
                        add(PosTechnicalDetailEntry(foodCopy(FoodCopy.COLLECTION_REVISION), fin.collectionDomainRevision.value.toString()))
                    }
                }
                FoodPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        CardHeading(
                            title = foodCopy(FoodCopy.CHOOSE_RECIPIENT),
                            subtitle = foodCopy(FoodCopy.RECIPIENT_HELP),
                            modifier = Modifier.weight(1f),
                        )
                        PosLocalizedInfoButton(
                            title = posResolvedText(language, Res.string.pos_w18_food_info_order_ref_en, Res.string.pos_w18_food_info_order_ref_ar),
                            entries = recipientHeaderEntries,
                        )
                    }
                    body.financial?.let { FoodFinancialResponsibility(it, showDisclosure = false) }
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), info = true, screen = "food.handoff")
                }
            }
            if (body.recipients.isEmpty() && state.readProblem == null) item("food-recipients-empty") {
                PosEmptyState(glyph = Glyph.PERSON, title = foodCopy(FoodCopy.NO_RECIPIENTS))
            }
            items(body.recipients, key = { "food-recipient-${it.actorId.value}" }, contentType = { "food-recipient" }) { recipient ->
                val language = LocalAppLanguage.current
                val cleanLabel = sanitizeDisplayTitle(recipient.label, recipient.label)
                FoodPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(cleanLabel, style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.weight(1f))
                        PosLocalizedInfoButton(
                            title = posResolvedText(language, Res.string.pos_w18_food_info_recipient_details_en, Res.string.pos_w18_food_info_recipient_details_ar),
                            entries = listOf(PosTechnicalDetailEntry(foodCopy(FoodCopy.RECIPIENT_ID), recipient.actorId.value)),
                        )
                    }
                    val choose = foodCopy(FoodCopy.SELECT_RECIPIENT)
                    PosPrimaryButton(
                        text = choose,
                        onClick = { controller.chooseFoodRecipient(recipient.actorId, token) },
                        enabled = state.canStart && forms.any { it.action == LocalAction.FOOD_OFFER_HANDOFF },
                        glyph = Glyph.CHECK,
                        modifier = Modifier.semantics { contentDescription = "$choose · $cleanLabel" },
                    )
                }
            }
        }
        is LocalFoodUiBody.Incoming -> {
            item("food-incoming-help") {
                FoodPanel {
                    CardHeading(foodCopy(FoodCopy.INBOX))
                    Notice(foodCopy(if (body.cursorExpired) FoodCopy.INBOX_CURSOR_EXPIRED else FoodCopy.INBOX_HELP), caution = body.cursorExpired, code = "POS-FOD-016", screen = "food.workflow.screen")
                    if (!body.cursorExpired && page.next != null) Notice(foodCopy(FoodCopy.INBOX_PROGRESS))
                    if (!body.cursorExpired && body.offers.isEmpty()) Text(foodCopy(
                        if (page.next == null) FoodCopy.INBOX_PAGE_EMPTY else FoodCopy.INBOX_SCANNING_EMPTY),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
            items(body.offers, key = { "food-incoming-${it.check.orderId.value}-${it.check.handoffId?.value.orEmpty()}" }, contentType = { "food-incoming" }) { offer ->
                val language = LocalAppLanguage.current
                val offeredAtIso = BilingualRtlFormatting.isolateCode(offer.offeredAt.canonicalString())
                FoodPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FoodCheckHeader(offer.check, showReferenceDetails = false)
                        }
                        PosLocalizedInfoButton(
                            title = posResolvedText(language, Res.string.pos_w18_food_info_check_details_en, Res.string.pos_w18_food_info_check_details_ar),
                            entries = checkReferenceEntries(offer.check, offer.financial),
                            extraContent = {
                                Text(foodCopy(FoodCopy.TABLE_REFERENCE), style = MaterialTheme.typography.bodySmall, color = Muted)
                            },
                        )
                    }
                    offer.financial?.let { FoodFinancialResponsibility(it, showDisclosure = false) }
                    Text("${foodCopy(FoodCopy.OFFERED_AT)}: $offeredAtIso", style = MaterialTheme.typography.bodySmall, color = Muted)
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), info = true, screen = "food.handoff")
                    PosSecondaryButton(
                        text = foodCopy(FoodCopy.REVIEW_HANDOFF),
                        onClick = {
                            controller.selectFood(
                                LocalFoodUiQuery.IncomingKnownOrder(offer.check.orderId, offer.check.handoffId, offer.check.orderStorageRevision),
                                token,
                            )
                        },
                        enabled = browse,
                        glyph = Glyph.ARROW_FORWARD,
                    )
                }
            }
        }
        is LocalFoodUiBody.Handoff -> {
            item("food-handoff") {
                val language = LocalAppLanguage.current
                FoodPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CardHeading(foodCopy(FoodCopy.REVIEW_HANDOFF), modifier = Modifier.weight(1f))
                        PosLocalizedInfoButton(
                            title = posResolvedText(language, Res.string.pos_w18_food_info_check_details_en, Res.string.pos_w18_food_info_check_details_ar),
                            entries = checkReferenceEntries(body.check, body.financial),
                            extraContent = {
                                Text(foodCopy(FoodCopy.TABLE_REFERENCE), style = MaterialTheme.typography.bodySmall, color = Muted)
                            },
                        )
                    }
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), info = true, screen = "food.handoff")
                    FoodCheckHeader(body.check, showReferenceDetails = false)
                    FoodQuote(body.originalQuotedTotal, body.chargeResolutionRequired)
                    body.financial?.let { FoodFinancialResponsibility(it, showDisclosure = false) }
                }
            }
            items(body.portions, key = { "food-handoff-portion-${it.portionId.value}" }, contentType = { "food-handoff-portion" }) { portion ->
                val language = LocalAppLanguage.current
                FoodPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            sanitizeDisplayTitle(portion.description, portion.description),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        FoodQuantity(portion.quantity)
                        PosLocalizedInfoButton(
                            title = posResolvedText(language, Res.string.pos_w18_food_info_item_ref_en, Res.string.pos_w18_food_info_item_ref_ar),
                            entries = portionReferenceEntries(portion),
                        )
                    }
                    FoodPortion(portion, showTitle = false, showDisclosure = false)
                }
            }
        }
    }
    if (page.next != null) item("food-next") {
        PosSecondaryButton(
            text = foodCopy(if (page.body is LocalFoodUiBody.Incoming) FoodCopy.CONTINUE_INCOMING else FoodCopy.NEXT),
            onClick = { controller.refresh(token, nextPage = true) },
            enabled = !state.working && !state.formFrozen && (state.form == null || state.form.descriptor.action in foodSelectionActions && !state.recoveryRequired),
            glyph = Glyph.ARROW_FORWARD,
        )
    }
}

/** Adaptive modal sheet for customizing dish choice variants, servings, course/hold, and notes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodMenuCustomizeModalSheet(
    recipe: LocalFoodUiRecipe,
    canSelect: Boolean,
    maxServings: Int,
    onDismiss: () -> Unit,
    onAdd: (choiceId: DomainId, count: Int, itemNote: String, seatNote: String, course: Int?, held: Boolean) -> Unit,
) {
    val language = LocalAppLanguage.current
    var selectedChoiceId by remember(recipe.recipeId, recipe.choices) { mutableStateOf(recipe.choices.first().choiceId) }
    val selectedChoice = recipe.choices.firstOrNull { it.choiceId == selectedChoiceId } ?: recipe.choices.first()
    var servingCount by remember(recipe.recipeId) { mutableIntStateOf(1) }
    val clampedCount = servingCount.coerceIn(1, maxServings.coerceAtLeast(1))
    var selectedCourse by remember(recipe.recipeId) { mutableStateOf<Int?>(null) }
    var holdSelected by remember(recipe.recipeId) { mutableStateOf(false) }
    var itemNote by remember(recipe.recipeId) { mutableStateOf("") }
    var seatNote by remember(recipe.recipeId) { mutableStateOf("") }

    val rawSelectedName = language.text(selectedChoice.names).ifBlank {
        if (language == AppLanguage.ARABIC) selectedChoice.names.english else selectedChoice.names.arabic
    }
    val selectedName = sanitizeDisplayTitle(rawSelectedName, rawSelectedName)
    val addLabel = posResolvedText(
        language,
        Res.string.pos_r2_food_add_to_check_en,
        Res.string.pos_r2_food_add_to_check_ar,
        clampedCount.toString(),
        language.digits(clampedCount.toString()),
    )

    val recipeEntries = buildList {
        add(PosTechnicalDetailEntry(foodCopy(FoodCopy.RECIPE_ID), recipe.recipeId.value))
        add(PosTechnicalDetailEntry(foodCopy(FoodCopy.RECIPE_REVISION), recipe.recipeRevision.value.toString()))
        add(PosTechnicalDetailEntry(posText(Res.string.pos_food_sku_label_en, Res.string.pos_food_sku_label_ar), recipe.outputSkuId.value))
        add(PosTechnicalDetailEntry(foodCopy(FoodCopy.UNIT_ID), recipe.portionQuantity.unitId.value))
        add(PosTechnicalDetailEntry(foodCopy(FoodCopy.CHOICE_ID), selectedChoice.choiceId.value))
        selectedChoice.modifierIds.forEach { modId ->
            add(PosTechnicalDetailEntry(foodCopy(FoodCopy.MODIFIERS), modId.value))
        }
    }

    PosModalSheet(
        visible = true,
        onDismissRequest = onDismiss,
        title = selectedName,
        subtitle = BilingualRtlFormatting.isolateCode("${language.foodQuantity(recipe.portionQuantity)} ×"),
        headerActions = {
            PosLocalizedInfoButton(
                title = posResolvedText(language, Res.string.pos_w18_food_info_dish_details_en, Res.string.pos_w18_food_info_dish_details_ar),
                entries = recipeEntries,
                extraContent = if (selectedChoice.modifierIds.isEmpty()) {
                    {
                        Text(foodCopy(FoodCopy.NO_MODIFIERS), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                } else null,
            )
        },
        footer = {
            PosSecondaryButton(
                text = posResolvedText(language, Res.string.pos_w12_b5_cancel_en, Res.string.pos_w12_b5_cancel_ar),
                onClick = onDismiss,
            )
            Spacer(Modifier.weight(1f))
            PosPrimaryButton(
                text = addLabel,
                onClick = {
                    onAdd(selectedChoice.choiceId, clampedCount, itemNote, seatNote, selectedCourse, holdSelected)
                },
                enabled = canSelect,
                glyph = Glyph.PLUS,
                modifier = Modifier.semantics { contentDescription = "$addLabel · $selectedName" },
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (recipe.choices.size > 1) {
                Text(posResolvedText(language, Res.string.pos_r2_food_choose_variant_en, Res.string.pos_r2_food_choose_variant_ar), style = MaterialTheme.typography.labelLarge, color = Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    recipe.choices.forEach { choice ->
                        key(choice.choiceId) {
                            val rawChoiceLabel = language.text(choice.names).ifBlank {
                                if (language == AppLanguage.ARABIC) choice.names.english else choice.names.arabic
                            }
                            val choiceLabel = sanitizeDisplayTitle(rawChoiceLabel, rawChoiceLabel)
                            PosChip(
                                selected = choice.choiceId == selectedChoice.choiceId,
                                onClick = { selectedChoiceId = choice.choiceId },
                                enabled = recipe.active,
                                label = choiceLabel,
                            )
                        }
                    }
                }
            }
            if (selectedChoice.modifierIds.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    selectedChoice.modifierIds.forEachIndexed { idx, _ ->
                        StatusPill(
                            posResolvedText(
                                language,
                                Res.string.pos_w12_b5_modifier_option_en,
                                Res.string.pos_w12_b5_modifier_option_ar,
                                language.digits((idx + 1).toString()),
                            ),
                            info = true,
                        )
                    }
                }
            }
            PosQuantityStepper(
                value = clampedCount,
                onValueChange = { servingCount = it },
                min = 1,
                max = maxServings.coerceAtLeast(1),
                enabled = canSelect,
                label = posResolvedText(language, Res.string.pos_r2_food_servings_stepper_en, Res.string.pos_r2_food_servings_stepper_ar),
                quickPresets = if (maxServings >= 4) listOf(1, 2, 3, 4) else emptyList(),
            )
            Text(posResolvedText(language, Res.string.pos_r2_food_course_selector_en, Res.string.pos_r2_food_course_selector_ar), style = MaterialTheme.typography.labelLarge, color = Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FOOD_COURSE_OPTIONS.forEach { courseOption ->
                    PosChip(
                        selected = selectedCourse == courseOption,
                        onClick = { selectedCourse = courseOption },
                        enabled = canSelect,
                        label = foodCourseText(courseOption),
                    )
                }
                PosChip(
                    selected = holdSelected,
                    onClick = { holdSelected = !holdSelected },
                    enabled = canSelect,
                    label = posResolvedText(language, Res.string.pos_r2_food_hold_toggle_en, Res.string.pos_r2_food_hold_toggle_ar),
                    leadingGlyph = Glyph.CLOCK,
                )
            }
            OutlinedTextField(
                value = itemNote,
                onValueChange = { if (it.length <= 240) itemNote = it },
                enabled = canSelect,
                singleLine = true,
                label = { Text(posResolvedText(language, Res.string.pos_r2_food_optional_item_note_en, Res.string.pos_r2_food_optional_item_note_ar)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = seatNote,
                onValueChange = { if (it.length <= 160) seatNote = it },
                enabled = canSelect,
                singleLine = true,
                label = { Text(posResolvedText(language, Res.string.pos_r2_food_optional_seat_note_en, Res.string.pos_r2_food_optional_seat_note_ar)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun foodModifierCountLabel(count: Int, language: AppLanguage): String = when {
    count == 1 -> posResolvedText(
        language,
        Res.string.pos_r2_food_modifier_count_one_en,
        Res.string.pos_r2_food_modifier_count_one_ar,
    )
    count == 2 -> posResolvedText(
        language,
        Res.string.pos_r2_food_modifier_count_two_en,
        Res.string.pos_r2_food_modifier_count_two_ar,
    )
    count % 100 in 3..10 -> posResolvedText(
        language,
        Res.string.pos_r2_food_modifier_count_few_en,
        Res.string.pos_r2_food_modifier_count_few_ar,
        count.toString(),
        language.digits(count.toString()),
    )
    else -> posResolvedText(
        language,
        Res.string.pos_r2_food_modifier_count_en,
        Res.string.pos_r2_food_modifier_count_ar,
        count.toString(),
        language.digits(count.toString()),
    )
}
