package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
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
 * Ephemeral UI-only floor map navigation context (read-only display cache; never authority).
 * Keeps floor-selector pills available inline when switching between floors and enables a 1-step
 * table/check modal sheet when opening a table from the floor grid, while preserving direct
 * deep-link routes (`AppRoute.FoodTable`) when opened without a prior floor grid.
 */
private object FloorMapUiContext {
    var knownFloors: List<LocalFoodUiFloor> = emptyList()
    var cachedTables: LocalFoodUiBody.Tables? = null
    var modalTableId: DomainId? = null
}

/** Read-only table selection uses the existing controller and attachment lifetime. */
internal fun LazyListScope.localFoodFloorContent(
    body: LocalFoodUiBody,
    controller: LocalWorkflowController,
    token: NavigationToken,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget? = null,
): Unit =
    localFoodFloorContent(
        body = body,
        foodTableAssignmentsOnly = controller.foodTableAssignmentsOnly,
        browse = browse,
        assignment = assignment,
        onSelectFood = { controller.browseFood(it, token) },
    )

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.localFoodFloorContent(
    body: LocalFoodUiBody,
    foodTableAssignmentsOnly: Boolean,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget? = null,
    onSelectFood: (LocalFoodUiQuery) -> Unit,
) {
    item("food-floor-scope") {
        val language = LocalAppLanguage.current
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
                            FloorMapUiContext.modalTableId = null
                            onSelectFood(LocalFoodUiQuery.TableAssignment(assignment.orderId, assignment.expectedOrderStorageRevision))
                        },
                        enabled = browse,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(posResolvedText(language, Res.string.pos_food_review_current_assignment_again_en, Res.string.pos_food_review_current_assignment_again_ar))
                    }
                    OutlinedButton(
                        onClick = {
                            FloorMapUiContext.modalTableId = null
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
    when (body) {
        is LocalFoodUiBody.Floors -> {
            FloorMapUiContext.knownFloors = body.floors
            FloorMapUiContext.modalTableId = null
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
                            FloorMapUiContext.modalTableId = null
                            onSelectFood(LocalFoodUiQuery.FloorTables(floorId, assignment = assignment))
                        },
                        onShowAllFloors = null,
                    )
                }
            }
            itemsIndexed(body.floors, key = { _, floor -> "food-floor-${floor.id.value}" }, contentType = { _, _ -> "food-floor" }) { idx, floor ->
                val language = LocalAppLanguage.current
                val displayName = cleanFloorDisplayName(floor, body.floors, idx, language)
                PosCard(padding = PaddingValues(16.dp)) {
                    FloorHeader(floor, displayName = displayName)
                    OutlinedButton(
                        onClick = {
                            FloorMapUiContext.modalTableId = null
                            onSelectFood(LocalFoodUiQuery.FloorTables(floor.id, assignment = assignment))
                        },
                        enabled = browse && (assignment == null || floor.active),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(
                            language.text(
                                if (assignment == null && foodTableAssignmentsOnly)
                                    posLocalText(Res.string.pos_food_browse_tables_in_en, Res.string.pos_food_browse_tables_in_ar, displayName)
                                else if (assignment == null)
                                    posLocalText(Res.string.pos_food_open_configuration_and_tables_en, Res.string.pos_food_open_configuration_and_tables_ar, displayName)
                                else
                                    posLocalText(Res.string.pos_food_choose_a_table_in_en, Res.string.pos_food_choose_a_table_in_ar, displayName),
                            ),
                        )
                    }
                }
            }
        }
        is LocalFoodUiBody.Tables -> {
            FloorMapUiContext.cachedTables = body
            FloorMapUiContext.modalTableId = null
            floorTablesItems(
                body = body,
                browse = browse,
                assignment = assignment,
                onSelectFood = onSelectFood,
            )
        }
        is LocalFoodUiBody.Table -> {
            val cachedTables = FloorMapUiContext.cachedTables
            val openInSheet = FloorMapUiContext.modalTableId == body.table.id &&
                cachedTables != null &&
                cachedTables.floor.id == body.floor.id

            if (openInSheet && cachedTables != null) {
                floorTablesItems(
                    body = cachedTables,
                    browse = browse,
                    assignment = assignment,
                    onSelectFood = onSelectFood,
                )
                item("food-selected-table-sheet") {
                    val language = LocalAppLanguage.current
                    val dismissSheet: () -> Unit = {
                        FloorMapUiContext.modalTableId = null
                        onSelectFood(LocalFoodUiQuery.FloorTables(body.floor.id, assignment = assignment))
                    }
                    if (LocalNavigationEventDispatcherOwner.current != null) {
                        PosBackHandler(if (browse) dismissSheet else null)
                    }
                    val tableDisplayName = cleanTableDisplayName(
                        table = body.table,
                        allTables = cachedTables.tables,
                        index = cachedTables.tables.indexOfFirst { it.id == body.table.id }.coerceAtLeast(0),
                        language = language,
                    )
                    val floorDisplayName = cleanFloorDisplayName(body.floor, FloorMapUiContext.knownFloors, 0, language)
                    PosModalSheet(
                        visible = true,
                        onDismissRequest = dismissSheet,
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
                                onClick = dismissSheet,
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
                                onSelectFood = { query ->
                                    FloorMapUiContext.modalTableId = null
                                    onSelectFood(query)
                                },
                            )
                        }
                    }
                }
            } else {
                // Direct deep-link route (`AppRoute.FoodTable`) preserved cleanly.
                item("food-selected-table") {
                    val language = LocalAppLanguage.current
                    if (LocalNavigationEventDispatcherOwner.current != null && (assignment != null || foodTableAssignmentsOnly)) {
                        PosBackHandler(
                            if (browse) {
                                { onSelectFood(LocalFoodUiQuery.FloorTables(body.floor.id, assignment = assignment)) }
                            } else null,
                        )
                    }
                    val cleanFloorName = cleanFloorDisplayName(body.floor, FloorMapUiContext.knownFloors, 0, language)
                    val cleanTableName = cleanTableDisplayName(body.table, listOf(body.table), 0, language)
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
                        OutlinedButton(
                            onClick = { onSelectFood(LocalFoodUiQuery.FloorTables(body.floor.id, assignment = assignment)) },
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
        else -> error("food.floor.body.invalid")
    }
}

private fun LazyListScope.floorTablesItems(
    body: LocalFoodUiBody.Tables,
    browse: Boolean,
    assignment: LocalFoodUiTableTarget?,
    onSelectFood: (LocalFoodUiQuery) -> Unit,
) {
    val switcherFloors = FloorMapUiContext.knownFloors.takeIf { floors ->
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
                        FloorMapUiContext.modalTableId = null
                        onSelectFood(LocalFoodUiQuery.FloorTables(floorId, assignment = assignment))
                    }
                },
                onShowAllFloors = {
                    FloorMapUiContext.modalTableId = null
                    onSelectFood(LocalFoodUiQuery.FloorDirectory(assignment = assignment))
                },
            )
        }
    }
    item("food-floor-definition") {
        val language = LocalAppLanguage.current
        val tokens = LocalUkkeraTokens.current
        val floorDisplayName = cleanFloorDisplayName(body.floor, FloorMapUiContext.knownFloors, 0, language)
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
        item("food-tables-visual-grid") {
            val language = LocalAppLanguage.current
            val indexedTables = remember(body.tables) { body.tables.withIndex().toList() }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = when {
                    maxWidth >= 960.dp -> 4
                    maxWidth >= 680.dp -> 3
                    maxWidth >= 420.dp -> 2
                    else -> 1
                }
                val tableRows = remember(indexedTables, columns) { indexedTables.chunked(columns) }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    tableRows.forEach { rowTables ->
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
                                            FloorMapUiContext.cachedTables = body
                                            FloorMapUiContext.modalTableId = table.id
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
    val tokens = LocalUkkeraTokens.current
    if (assignment != null || foodTableAssignmentsOnly) return
    val state = body.tableState
    if (state != null) {
        val guestsIso = BilingualRtlFormatting.isolateCode(state.guestCount.toString())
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
            val portionsIso = BilingualRtlFormatting.isolateCode(check.portionIds.size.toString())
            val currencyIso = BilingualRtlFormatting.isolateCode(check.currencyCode)
            Surface(
                color = tokens.surface.sunken,
                shape = RoundedCornerShape(tokens.radius.xl),
                border = BorderStroke(1.dp, tokens.border.subtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            posResolvedText(language, Res.string.pos_w18_food_check_seq_en, Res.string.pos_w18_food_check_seq_ar, seqNumber),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        StatusPill(
                            text = language.text(
                                if (check.paymentLocked) posLocalText(Res.string.pos_food_payment_locked_en, Res.string.pos_food_payment_locked_ar)
                                else posLocalText(Res.string.pos_food_unlocked_en, Res.string.pos_food_unlocked_ar),
                            ),
                            caution = check.paymentLocked,
                        )
                        PosLocalizedInfoButton(
                            title = posResolvedText(language, Res.string.pos_w18_food_info_check_details_en, Res.string.pos_w18_food_info_check_details_ar),
                            entries = buildList {
                                add(PosTechnicalDetailEntry(posResolvedText(language, Res.string.pos_food_check_id_en, Res.string.pos_food_check_id_ar), check.orderId.value))
                                check.orderStorageRevision?.let { rev ->
                                    add(PosTechnicalDetailEntry(foodCopy(FoodCopy.ORDER_STORAGE), rev.value.toString()))
                                }
                            },
                        )
                    }
                    Text(
                        posResolvedText(language, Res.string.pos_food_portions_en, Res.string.pos_food_portions_ar, check.currencyCode, check.portionIds.size, currencyIso, portionsIso),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                    if (check.seats.isNotEmpty()) {
                        Text(
                            posResolvedText(
                                language,
                                Res.string.pos_food_seats_en,
                                Res.string.pos_food_seats_ar,
                                check.seats.joinToString { "${BilingualRtlFormatting.isolateCode("#${it.seatNumber}")} ${it.guestLabel}" },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PosPrimaryButton(
                            text = posResolvedText(language, Res.string.pos_food_open_check_decfcf_en, Res.string.pos_food_open_check_decfcf_ar),
                            onClick = { onSelectFood(LocalFoodUiQuery.Check(check.orderId)) },
                            enabled = browse,
                        )
                        check.orderStorageRevision?.let { rev ->
                            OutlinedButton(
                                onClick = { onSelectFood(LocalFoodUiQuery.TableAssignment(check.orderId, rev)) },
                                enabled = browse && !check.paymentLocked,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(posResolvedText(language, Res.string.pos_r2_food_transfer_table_en, Res.string.pos_r2_food_transfer_table_ar))
                            }
                        }
                    }
                }
            }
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
