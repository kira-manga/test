package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.DomainId

/**
 * Standalone adaptive table modal sheet hoisted outside [LazyListScope] so tapping tables on
 * arbitrarily large floors always opens the modal regardless of scroll position.
 */
@Composable
internal fun FoodFloorTableModalHost(
    body: LocalFoodUiBody.Table,
    cachedTables: LocalFoodUiBody.Tables,
    knownFloors: List<LocalFoodUiFloor>,
    foodTableAssignmentsOnly: Boolean,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget?,
    onDismiss: () -> Unit,
    onSelectFood: (LocalFoodUiQuery) -> Unit,
) {
    val language = LocalAppLanguage.current
    if (LocalNavigationEventDispatcherOwner.current != null) {
        PosBackHandler(if (browse) onDismiss else null)
    }
    val tableDisplayName = cleanTableDisplayName(
        table = body.table,
        allTables = cachedTables.tables,
        index = cachedTables.tables.indexOfFirst { it.id == body.table.id }.coerceAtLeast(0),
        language = language,
    )
    val floorDisplayName = cleanFloorDisplayName(body.floor, knownFloors, 0, language)
    PosModalSheet(
        visible = true,
        onDismissRequest = onDismiss,
        title = tableDisplayName,
        subtitle = floorDisplayName,
        headerActions = {
            PosLocalizedInfoButton(
                title = posResolvedText(language, Res.string.pos_w18_food_info_table_details_en, Res.string.pos_w18_food_info_table_details_ar),
                entries = tableDetailEntries(body.floor, body.table, body.tableState, language),
            )
        },
        footer = {
            Spacer(Modifier.weight(1f))
            PosSecondaryButton(
                text = posResolvedText(language, Res.string.pos_w18_food_table_sheet_close_en, Res.string.pos_w18_food_table_sheet_close_ar),
                onClick = onDismiss,
                enabled = browse,
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TableStatusAndChecksBody(
                body = body,
                foodTableAssignmentsOnly = foodTableAssignmentsOnly,
                browse = browse,
                assignment = assignment,
                onSelectFood = onSelectFood,
            )
        }
    }
}

/** Read-only table selection uses the existing controller and attachment lifetime. */
internal fun LazyListScope.localFoodFloorContent(
    body: LocalFoodUiBody,
    controller: LocalWorkflowController,
    token: NavigationToken,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget? = null,
    sessionScopeKey: String? = null,
): Unit =
    localFoodFloorContent(
        body = body,
        foodTableAssignmentsOnly = controller.foodTableAssignmentsOnly,
        browse = browse,
        assignment = assignment,
        floorSession = controller.retailPhysical.foodUiSession,
        sessionScopeKey = sessionScopeKey,
        onSelectFood = { controller.browseFood(it, token) },
    )

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
internal fun LazyListScope.localFoodFloorContent(
    body: LocalFoodUiBody,
    foodTableAssignmentsOnly: Boolean,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget? = null,
    onSelectFood: (LocalFoodUiQuery) -> Unit,
    floorSession: FoodUiSessionStateHolder? = null,
    sessionScopeKey: String? = null,
) {
    val floorSnapshot = floorSession?.floorSnapshot ?: FoodFloorUiState()
    val effectiveScopeMatches = sessionScopeKey == null ||
        floorSnapshot.sessionScopeKey == null ||
        floorSnapshot.sessionScopeKey == sessionScopeKey
    val knownFloors = if (effectiveScopeMatches) floorSnapshot.knownFloors else emptyList()
    val cachedTables = if (effectiveScopeMatches) floorSnapshot.cachedTables else null
    val modalTableId = if (effectiveScopeMatches) floorSnapshot.modalTableId else null
    val gridWidthDp = floorSession?.gridWidthDp ?: 960f

    // Hoist PosModalSheet into a pinned zero-height stickyHeader BEFORE any table rows so tapping
    // tables on large floors always mounts and displays the modal regardless of scroll position.
    if (body is LocalFoodUiBody.Table &&
        modalTableId == body.table.id &&
        cachedTables != null &&
        cachedTables.floor.id == body.floor.id
    ) {
        stickyHeader(key = "food-selected-table-sheet") {
            Box(modifier = Modifier.size(0.dp)) {
                FoodFloorTableModalHost(
                    body = body,
                    cachedTables = cachedTables,
                    knownFloors = knownFloors,
                    foodTableAssignmentsOnly = foodTableAssignmentsOnly,
                    browse = browse,
                    assignment = assignment,
                    onDismiss = {
                        floorSession?.clearTableModal()
                        onSelectFood(LocalFoodUiQuery.FloorTables(body.floor.id, assignment = assignment))
                    },
                    onSelectFood = { query ->
                        floorSession?.clearTableModal()
                        onSelectFood(query)
                    },
                )
            }
        }
    }

    item("food-floor-scope") {
        val language = LocalAppLanguage.current
        val hasShellTopBar = LocalTopBarOverrideRegistry.current != null
        LaunchedEffect(floorSession, sessionScopeKey, body) {
            if (floorSession != null) {
                floorSession.ensureSessionScope(sessionScopeKey)
                when (body) {
                    is LocalFoodUiBody.Floors -> floorSession.syncFloors(sessionScopeKey, body.floors)
                    is LocalFoodUiBody.Tables -> floorSession.syncTables(sessionScopeKey, body)
                    else -> Unit
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widthDp = maxWidth.value
            LaunchedEffect(floorSession, widthDp) {
                if (floorSession != null && widthDp > 0f) {
                    floorSession.gridWidthDp = widthDp
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    language.text(
                        if (assignment == null && foodTableAssignmentsOnly) posLocalText(Res.string.pos_food_browse_configured_floors_and_tables_en, Res.string.pos_food_browse_configured_floors_and_tables_ar)
                        else if (assignment == null) posLocalText(Res.string.pos_food_open_a_floor_or_table_to_view_your_a_en, Res.string.pos_food_open_a_floor_or_table_to_view_your_a_ar)
                        else posLocalText(Res.string.pos_food_choose_an_active_destination_table_b_en, Res.string.pos_food_choose_an_active_destination_table_b_ar),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                if (assignment != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                floorSession?.clearTableModal()
                                onSelectFood(LocalFoodUiQuery.TableAssignment(assignment.orderId, assignment.expectedOrderStorageRevision))
                            },
                            enabled = browse,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(posResolvedText(language, Res.string.pos_food_review_current_assignment_again_en, Res.string.pos_food_review_current_assignment_again_ar))
                        }
                        if (!hasShellTopBar) {
                            OutlinedButton(
                                onClick = {
                                    floorSession?.clearTableModal()
                                    onSelectFood(LocalFoodUiQuery.Check(assignment.orderId))
                                },
                                enabled = browse,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posResolvedText(language, Res.string.pos_food_back_to_check_en, Res.string.pos_food_back_to_check_ar))
                            }
                        }
                    }
                }
            }
        }
    }
    when (body) {
        is LocalFoodUiBody.Floors -> {
            if (body.floors.isEmpty()) item("food-floor-empty") {
                PosEmptyState(
                    glyph = Glyph.GRID,
                    title = posText(Res.string.pos_food_no_floors_configured_en, Res.string.pos_food_no_floors_configured_ar),
                    subtitle = posText(Res.string.pos_food_no_floors_were_returned_on_this_page_en, Res.string.pos_food_no_floors_were_returned_on_this_page_ar),
                )
            }
            if (body.floors.size > 1) {
                item("food-floor-selector-pills") {
                    InlineFloorSelectorStrip(
                        floors = body.floors,
                        activeFloorId = null,
                        browse = browse,
                        assignment = assignment,
                        onSelectFloor = { floorId ->
                            floorSession?.clearTableModal()
                            onSelectFood(LocalFoodUiQuery.FloorTables(floorId, assignment = assignment))
                        },
                        onShowAllFloors = null,
                    )
                }
            }
            itemsIndexed(body.floors, key = { _, floor -> "food-floor-${floor.id.value}" }, contentType = { _, _ -> "food-floor" }) { idx, floor ->
                val language = LocalAppLanguage.current
                val displayName = cleanFloorDisplayName(floor, body.floors, idx, language)
                val actionSubtitle = language.text(
                    if (assignment == null && foodTableAssignmentsOnly)
                        posLocalText(Res.string.pos_food_browse_tables_in_en, Res.string.pos_food_browse_tables_in_ar, displayName)
                    else if (assignment == null)
                        posLocalText(Res.string.pos_food_open_configuration_and_tables_en, Res.string.pos_food_open_configuration_and_tables_ar, displayName)
                    else
                        posLocalText(Res.string.pos_food_choose_a_table_in_en, Res.string.pos_food_choose_a_table_in_ar, displayName),
                )
                PosListCard(
                    title = displayName,
                    subtitle = actionSubtitle,
                    leadingGlyph = Glyph.GRID,
                    status = HumanizedStatus(
                        label = language.text(
                            if (floor.active) posLocalText(Res.string.pos_food_active_en, Res.string.pos_food_active_ar)
                            else posLocalText(Res.string.pos_food_disabled_en, Res.string.pos_food_disabled_ar),
                        ),
                        caution = !floor.active,
                    ),
                    infoDetailsTitle = posResolvedText(language, Res.string.pos_w18_food_info_floor_details_en, Res.string.pos_w18_food_info_floor_details_ar),
                    infoDetailsEntries = floorDetailEntries(floor, language),
                    enabled = browse && (assignment == null || floor.active),
                    onClick = {
                        floorSession?.clearTableModal()
                        onSelectFood(LocalFoodUiQuery.FloorTables(floor.id, assignment = assignment))
                    },
                )
            }
        }
        is LocalFoodUiBody.Tables -> {
            floorTablesItems(
                body = body,
                knownFloors = knownFloors,
                gridWidthDp = gridWidthDp,
                browse = browse,
                assignment = assignment,
                floorSession = floorSession,
                sessionScopeKey = sessionScopeKey,
                onSelectFood = onSelectFood,
            )
        }
        is LocalFoodUiBody.Table -> {
            if (modalTableId == body.table.id &&
                cachedTables != null &&
                cachedTables.floor.id == body.floor.id
            ) {
                floorTablesItems(
                    body = cachedTables,
                    knownFloors = knownFloors,
                    gridWidthDp = gridWidthDp,
                    browse = browse,
                    assignment = assignment,
                    floorSession = floorSession,
                    sessionScopeKey = sessionScopeKey,
                    onSelectFood = onSelectFood,
                )
            } else {
                // Direct deep-link route (`AppRoute.FoodTable`) preserved cleanly.
                item("food-selected-table") {
                    val language = LocalAppLanguage.current
                    val hasShellTopBar = LocalTopBarOverrideRegistry.current != null
                    val cleanFloorName = cleanFloorDisplayName(body.floor, knownFloors, 0, language)
                    val cleanTableName = cleanTableDisplayName(body.table, listOf(body.table), 0, language)
                    val navigateUpToFloorTables: () -> Unit = {
                        if (browse) {
                            floorSession?.clearTableModal()
                            onSelectFood(LocalFoodUiQuery.FloorTables(body.floor.id, assignment = assignment))
                        }
                    }
                    RegisterPosTopBarOverride(
                        active = true,
                        title = cleanTableName,
                        parentTitle = cleanFloorName,
                        onNavigateUp = navigateUpToFloorTables,
                    )
                    if (LocalNavigationEventDispatcherOwner.current != null && (assignment != null || foodTableAssignmentsOnly)) {
                        PosBackHandler(if (browse) navigateUpToFloorTables else null)
                    }
                    PosCard(padding = PaddingValues(18.dp)) {
                        FloorHeader(
                            floor = body.floor,
                            displayName = cleanFloorName,
                            extraDetailEntries = tableDetailEntries(body.floor, body.table, body.tableState, language),
                        )
                        HorizontalDivider(color = Outline)
                        TableHeader(body.table, displayName = cleanTableName)
                        TableStatusAndChecksBody(
                            body = body,
                            foodTableAssignmentsOnly = foodTableAssignmentsOnly,
                            browse = browse,
                            assignment = assignment,
                            onSelectFood = onSelectFood,
                        )
                        if (!hasShellTopBar) {
                            OutlinedButton(
                                onClick = navigateUpToFloorTables,
                                enabled = browse,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posResolvedText(language, Res.string.pos_food_back_to_floor_tables_en, Res.string.pos_food_back_to_floor_tables_ar))
                            }
                        }
                    }
                }
            }
        }
        else -> error("food.floor.body.invalid")
    }
}

private fun LazyListScope.floorTablesItems(
    body: LocalFoodUiBody.Tables,
    knownFloors: List<LocalFoodUiFloor>,
    gridWidthDp: Float,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget?,
    floorSession: FoodUiSessionStateHolder?,
    sessionScopeKey: String?,
    onSelectFood: (LocalFoodUiQuery) -> Unit,
) {
    val switcherFloors = knownFloors.takeIf { floors ->
        floors.size > 1 && floors.any { it.id == body.floor.id }
    }
    if (switcherFloors != null) {
        item("food-floor-inline-switcher") {
            InlineFloorSelectorStrip(
                floors = switcherFloors,
                activeFloorId = body.floor.id,
                browse = browse,
                assignment = assignment,
                onSelectFloor = { floorId ->
                    if (floorId != body.floor.id) {
                        floorSession?.clearTableModal()
                        onSelectFood(LocalFoodUiQuery.FloorTables(floorId, assignment = assignment))
                    }
                },
                onShowAllFloors = {
                    floorSession?.clearTableModal()
                    onSelectFood(LocalFoodUiQuery.FloorDirectory(assignment = assignment))
                },
            )
        }
    }
    item("food-floor-definition") {
        val language = LocalAppLanguage.current
        val tokens = LocalUkkeraTokens.current
        val floorDisplayName = cleanFloorDisplayName(body.floor, knownFloors, 0, language)
        val floorAndTableEntries = buildList {
            addAll(floorDetailEntries(body.floor, language))
            body.tables.forEachIndexed { idx, table ->
                val tableName = cleanTableDisplayName(table, body.tables, idx, language)
                add(
                    PosTechnicalDetailEntry(
                        label = "$tableName · ${posResolvedText(language, Res.string.pos_food_table_id_en, Res.string.pos_food_table_id_ar)}",
                        value = table.id.value,
                    ),
                )
            }
        }
        Surface(
            color = tokens.surface.sunken,
            shape = RoundedCornerShape(tokens.radius.xl),
            border = BorderStroke(1.dp, tokens.border.subtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                FloorHeader(
                    floor = body.floor,
                    displayName = floorDisplayName,
                    extraDetailEntries = floorAndTableEntries,
                )
            }
        }
    }
    if (body.tables.isEmpty()) item("food-table-empty") {
        PosEmptyState(
            glyph = Glyph.GRID,
            title = posText(Res.string.pos_food_no_tables_on_this_floor_en, Res.string.pos_food_no_tables_on_this_floor_ar),
            subtitle = posText(Res.string.pos_food_no_tables_were_returned_on_this_page_en, Res.string.pos_food_no_tables_were_returned_on_this_page_ar),
        )
    }
    if (body.tables.isNotEmpty()) {
        val columns = when {
            gridWidthDp >= 960f -> 4
            gridWidthDp >= 680f -> 3
            gridWidthDp >= 420f -> 2
            else -> 1
        }
        val indexedTables = body.tables.withIndex().toList()
        val tableRows = indexedTables.chunked(columns)
        items(
            tableRows,
            key = { row -> "food-table-row-${row.joinToString(",") { it.value.id.value }}" },
            contentType = { "food-table-row" },
        ) { rowTables ->
            val language = LocalAppLanguage.current
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowTables.forEach { (idx, table) ->
                    key("food-table-${table.id.value}") {
                        val displayName = cleanTableDisplayName(table, body.tables, idx, language)
                        val tileEnabled = browse && (assignment == null || body.floor.active && table.active)
                        val actionLabel = language.text(
                            if (assignment == null)
                                posLocalText(Res.string.pos_food_open_table_definition_en, Res.string.pos_food_open_table_definition_ar, displayName)
                            else
                                posLocalText(Res.string.pos_food_review_destination_table_en, Res.string.pos_food_review_destination_table_ar, displayName),
                        )
                        Surface(
                            onClick = {
                                floorSession?.openTableModal(sessionScopeKey, body, table.id)
                                onSelectFood(LocalFoodUiQuery.TableDefinition(table.id, assignment))
                            },
                            enabled = tileEnabled,
                            modifier = Modifier.weight(1f).heightIn(min = 132.dp),
                            color = SurfaceWhite,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, if (table.active) Outline else AmberBorder),
                            shadowElevation = if (tileEnabled) 1.dp else 0.dp,
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .background(if (table.active) PrimaryEmerald else AmberText),
                                )
                                Column(
                                    Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PosIcon(Glyph.GRID, tint = if (table.active) PrimaryEmerald else Muted, size = 18.dp)
                                        Text(
                                            displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    StatusPill(
                                        text = language.text(if (table.active) posLocalText(Res.string.pos_food_active_en, Res.string.pos_food_active_ar) else posLocalText(Res.string.pos_food_disabled_en, Res.string.pos_food_disabled_ar)),
                                        caution = !table.active,
                                    )
                                    Text(
                                        actionLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PrimaryEmerald,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
                repeat(columns - rowTables.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun InlineFloorSelectorStrip(
    floors: List<LocalFoodUiFloor>,
    activeFloorId: DomainId?,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget?,
    onSelectFloor: (DomainId) -> Unit,
    onShowAllFloors: (() -> Unit)?,
) {
    val language = LocalAppLanguage.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onShowAllFloors != null) {
            PosChip(
                selected = activeFloorId == null,
                enabled = browse,
                onClick = onShowAllFloors,
                label = posResolvedText(language, Res.string.pos_w18_food_floor_all_en, Res.string.pos_w18_food_floor_all_ar),
                leadingGlyph = Glyph.GRID,
            )
        }
        floors.forEachIndexed { idx, floor ->
            val label = cleanFloorDisplayName(floor, floors, idx, language)
            PosChip(
                selected = activeFloorId == floor.id,
                enabled = browse && (assignment == null || floor.active),
                onClick = { onSelectFloor(floor.id) },
                label = label,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TableStatusAndChecksBody(
    body: LocalFoodUiBody.Table,
    foodTableAssignmentsOnly: Boolean,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget?,
    onSelectFood: (LocalFoodUiQuery) -> Unit,
) {
    val language = LocalAppLanguage.current
    if (assignment != null || foodTableAssignmentsOnly) return
    val state = body.tableState
    if (state != null) {
        val guestsIso = BilingualRtlFormatting.isolateCode(language.digits(state.guestCount.toString()))
        val occupancyLabel = when (state.occupancy.uppercase()) {
            "AVAILABLE" -> posResolvedText(language, Res.string.pos_food_occupancy_available_en, Res.string.pos_food_occupancy_available_ar)
            "SEATED" -> posResolvedText(language, Res.string.pos_food_occupancy_seated_en, Res.string.pos_food_occupancy_seated_ar)
            "DIRTY_CLEANING" -> posResolvedText(language, Res.string.pos_food_occupancy_dirty_cleaning_en, Res.string.pos_food_occupancy_dirty_cleaning_ar)
            else -> BilingualRtlFormatting.isolateCode(state.occupancy)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusPill(
                text = posResolvedText(language, Res.string.pos_food_occupancy_en, Res.string.pos_food_occupancy_ar, occupancyLabel, occupancyLabel),
                info = true,
            )
            StatusPill(
                text = posResolvedText(language, Res.string.pos_food_guests_en, Res.string.pos_food_guests_ar, state.guestCount, guestsIso),
            )
        }
        state.checks.forEachIndexed { idx, check ->
            val seqNumber = language.digits((idx + 1).toString())
            val portionsIso = BilingualRtlFormatting.isolateCode(language.digits(check.portionIds.size.toString()))
            val currencyIso = BilingualRtlFormatting.isolateCode(check.currencyCode)
            val seatLine = if (check.seats.isNotEmpty()) {
                posResolvedText(
                    language,
                    Res.string.pos_food_seats_en,
                    Res.string.pos_food_seats_ar,
                    check.seats.joinToString { "${BilingualRtlFormatting.isolateCode("#${language.digits(it.seatNumber.toString())}")} ${it.guestLabel}" },
                )
            } else null
            PosListCard(
                title = posResolvedText(language, Res.string.pos_w18_food_check_seq_en, Res.string.pos_w18_food_check_seq_ar, seqNumber),
                subtitle = posResolvedText(language, Res.string.pos_food_portions_en, Res.string.pos_food_portions_ar, check.currencyCode, check.portionIds.size, currencyIso, portionsIso),
                leadingGlyph = Glyph.ORDER,
                metadataChips = listOfNotNull(seatLine),
                status = HumanizedStatus(
                    label = language.text(
                        if (check.paymentLocked) posLocalText(Res.string.pos_food_payment_locked_en, Res.string.pos_food_payment_locked_ar)
                        else posLocalText(Res.string.pos_food_unlocked_en, Res.string.pos_food_unlocked_ar),
                    ),
                    caution = check.paymentLocked,
                ),
                infoDetailsTitle = posResolvedText(language, Res.string.pos_w18_food_info_check_details_en, Res.string.pos_w18_food_info_check_details_ar),
                infoDetailsEntries = buildList {
                    add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_check_id_en, Res.string.pos_food_check_id_ar), check.orderId.value))
                    check.orderStorageRevision?.let { rev ->
                        add(PosTechnicalDetailEntry(foodCopy(FoodCopy.ORDER_STORAGE), rev.value.toString()))
                    }
                },
                enabled = browse,
                onClick = { onSelectFood(LocalFoodUiQuery.Check(check.orderId)) },
                supportingContent = check.orderStorageRevision?.let { rev ->
                    {
                        OutlinedButton(
                            onClick = { onSelectFood(LocalFoodUiQuery.TableAssignment(check.orderId, rev)) },
                            enabled = browse && !check.paymentLocked,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(posResolvedText(language, Res.string.pos_r2_food_transfer_table_en, Res.string.pos_r2_food_transfer_table_ar))
                        }
                    }
                },
            )
        }
    } else {
        Text(
            posResolvedText(language, Res.string.pos_food_no_active_floor_seating_recorded_for_en, Res.string.pos_food_no_active_floor_seating_recorded_for_ar),
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
        )
    }
}

private fun cleanFloorDisplayName(
    floor: LocalFoodUiFloor,
    allFloors: List<LocalFoodUiFloor>,
    index: Int,
    language: AppLanguage,
): String {
    val fallback = posResolvedText(
        language,
        Res.string.pos_w18_food_floor_fallback_en,
        Res.string.pos_w18_food_floor_fallback_ar,
        language.digits((if (floor.layoutOrder > 0) floor.layoutOrder else index + 1).toString()),
    )
    val base = sanitizeDisplayTitle(language.text(floor.names), fallback)
    if (allFloors.size <= 1) return base
    val matching = allFloors.filter { candidate ->
        val candidateFallback = posResolvedText(
            language,
            Res.string.pos_w18_food_floor_fallback_en,
            Res.string.pos_w18_food_floor_fallback_ar,
            language.digits(candidate.layoutOrder.coerceAtLeast(1).toString()),
        )
        sanitizeDisplayTitle(language.text(candidate.names), candidateFallback) == base
    }
    if (matching.size <= 1) return base
    val ordinal = (matching.indexOfFirst { it.id == floor.id }.takeIf { it >= 0 } ?: 0) + 1
    return "$base #${language.digits(ordinal.toString())}"
}

private fun cleanTableDisplayName(
    table: LocalFoodUiTable,
    allTables: List<LocalFoodUiTable>,
    index: Int,
    language: AppLanguage,
): String {
    val fallback = posResolvedText(
        language,
        Res.string.pos_w18_food_table_fallback_en,
        Res.string.pos_w18_food_table_fallback_ar,
        language.digits((if (table.layoutOrder > 0) table.layoutOrder else index + 1).toString()),
    )
    val base = sanitizeDisplayTitle(language.text(table.names), fallback)
    if (allTables.size <= 1) return base
    val matching = allTables.filter { candidate ->
        val candidateFallback = posResolvedText(
            language,
            Res.string.pos_w18_food_table_fallback_en,
            Res.string.pos_w18_food_table_fallback_ar,
            language.digits(candidate.layoutOrder.coerceAtLeast(1).toString()),
        )
        sanitizeDisplayTitle(language.text(candidate.names), candidateFallback) == base
    }
    if (matching.size <= 1) return base
    val ordinal = (matching.indexOfFirst { it.id == table.id }.takeIf { it >= 0 } ?: 0) + 1
    return "$base #${language.digits(ordinal.toString())}"
}

private fun floorDetailEntries(
    floor: LocalFoodUiFloor,
    language: AppLanguage,
): List<PosTechnicalDetailEntry> = listOf(
    PosTechnicalDetailEntry(
        label = posResolvedText(language, Res.string.pos_food_floor_id_en, Res.string.pos_food_floor_id_ar),
        value = floor.id.value,
    ),
    PosTechnicalDetailEntry(
        label = posResolvedText(language, Res.string.pos_w18_food_floor_version_en, Res.string.pos_w18_food_floor_version_ar),
        value = floor.storageRevision.value.toString(),
    ),
    PosTechnicalDetailEntry(
        label = posResolvedText(language, Res.string.pos_w18_food_floor_layout_order_en, Res.string.pos_w18_food_floor_layout_order_ar),
        value = "#${floor.layoutOrder}",
    ),
)

private fun tableDetailEntries(
    floor: LocalFoodUiFloor,
    table: LocalFoodUiTable,
    tableState: LocalFoodUiTableState?,
    language: AppLanguage,
): List<PosTechnicalDetailEntry> = buildList {
    addAll(floorDetailEntries(floor, language))
    add(
        PosTechnicalDetailEntry(
            label = posResolvedText(language, Res.string.pos_food_table_id_en, Res.string.pos_food_table_id_ar),
            value = table.id.value,
        ),
    )
    add(
        PosTechnicalDetailEntry(
            label = posResolvedText(language, Res.string.pos_w18_food_table_version_en, Res.string.pos_w18_food_table_version_ar),
            value = table.storageRevision.value.toString(),
        ),
    )
    add(
        PosTechnicalDetailEntry(
            label = posResolvedText(language, Res.string.pos_w18_food_floor_layout_order_en, Res.string.pos_w18_food_floor_layout_order_ar),
            value = "#${table.layoutOrder}",
        ),
    )
    tableState?.let { state ->
        add(
            PosTechnicalDetailEntry(
                label = posResolvedText(language, Res.string.pos_w18_food_seating_version_en, Res.string.pos_w18_food_seating_version_ar),
                value = state.revision.value.toString(),
            ),
        )
        state.checks.forEachIndexed { idx, check ->
            val seq = language.digits((idx + 1).toString())
            add(
                PosTechnicalDetailEntry(
                    label = "${posResolvedText(language, Res.string.pos_w18_food_check_seq_en, Res.string.pos_w18_food_check_seq_ar, seq)} · ${posResolvedText(language, Res.string.pos_food_check_id_en, Res.string.pos_food_check_id_ar)}",
                    value = check.orderId.value,
                ),
            )
        }
    }
}

@Composable
private fun FloorHeader(
    floor: LocalFoodUiFloor,
    displayName: String? = null,
    extraDetailEntries: List<PosTechnicalDetailEntry>? = null,
) {
    val language = LocalAppLanguage.current
    val resolvedName = displayName ?: cleanFloorDisplayName(floor, emptyList(), 0, language)
    val detailEntries = extraDetailEntries ?: floorDetailEntries(floor, language)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            resolvedName,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        StatusPill(
            text = language.text(if (floor.active) posLocalText(Res.string.pos_food_active_en, Res.string.pos_food_active_ar) else posLocalText(Res.string.pos_food_disabled_en, Res.string.pos_food_disabled_ar)),
            caution = !floor.active,
        )
        PosLocalizedInfoButton(
            title = posResolvedText(language, Res.string.pos_w18_food_info_floor_details_en, Res.string.pos_w18_food_info_floor_details_ar),
            entries = detailEntries,
        )
    }
}

@Composable
private fun TableHeader(
    table: LocalFoodUiTable,
    displayName: String? = null,
) {
    val language = LocalAppLanguage.current
    val resolvedName = displayName ?: cleanTableDisplayName(table, emptyList(), 0, language)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            resolvedName,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        StatusPill(
            text = language.text(if (table.active) posLocalText(Res.string.pos_food_active_en, Res.string.pos_food_active_ar) else posLocalText(Res.string.pos_food_disabled_en, Res.string.pos_food_disabled_ar)),
            caution = !table.active,
        )
    }
}
