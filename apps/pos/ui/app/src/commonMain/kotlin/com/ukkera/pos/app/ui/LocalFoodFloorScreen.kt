package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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

/** Read-only table selection uses the existing controller and attachment lifetime. */
internal fun LazyListScope.localFoodFloorContent(body: LocalFoodUiBody,
    controller: LocalWorkflowController, token: NavigationToken, browse: Boolean,
    assignment: LocalFoodUiTableTarget? = null): Unit =
    localFoodFloorContent(
        body = body,
        foodTableAssignmentsOnly = controller.foodTableAssignmentsOnly,
        browse = browse,
        assignment = assignment,
        onSelectFood = { controller.browseFood(it, token) },
    )

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.localFoodFloorContent(body: LocalFoodUiBody,
    foodTableAssignmentsOnly: Boolean, browse: Boolean,
    assignment: LocalFoodUiTableTarget? = null,
    onSelectFood: (LocalFoodUiQuery) -> Unit) {
    item("food-floor-scope") {
        val language = LocalAppLanguage.current
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                language.text(
                    if (assignment == null && foodTableAssignmentsOnly) posLocalText(Res.string.pos_food_browse_configured_floors_and_tables_en, Res.string.pos_food_browse_configured_floors_and_tables_ar) else if (assignment == null) posLocalText(Res.string.pos_food_open_a_floor_or_table_to_view_your_a_en, Res.string.pos_food_open_a_floor_or_table_to_view_your_a_ar) else posLocalText(Res.string.pos_food_choose_an_active_destination_table_b_en, Res.string.pos_food_choose_an_active_destination_table_b_ar),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            if (assignment != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onSelectFood(LocalFoodUiQuery.TableAssignment(assignment.orderId, assignment.expectedOrderStorageRevision)) },
                        enabled = browse,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(posResolvedText(language, Res.string.pos_food_review_current_assignment_again_en, Res.string.pos_food_review_current_assignment_again_ar))
                    }
                    OutlinedButton(
                        onClick = { onSelectFood(LocalFoodUiQuery.Check(assignment.orderId)) },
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
            if (body.floors.isEmpty()) item("food-floor-empty") {
                PosEmptyState(
                    glyph = Glyph.GRID,
                    title = posText(Res.string.pos_food_no_floors_configured_en, Res.string.pos_food_no_floors_configured_ar),
                    subtitle = posText(Res.string.pos_food_no_floors_were_returned_on_this_page_en, Res.string.pos_food_no_floors_were_returned_on_this_page_ar),
                )
            }
            val floorCountsByLang = mapOf(
                AppLanguage.ENGLISH to body.floors.groupingBy { AppLanguage.ENGLISH.text(it.names) }.eachCount(),
                AppLanguage.ARABIC to body.floors.groupingBy { AppLanguage.ARABIC.text(it.names) }.eachCount(),
            )
            items(body.floors, key = { "food-floor-${it.id.value}" }, contentType = { "food-floor" }) { floor ->
                val language = LocalAppLanguage.current
                val rawName = language.text(floor.names)
                val duplicateName = (floorCountsByLang[language]?.get(rawName) ?: 0) > 1
                val displayName = if (duplicateName) "$rawName (${floor.id.value.take(8)})" else rawName
                PosCard(padding = PaddingValues(16.dp)) {
                    FloorHeader(floor)
                    OutlinedButton(
                        onClick = { onSelectFood(LocalFoodUiQuery.FloorTables(floor.id, assignment = assignment)) },
                        enabled = browse && (assignment == null || floor.active),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(language.text(if (assignment == null && foodTableAssignmentsOnly)
                            posLocalText(Res.string.pos_food_browse_tables_in_en, Res.string.pos_food_browse_tables_in_ar, displayName) else if (assignment == null)
                            posLocalText(Res.string.pos_food_open_configuration_and_tables_en, Res.string.pos_food_open_configuration_and_tables_ar, displayName) else
                            posLocalText(Res.string.pos_food_choose_a_table_in_en, Res.string.pos_food_choose_a_table_in_ar, displayName)))
                    }
                    ExpandableDetailsSection(
                        title = posResolvedText(language, Res.string.pos_food_technical_ids_revisions_en, Res.string.pos_food_technical_ids_revisions_ar),
                        initiallyExpanded = false,
                    ) {
                        ConfigurationMeta(floor.id.value, floor.storageRevision.value, floor.layoutOrder)
                        IdentifierText(posResolvedText(language, Res.string.pos_food_floor_id_en, Res.string.pos_food_floor_id_ar), floor.id.value)
                    }
                }
            }
        }
        is LocalFoodUiBody.Tables -> {
            item("food-floor-definition") {
                PosCard(subtle = true, padding = PaddingValues(16.dp)) {
                    FloorHeader(body.floor)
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
                val tableCountsByLang = mapOf(
                    AppLanguage.ENGLISH to body.tables.groupingBy { AppLanguage.ENGLISH.text(it.names) }.eachCount(),
                    AppLanguage.ARABIC to body.tables.groupingBy { AppLanguage.ARABIC.text(it.names) }.eachCount(),
                )
                item("food-tables-visual-grid") {
                    val language = LocalAppLanguage.current
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = when {
                            maxWidth >= 960.dp -> 4
                            maxWidth >= 680.dp -> 3
                            maxWidth >= 420.dp -> 2
                            else -> 1
                        }
                        val tableRows = remember(body.tables, columns) { body.tables.chunked(columns) }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            tableRows.forEach { rowTables ->
                                Row(
                                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowTables.forEach { table ->
                                        key("food-table-${table.id.value}") {
                                            val rawName = language.text(table.names)
                                            val duplicateName = (tableCountsByLang[language]?.get(rawName) ?: 0) > 1
                                            val displayName = if (duplicateName) "$rawName (${table.id.value.take(8)})" else rawName
                                            val tileEnabled = browse && (assignment == null || body.floor.active && table.active)
                                            val actionLabel = language.text(if (assignment == null)
                                                posLocalText(Res.string.pos_food_open_table_definition_en, Res.string.pos_food_open_table_definition_ar, displayName) else
                                                posLocalText(Res.string.pos_food_review_destination_table_en, Res.string.pos_food_review_destination_table_ar, displayName))
                                            Surface(
                                                onClick = { onSelectFood(LocalFoodUiQuery.TableDefinition(table.id, assignment)) },
                                                enabled = tileEnabled,
                                                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 132.dp),
                                                color = SurfaceWhite,
                                                shape = RoundedCornerShape(16.dp),
                                                border = BorderStroke(1.dp, if (table.active) Outline else AmberBorder),
                                                shadowElevation = if (tileEnabled) 1.dp else 0.dp,
                                            ) {
                                                Column(Modifier.fillMaxSize()) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .height(4.dp)
                                                            .background(if (table.active) PrimaryEmerald else AmberText),
                                                    )
                                                    Column(
                                                        Modifier.fillMaxSize().padding(14.dp),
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
                                                        Spacer(Modifier.weight(1f))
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
            item("food-floor-tables-technical-ids") {
                val language = LocalAppLanguage.current
                ExpandableDetailsSection(
                    title = posResolvedText(language, Res.string.pos_food_technical_ids_revisions_en, Res.string.pos_food_technical_ids_revisions_ar),
                    initiallyExpanded = false,
                ) {
                    ConfigurationMeta(body.floor.id.value, body.floor.storageRevision.value, body.floor.layoutOrder)
                    IdentifierText(posResolvedText(language, Res.string.pos_food_floor_id_en, Res.string.pos_food_floor_id_ar), body.floor.id.value)
                    body.tables.forEach { table ->
                        Text(language.text(table.names), style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                        ConfigurationMeta(table.id.value, table.storageRevision.value, table.layoutOrder)
                        IdentifierText(posResolvedText(language, Res.string.pos_food_table_id_en, Res.string.pos_food_table_id_ar), table.id.value)
                    }
                }
            }
        }
        is LocalFoodUiBody.Table -> item("food-selected-table") {
            val language = LocalAppLanguage.current
            if (LocalNavigationEventDispatcherOwner.current != null && (assignment != null || foodTableAssignmentsOnly)) {
                PosBackHandler(
                    if (browse) {
                        { onSelectFood(LocalFoodUiQuery.FloorTables(body.floor.id, assignment = assignment)) }
                    } else null,
                )
            }
            PosCard(padding = PaddingValues(18.dp)) {
                FloorHeader(body.floor)
                HorizontalDivider(color = Outline)
                TableHeader(body.table)
                if (assignment == null && !foodTableAssignmentsOnly) {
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
                        state.checks.forEach { check ->
                            val shortId = check.orderId.value.take(8)
                            val portionsIso = BilingualRtlFormatting.isolateCode(check.portionIds.size.toString())
                            val currencyIso = BilingualRtlFormatting.isolateCode(check.currencyCode)
                            PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        posResolvedText(language, Res.string.pos_food_check_en, Res.string.pos_food_check_ar, shortId, BilingualRtlFormatting.isolateCode(shortId)),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    StatusPill(
                                        text = language.text(if (check.paymentLocked) posLocalText(Res.string.pos_food_payment_locked_en, Res.string.pos_food_payment_locked_ar)
                                            else posLocalText(Res.string.pos_food_unlocked_en, Res.string.pos_food_unlocked_ar)),
                                        caution = check.paymentLocked,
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
                    } else {
                        Text(
                            posResolvedText(language, Res.string.pos_food_no_active_floor_seating_recorded_for_en, Res.string.pos_food_no_active_floor_seating_recorded_for_ar),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Muted,
                        )
                    }
                }
                ExpandableDetailsSection(
                    title = posResolvedText(language, Res.string.pos_food_technical_ids_revisions_en, Res.string.pos_food_technical_ids_revisions_ar),
                    initiallyExpanded = false,
                ) {
                    ConfigurationMeta(body.floor.id.value, body.floor.storageRevision.value, body.floor.layoutOrder)
                    ConfigurationMeta(body.table.id.value, body.table.storageRevision.value, body.table.layoutOrder)
                    IdentifierText(posResolvedText(language, Res.string.pos_food_floor_id_en, Res.string.pos_food_floor_id_ar), body.floor.id.value)
                    IdentifierText(posResolvedText(language, Res.string.pos_food_table_id_en, Res.string.pos_food_table_id_ar), body.table.id.value)
                    body.tableState?.let { state ->
                        val revIso = BilingualRtlFormatting.isolateCode(state.revision.value.toString())
                        Text(
                            posResolvedText(language, Res.string.pos_food_table_rev_en, Res.string.pos_food_table_rev_ar, state.revision.value, revIso),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    }
                    Text(
                        posResolvedText(language, Res.string.pos_food_floor_rev_table_rev_en, Res.string.pos_food_floor_rev_table_rev_ar, body.floor.storageRevision.value, body.table.storageRevision.value, BilingualRtlFormatting.isolateCode(body.floor.storageRevision.value.toString()), BilingualRtlFormatting.isolateCode(body.table.storageRevision.value.toString())),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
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
        else -> error("food.floor.body.invalid")
    }
}

@Composable
private fun FloorHeader(floor: LocalFoodUiFloor) {
    val language = LocalAppLanguage.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            language.text(floor.names),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        StatusPill(
            text = language.text(if (floor.active) posLocalText(Res.string.pos_food_active_en, Res.string.pos_food_active_ar) else posLocalText(Res.string.pos_food_disabled_en, Res.string.pos_food_disabled_ar)),
            caution = !floor.active,
        )
    }
}

@Composable
private fun TableHeader(table: LocalFoodUiTable) {
    val language = LocalAppLanguage.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            language.text(table.names),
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

@Composable
private fun ConfigurationMeta(id: String, revision: Long, order: Int) {
    val orderIso = BilingualRtlFormatting.isolateCode("#$order")
    val revIso = BilingualRtlFormatting.isolateCode(revision.toString())
    val shortIdIso = BilingualRtlFormatting.isolateCode(id.take(8))
    Text(
        posText(Res.string.pos_food_layout_rev_en, Res.string.pos_food_layout_rev_ar, order, revision, id.take(8), orderIso, revIso, shortIdIso),
        style = MaterialTheme.typography.bodySmall,
        color = Muted,
    )
}
