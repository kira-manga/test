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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

private val FOOD_TABLE_UNAVAILABLE_PROBLEMS = setOf(
    LocalServiceProblem.UNAVAILABLE,
    LocalServiceProblem.FOOD_TARGET_UNAVAILABLE,
)

private val FOOD_COURSE_OPTIONS: List<Int?> = listOf(null, 1, 2, 3, 4)

/** Content in the existing recovery/form LazyColumn; no gateway, mutation or second lifecycle. */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.localFoodContent(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    sessionProblem: LocalServiceProblem? = null,
) {
    item("food-navigation") {
        Box(Modifier.fillMaxWidth().testTag(PosTestTags.FOOD_SCREEN)) {
            FoodNavigation(state, controller, token, sessionProblem = sessionProblem)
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
                FoodIdentifier(posResolvedText(language, Res.string.pos_food_check_id_en, Res.string.pos_food_check_id_ar), body.target.orderId.value)
                val assignedTableId = body.tableId
                if (assignedTableId == null) Notice(posResolvedText(language, Res.string.pos_food_this_check_has_no_managed_table_assi_en, Res.string.pos_food_this_check_has_no_managed_table_assi_ar))
                else {
                    FoodIdentifier(posResolvedText(language, Res.string.pos_food_assigned_floor_id_en, Res.string.pos_food_assigned_floor_id_ar), checkNotNull(body.floorId).value)
                    FoodIdentifier(posResolvedText(language, Res.string.pos_food_assigned_table_id_en, Res.string.pos_food_assigned_table_id_ar), assignedTableId.value)
                    body.target.expectedAssignmentStorageRevision?.let { rev ->
                        Text(
                            posResolvedText(language, Res.string.pos_r2_food_assignment_cas_revision_en, Res.string.pos_r2_food_assignment_cas_revision_ar, rev.value.toString(), language.digits(rev.value.toString())),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                        )
                    }
                }
                Notice(posResolvedText(language, Res.string.pos_food_assignment_changes_only_the_typed_ta_en, Res.string.pos_food_assignment_changes_only_the_typed_ta_ar), info = true, screen = "food.table_assignment")
                if (!body.eligible) Notice(posResolvedText(language, Res.string.pos_food_closed_work_or_a_pending_ownership_h_en, Res.string.pos_food_closed_work_or_a_pending_ownership_h_ar), info = true)
                else if (!body.assignmentAllowed) Notice(posResolvedText(language, Res.string.pos_food_table_assignment_is_not_currently_av_en, Res.string.pos_food_table_assignment_is_not_currently_av_ar), info = true)
                else if (body.assignmentAllowed) OutlinedButton(onClick = {
                    controller.selectFood(LocalFoodUiQuery.FloorDirectory(assignment = body.target), token)
                }, enabled = browse, modifier = Modifier.touchTarget()) {
                    Text(
                        if (body.tableId != null) posResolvedText(language, Res.string.pos_r2_food_transfer_to_another_table_en, Res.string.pos_r2_food_transfer_to_another_table_ar)
                        else posResolvedText(language, Res.string.pos_food_choose_destination_table_en, Res.string.pos_food_choose_destination_table_ar),
                    )
                }
                OutlinedButton(onClick = { controller.selectFood(LocalFoodUiQuery.Check(body.target.orderId), token) },
                    enabled = browse, modifier = Modifier.touchTarget()) {
                    Text(posResolvedText(language, Res.string.pos_food_back_to_check_en, Res.string.pos_food_back_to_check_ar))
                }
            }
        }
        is LocalFoodUiBody.Financial -> {
            if (body.groups.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.WALLET, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            items(body.groups, key = { "food-financial-${it.key}" }, contentType = { "food-financial" }) { group ->
                val language = LocalAppLanguage.current
                FoodPanel {
                    CardHeading(language.text(group.title))
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            group.values.forEach { value ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(language.text(value.label), style = MaterialTheme.typography.labelMedium, color = Muted)
                                    Text(language.text(value.value), style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                                }
                            }
                        }
                    }
                }
            }
            val links = body.links.filter { it.query.canAppearIn(state.workflow) &&
                (!controller.foodCashFinancialOnly || it.query.isFoodCashFinancialUiQuery()) }
            if (links.isNotEmpty()) item("food-financial-links") {
                FoodPanel {
                    val language = LocalAppLanguage.current
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        links.forEach { link ->
                            OutlinedButton(onClick = { controller.selectFood(link.query, token) }, enabled = browse,
                                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(language.text(link.title)) }
                        }
                    }
                }
            }
        }
        is LocalFoodUiBody.Checks -> {
            if (body.checks.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.ORDER, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            if (body.checks.isNotEmpty()) item("food-checks-grid") {
                val language = LocalAppLanguage.current
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 720.dp) 2 else 1
                    val checkRows = remember(body.checks, columns) { body.checks.chunked(columns) }
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        checkRows.forEach { rowChecks ->
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                rowChecks.forEach { check ->
                                    key("food-check-${check.orderId.value}") {
                                        Surface(
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                            color = SurfaceWhite,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.dp, Outline),
                                            shadowElevation = 1.dp,
                                        ) {
                                            Column(
                                                Modifier.fillMaxSize().padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                FoodCheckHeader(check, compact = true)
                                                Spacer(Modifier.weight(1f))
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
        is LocalFoodUiBody.Check -> {
            item("food-check-header") {
                FoodPanel {
                    FoodCheckHeader(body.check)
                    body.delivery?.let { observation ->
                        HorizontalDivider(color = Outline)
                        FoodDeliveryDetails(observation.details)
                        Notice(LocalAppLanguage.current.text(foodDeliveryDraftNoticeText()), info = true, screen = "food.check",
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    if (body.check.portionCount == 0) {
                        val language = LocalAppLanguage.current
                        Text(language.text(if (controller.foodTableAssignmentsOnly || controller.foodCashFinancialOnly) posLocalText(Res.string.pos_food_this_check_has_no_items_en, Res.string.pos_food_this_check_has_no_items_ar) else posLocalText(Res.string.pos_food_empty_unpaid_check_no_items_or_captu_en, Res.string.pos_food_empty_unpaid_check_no_items_or_captu_ar)),
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                    } else FoodQuote(body.originalQuotedTotal, body.chargeResolutionRequired)
                    if (!controller.foodTableAssignmentsOnly) FoodCurrentUnpaid(body.currentUnpaidPayable)
                    body.financial?.let { FoodFinancialResponsibility(it) }
                    if (!controller.foodTableAssignmentsOnly) {
                        Notice(LocalAppLanguage.current.text(if (controller.foodCashFinancialOnly) foodCashFinancialKitchenNoticeText(body)
                            else foodKitchenNoticeText(body)), info = true, screen = "food.check",
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        Text(foodCopy(FoodCopy.PREPARATION_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!controller.foodChecksOnly && !controller.foodCashFinancialOnly && state.workflow == LocalWorkflow.FOOD && body.tableAssignmentAvailable && body.check.service.channel == "DINE_IN" &&
                            !body.check.workClosed && body.check.handoffId == null) OutlinedButton(onClick = {
                            controller.selectFood(LocalFoodUiQuery.TableAssignment(body.check.orderId,
                                body.check.orderStorageRevision), token)
                        }, enabled = browse, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(posText(Res.string.pos_food_review_or_change_assigned_table_en, Res.string.pos_food_review_or_change_assigned_table_ar))
                        }
                        body.check.collectionId?.takeUnless { controller.foodChecksOnly || controller.foodTableAssignmentsOnly }?.let { collectionId ->
                            OutlinedButton(onClick = { controller.selectFood(LocalFoodUiQuery.Collection(collectionId), token) },
                                enabled = browse, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_COLLECTION)) }
                        }
                        if (!controller.foodTableAssignmentsOnly && !controller.foodCashFinancialOnly && state.workflow == LocalWorkflow.FOOD && !body.check.workClosed && body.check.collectionId == null && body.financial == null &&
                            body.check.handoffId == null && body.check.portionCount < 32) PosPrimaryButton(
                            text = foodCopy(FoodCopy.ADD_SERVINGS),
                            onClick = { controller.selectFood(LocalFoodUiQuery.Menu(orderId = body.check.orderId,
                                expectedOrderStorageRevision = body.check.orderStorageRevision), token) },
                            enabled = browse,
                            glyph = Glyph.PLUS,
                        )
                        if (!controller.foodChecksOnly && !controller.foodCashFinancialOnly && !controller.foodTableAssignmentsOnly && body.check.handoffId == null && forms.any { it.action == LocalAction.FOOD_OFFER_HANDOFF }) OutlinedButton(
                            onClick = { controller.openForm(LocalAction.FOOD_OFFER_HANDOFF, token) },
                            enabled = state.canStart, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.CHOOSE_RECIPIENT)) }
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
                    FoodPanel {
                        CardHeading(posResolvedText(language, Res.string.pos_r2_food_course_pacing_heading_en, Res.string.pos_r2_food_course_pacing_heading_ar))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            unsentByCourse.forEach { (courseNum, coursePortions) ->
                                val courseLabel = foodCourseText(courseNum)
                                val heldCount = coursePortions.count { it.held }
                                val countStr = coursePortions.size.toString()
                                val buttonText = posResolvedText(
                                    language,
                                    Res.string.pos_r2_food_fire_course_button_en,
                                    Res.string.pos_r2_food_fire_course_button_ar,
                                    courseLabel,
                                    countStr,
                                    language.digits(countStr),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    PosPrimaryButton(
                                        text = buttonText,
                                        onClick = { controller.openFoodFireCourseForm(courseNum, token) },
                                        enabled = state.canStart,
                                    )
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
            if (completeLines != null) items(completeLines, key = { "food-commercial-${it.lineId.value}" }, contentType = { "food-commercial" }) { line ->
                FoodPanel {
                    val language = LocalAppLanguage.current
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(line.description, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
                        StatusPill(posResolvedText(language, Res.string.pos_food_servings_en, Res.string.pos_food_servings_ar, line.portionCount, language.digits(line.portionCount.toString())))
                    }
                    FoodQuantity(line.quantity)
                    if (line.itemNote.isNotEmpty()) Text("${foodCopy(FoodCopy.ITEM_NOTE)}: ${line.itemNote}", style = MaterialTheme.typography.bodySmall, color = Muted)
                    if (line.seatNote.isNotEmpty()) Text("${posResolvedText(language, Res.string.pos_food_line_seat_note_en, Res.string.pos_food_line_seat_note_ar)}: ${isolateIdentifiersInRtl(line.seatNote, language)}", style = MaterialTheme.typography.bodySmall, color = Muted)
                    val lineUnsentMembers = body.portions.filter { it.commercialLineId == line.lineId && it.preparation == LocalFoodPreparation.NOT_SENT }
                    if (canSplitCommercialLine && line.portionCount >= 2 && lineUnsentMembers.size == line.portionCount) {
                        OutlinedButton(
                            onClick = { controller.openFoodSplitLineForm(line.lineId, token) },
                            enabled = state.canStart,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            Text(posResolvedText(language, Res.string.pos_r2_food_split_servings_en, Res.string.pos_r2_food_split_servings_ar))
                        }
                    }
                    FoodDisclosure { FoodIdentifier(posResolvedText(language, Res.string.pos_food_original_line_id_en, Res.string.pos_food_original_line_id_ar), line.lineId.value) }
                }
            } else if (body.check.portionCount > 0) item("food-incomplete-commercial-quantity") {
                Notice(posText(Res.string.pos_food_this_page_is_not_a_complete_commerci_en, Res.string.pos_food_this_page_is_not_a_complete_commerci_ar), info = true)
            }
            if (body.portions.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.ORDER, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            items(body.portions, key = { "food-portion-${it.portionId.value}" }, contentType = { "food-portion" }) { portion -> FoodPanel {
                Text(posText(Res.string.pos_food_preparation_member_en, Res.string.pos_food_preparation_member_ar), style = MaterialTheme.typography.labelMedium, color = Muted)
                FoodPortion(portion)
            } }
        }
        is LocalFoodUiBody.Menu -> {
            item("food-menu-help") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardHeading(foodCopy(FoodCopy.MENU), foodCopy(FoodCopy.MENU_HELP))
                    state.form?.takeIf { it.descriptor.action in foodSelectionActions }?.let {
                        StatusPill(
                            text = "${foodCopy(FoodCopy.SELECTED_COUNT)}: ${it.foodServingCount()?.let { count -> LocalAppLanguage.current.digits(count.toString()) } ?: "—"} / ${LocalAppLanguage.current.digits("8")}",
                        )
                    }
                }
            }
            if (body.recipes.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.GRID, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            items(body.recipes, key = { "food-recipe-${it.recipeId.value}" }, contentType = { "food-recipe" }) { recipe ->
                val remainingCapacity = (8 - (state.form?.takeIf { it.descriptor.action in foodSelectionActions }?.foodServingCount() ?: 0)).coerceAtLeast(0)
                val canSelect = !state.working && !state.recoveryRequired && !state.formFrozen && recipe.active &&
                    forms.any { it.action in foodSelectionActions } &&
                    (state.form == null || state.form.descriptor.action in foodSelectionActions &&
                        state.form.lines.size < 8 && remainingCapacity > 0)
                FoodMenuRecipeSelectorCard(
                    recipe = recipe,
                    canSelect = canSelect,
                    maxServings = remainingCapacity.coerceIn(1, 8),
                    onAdd = { choiceId, count, itemNote, seatNote, course, held ->
                        controller.chooseFood(recipe.recipeId, choiceId, token, count, itemNote, seatNote, course, held)
                    },
                )
            }
        }
        is LocalFoodUiBody.Stations -> {
            if (body.stations.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.PRINTER, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            if (isKitchen && body.stations.isNotEmpty()) {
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
                                        val stationName = language.text(station.names).ifBlank {
                                            if (language == AppLanguage.ARABIC) station.names.english else station.names.arabic
                                        }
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
            } else {
                items(body.stations, key = { "food-station-${it.stationId.value}" }, contentType = { "food-station" }) { station ->
                    val language = LocalAppLanguage.current
                    FoodPanel {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                language.text(station.names).ifBlank { if (language == AppLanguage.ARABIC) station.names.english else station.names.arabic },
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = language.text(if (station.active) posLocalText(Res.string.pos_food_active_7bc047_en, Res.string.pos_food_active_7bc047_ar) else posLocalText(Res.string.pos_food_inactive_en, Res.string.pos_food_inactive_ar)),
                                caution = !station.active,
                            )
                            StatusPill(
                                text = language.text(if (station.deliveryMode == LocalFoodDeliveryMode.PAPER) posLocalText(Res.string.pos_food_ticket_printer_128bba_en, Res.string.pos_food_ticket_printer_128bba_ar) else posLocalText(Res.string.pos_food_display_en, Res.string.pos_food_display_ar)),
                                info = true,
                            )
                        }
                        val direct = page.query is LocalFoodUiQuery.StationLabel
                        OutlinedButton(onClick = { controller.selectFood(if (direct) LocalFoodUiQuery.StationTasks(station.stationId)
                            else LocalFoodUiQuery.StationLabel(station.stationId), token) }, enabled = browse,
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(if (direct) foodCopy(FoodCopy.TASKS) else posResolvedText(language, Res.string.pos_food_open_station_en, Res.string.pos_food_open_station_ar))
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
            if (isKitchen && body.tasks.isNotEmpty()) {
                item("kitchen-kds-ticket-grid") {
                    val language = LocalAppLanguage.current
                    val updatedTime = formatFoodObservedTime(page.observedAt)
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = when {
                            maxWidth >= 900.dp -> 3
                            maxWidth >= 560.dp -> 2
                            else -> 1
                        }
                        val taskRows = remember(body.tasks, columns) { body.tasks.chunked(columns) }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            taskRows.forEach { rowTasks ->
                                Row(
                                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowTasks.forEach { task ->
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
                                        Surface(
                                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 248.dp),
                                            color = SurfaceWhite,
                                            shape = RoundedCornerShape(16.dp),
                                            border = BorderStroke(1.5.dp, borderColor),
                                            shadowElevation = 2.dp,
                                        ) {
                                            Column(Modifier.fillMaxSize()) {
                                                Box(Modifier.fillMaxWidth().height(5.dp).background(accentColor))
                                                Column(
                                                    Modifier.fillMaxWidth().weight(1f).padding(16.dp),
                                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    FlowRow(
                                                        Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                                        itemVerticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Surface(
                                                            color = SurfaceSubtle,
                                                            shape = RoundedCornerShape(8.dp),
                                                        ) {
                                                            Text(
                                                                isolateIdentifiersInRtl(task.serviceReference, language),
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
                                                            task.description,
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
                                                    Spacer(Modifier.weight(1f))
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
                                                                    posLocalText(Res.string.pos_food_start_preparation_for_en, Res.string.pos_food_start_preparation_for_ar, task.serviceReference)
                                                                    else posLocalText(Res.string.pos_food_mark_ready_22ec6a_en, Res.string.pos_food_mark_ready_22ec6a_ar, task.serviceReference))
                                                                PosPrimaryButton(
                                                                    text = label,
                                                                    onClick = { controller.chooseKitchenTask(task, action, token) },
                                                                    enabled = state.canStart,
                                                                    glyph = if (start) null else Glyph.CHECK,
                                                                    modifier = Modifier.semantics { contentDescription = accessibleLabel },
                                                                )
                                                            }
                                                        }
                                                        if (page.query !is LocalFoodUiQuery.Task) {
                                                            OutlinedButton(
                                                                onClick = { controller.selectFood(LocalFoodUiQuery.Task(task.stationId, task.taskId), token) },
                                                                enabled = browse,
                                                                shape = RoundedCornerShape(10.dp),
                                                                modifier = Modifier.touchTarget(),
                                                            ) { Text(posResolvedText(language, Res.string.pos_food_details_en, Res.string.pos_food_details_ar)) }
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
                }
            } else {
                items(body.tasks, key = { "food-task-${it.taskId.value}" }, contentType = { "food-task" }) { task ->
                    val language = LocalAppLanguage.current
                    FoodPanel {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(isolateIdentifiersInRtl(task.serviceReference, language), style = MaterialTheme.typography.titleLarge, color = TextPrimary, modifier = Modifier.weight(1f))
                            StatusPill(
                                text = language.text(foodTaskText(task.taskState)),
                                caution = task.taskState == LocalFoodTaskState.QUEUED,
                                info = task.taskState == LocalFoodTaskState.STARTED,
                                error = task.taskState == LocalFoodTaskState.CANCELLED || task.taskState == LocalFoodTaskState.CANCEL_CONFIRMED,
                            )
                            StatusPill(foodCopy(if (task.deliveryMode == LocalFoodDeliveryMode.PAPER) FoodCopy.PAPER else FoodCopy.DISPLAY), info = true)
                            task.course?.let { courseNum -> StatusPill(foodCourseText(courseNum), info = true) }
                        }
                        Text(task.description, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        FoodQuantity(task.quantity)
                        Text("${foodCopy(FoodCopy.PREPARATION)}: ${language.text(foodPreparationText(task.preparation))}", style = MaterialTheme.typography.bodyMedium, color = Muted)
                        if (task.itemNote.isNotEmpty()) Text("${foodCopy(FoodCopy.ITEM_NOTE)}: ${task.itemNote}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        if (task.seatNote.isNotEmpty()) Text("${posResolvedText(language, Res.string.pos_food_line_seat_note_en, Res.string.pos_food_line_seat_note_ar)}: ${isolateIdentifiersInRtl(task.seatNote, language)}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        FoodDisclosure {
                            FoodIdentifier(foodCopy(FoodCopy.STATION_ID), task.stationId.value)
                            FoodIdentifier(foodCopy(FoodCopy.TASK_ID), task.taskId.value)
                            FoodIdentifier(foodCopy(FoodCopy.ORDER_ID), task.orderId.value)
                            FoodIdentifier(foodCopy(FoodCopy.PORTION_ID), task.portionId.value)
                            Text("${foodCopy(FoodCopy.ORDER_STORAGE)}: ${language.digits(task.orderStorageRevision.value.toString())}", style = MaterialTheme.typography.bodySmall, color = Muted)
                            Text("${foodCopy(FoodCopy.PORTION_DOMAIN)}: ${language.digits(task.preparationDomainRevision.value.toString())}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        if (page.query !is LocalFoodUiQuery.Task) {
                            OutlinedButton(
                                onClick = { controller.selectFood(LocalFoodUiQuery.Task(task.stationId, task.taskId), token) },
                                enabled = browse,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) { Text(foodCopy(FoodCopy.OPEN_TASK)) }
                        }
                    }
                }
            }
        }
        is LocalFoodUiBody.Recipients -> {
            item("food-recipients-help") {
                FoodPanel {
                    CardHeading(foodCopy(FoodCopy.CHOOSE_RECIPIENT), foodCopy(FoodCopy.RECIPIENT_HELP))
                    FoodIdentifier(foodCopy(FoodCopy.ORDER_ID), body.orderId.value)
                    body.financial?.let { FoodFinancialResponsibility(it) }
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), info = true, screen = "food.handoff")
                }
            }
            if (body.recipients.isEmpty() && state.readProblem == null) item("food-recipients-empty") {
                PosEmptyState(glyph = Glyph.PERSON, title = foodCopy(FoodCopy.NO_RECIPIENTS))
            }
            items(body.recipients, key = { "food-recipient-${it.actorId.value}" }, contentType = { "food-recipient" }) { recipient ->
                FoodPanel {
                    Text(recipient.label, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    FoodDisclosure { FoodIdentifier(foodCopy(FoodCopy.RECIPIENT_ID), recipient.actorId.value) }
                    val choose = foodCopy(FoodCopy.SELECT_RECIPIENT)
                    Button(onClick = { controller.chooseFoodRecipient(recipient.actorId, token) },
                        enabled = state.canStart && forms.any { it.action == LocalAction.FOOD_OFFER_HANDOFF },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget().semantics { contentDescription = "$choose · ${recipient.label}" }) { Text(choose) }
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
                val offeredAtIso = BilingualRtlFormatting.isolateCode(offer.offeredAt.canonicalString())
                FoodPanel {
                    FoodCheckHeader(offer.check)
                    offer.financial?.let { FoodFinancialResponsibility(it) }
                    Text("${foodCopy(FoodCopy.OFFERED_AT)}: $offeredAtIso", style = MaterialTheme.typography.bodySmall, color = Muted)
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), info = true, screen = "food.handoff")
                    OutlinedButton(onClick = { controller.selectFood(LocalFoodUiQuery.IncomingKnownOrder(offer.check.orderId,
                        offer.check.handoffId, offer.check.orderStorageRevision), token) }, enabled = browse,
                        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.REVIEW_HANDOFF)) }
                }
            }
        }
        is LocalFoodUiBody.Handoff -> {
            item("food-handoff") {
                FoodPanel {
                    CardHeading(foodCopy(FoodCopy.REVIEW_HANDOFF))
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), info = true, screen = "food.handoff")
                    FoodCheckHeader(body.check)
                    FoodQuote(body.originalQuotedTotal, body.chargeResolutionRequired)
                    body.financial?.let { FoodFinancialResponsibility(it) }
                }
            }
            items(body.portions, key = { "food-handoff-portion-${it.portionId.value}" }, contentType = { "food-handoff-portion" }) { portion -> FoodPanel { FoodPortion(portion) } }
        }
    }
    if (page.next != null) item("food-next") {
        OutlinedButton(onClick = { controller.refresh(token, nextPage = true) },
            enabled = !state.working && !state.formFrozen && (state.form == null || state.form.descriptor.action in foodSelectionActions && !state.recoveryRequired),
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(if (page.body is LocalFoodUiBody.Incoming)
                FoodCopy.CONTINUE_INCOMING else FoodCopy.NEXT)) }
    }
    item("food-source-and-diagnostics") {
        val language = LocalAppLanguage.current
        val updatedTime = formatFoodObservedTime(page.observedAt)
        val revIso = BilingualRtlFormatting.isolateCode(page.branchRevision.value.toString())
        val sectionTitle = if (isKitchen) {
            posResolvedText(language, Res.string.pos_food_station_controls_diagnostics_en, Res.string.pos_food_station_controls_diagnostics_ar)
        } else {
            posResolvedText(language, Res.string.pos_food_station_source_details_en, Res.string.pos_food_station_source_details_ar)
        }
        val sectionSubtitle = posResolvedText(language, Res.string.pos_food_updated_lookup_source_controls_en, Res.string.pos_food_updated_lookup_source_controls_ar, updatedTime)
        ExpandableDetailsSection(
            title = sectionTitle,
            subtitle = sectionSubtitle,
            initiallyExpanded = false,
            tag = if (isKitchen) "kitchen-station-diagnostics" else "food-station-source-details",
        ) {
            Text(
                posResolvedText(language, Res.string.pos_food_updated_branch_revision_en, Res.string.pos_food_updated_branch_revision_ar, updatedTime, page.branchRevision.value, revIso),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            if (isKitchen) {
                Text(foodCopy(FoodCopy.STATION_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
                val activeStationId = when (val query = page.query) {
                    is LocalFoodUiQuery.StationTasks -> query.stationId
                    is LocalFoodUiQuery.Task -> query.stationId
                    else -> null
                }
                activeStationId?.let { FoodIdentifier(foodCopy(FoodCopy.STATION_ID), it.value) }
                if (state.form == null) KitchenStationLookupFields(state, controller, token, browse)
            } else {
                if (controller.foodCashFinancialOnly) {
                    Notice(posResolvedText(language, Res.string.pos_food_financial_accounting_only_apply_a_ge_en, Res.string.pos_food_financial_accounting_only_apply_a_ge_ar), info = true, screen = "food.diagnostics")
                } else if (state.workflow == LocalWorkflow.FOOD && !controller.foodChecksOnly && !controller.foodTableAssignmentsOnly) {
                    Notice(foodCopy(FoodCopy.PAYMENT_HELD), info = true, screen = "food.diagnostics")
                }
                if (state.form == null) {
                    if (controller.foodCashFinancialOnly) {
                        if (state.formInput == null && !state.formFrozen) FoodCashFinancialLookupFields(state, controller, token, browse)
                    } else {
                        FoodExactLookupFields(state, controller, token, browse)
                    }
                }
            }
        }
    }
}

/** Interactive order-time choice, modifier badge, course/hold, and note selector card for Menu items. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodMenuRecipeSelectorCard(
    recipe: LocalFoodUiRecipe,
    canSelect: Boolean,
    maxServings: Int,
    onAdd: (choiceId: com.ukkera.pos.types.DomainId, count: Int, itemNote: String, seatNote: String, course: Int?, held: Boolean) -> Unit,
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

    val selectedName = language.text(selectedChoice.names).ifBlank {
        if (language == AppLanguage.ARABIC) selectedChoice.names.english else selectedChoice.names.arabic
    }

    FoodPanel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusPill(foodCopy(if (recipe.active) FoodCopy.ACTIVE else FoodCopy.INACTIVE), caution = !recipe.active)
            Text(language.foodQuantity(recipe.portionQuantity), style = MaterialTheme.typography.labelLarge, color = Muted, modifier = Modifier.weight(1f))
            if (selectedChoice.modifierIds.isNotEmpty()) {
                StatusPill(
                    foodModifierCountLabel(selectedChoice.modifierIds.size, language),
                    info = true,
                )
            }
        }
        Text(posResolvedText(language, Res.string.pos_r2_food_choose_variant_en, Res.string.pos_r2_food_choose_variant_ar), style = MaterialTheme.typography.labelLarge, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            recipe.choices.forEach { choice ->
                key(choice.choiceId) {
                    val choiceLabel = language.text(choice.names).ifBlank {
                        if (language == AppLanguage.ARABIC) choice.names.english else choice.names.arabic
                    }
                    FilterChip(
                        selected = choice.choiceId == selectedChoice.choiceId,
                        onClick = { selectedChoiceId = choice.choiceId },
                        enabled = recipe.active,
                        label = { Text(choiceLabel) },
                        modifier = Modifier.touchTarget(),
                    )
                }
            }
        }
        if (selectedChoice.modifierIds.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                selectedChoice.modifierIds.forEach { modId ->
                    StatusPill(
                        posResolvedText(
                            language,
                            Res.string.pos_r2_food_modifier_badge_en,
                            Res.string.pos_r2_food_modifier_badge_ar,
                            BilingualRtlFormatting.isolateCode(modId.value.take(6)),
                        ),
                        info = true,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(posResolvedText(language, Res.string.pos_r2_food_servings_stepper_en, Res.string.pos_r2_food_servings_stepper_ar), style = MaterialTheme.typography.labelLarge, color = Muted)
            OutlinedButton(
                onClick = { if (clampedCount > 1) servingCount = clampedCount - 1 },
                enabled = canSelect && clampedCount > 1,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) { Text("−") }
            Text(language.digits(clampedCount.toString()), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            OutlinedButton(
                onClick = { if (clampedCount < maxServings) servingCount = clampedCount + 1 },
                enabled = canSelect && clampedCount < maxServings,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) { Text("+") }
        }
        Text(posResolvedText(language, Res.string.pos_r2_food_course_selector_en, Res.string.pos_r2_food_course_selector_ar), style = MaterialTheme.typography.labelLarge, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FOOD_COURSE_OPTIONS.forEach { courseOption ->
                FilterChip(
                    selected = selectedCourse == courseOption,
                    onClick = { selectedCourse = courseOption },
                    enabled = canSelect,
                    label = { Text(foodCourseText(courseOption)) },
                    modifier = Modifier.touchTarget(),
                )
            }
            FilterChip(
                selected = holdSelected,
                onClick = { holdSelected = !holdSelected },
                enabled = canSelect,
                label = { Text(posResolvedText(language, Res.string.pos_r2_food_hold_toggle_en, Res.string.pos_r2_food_hold_toggle_ar)) },
                modifier = Modifier.touchTarget(),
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
        val addLabel = posResolvedText(
            language,
            Res.string.pos_r2_food_add_to_check_en,
            Res.string.pos_r2_food_add_to_check_ar,
            clampedCount.toString(),
            language.digits(clampedCount.toString()),
        )
        Button(
            onClick = {
                onAdd(selectedChoice.choiceId, clampedCount, itemNote, seatNote, selectedCourse, holdSelected)
                servingCount = 1
                itemNote = ""
                seatNote = ""
            },
            enabled = canSelect,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.touchTarget().semantics { contentDescription = "$addLabel · $selectedName" },
        ) {
            Text(addLabel)
        }
        FoodDisclosure {
            FoodIdentifier(foodCopy(FoodCopy.RECIPE_ID), recipe.recipeId.value)
            Text("${foodCopy(FoodCopy.RECIPE_REVISION)}: ${language.digits(recipe.recipeRevision.value.toString())}", style = MaterialTheme.typography.bodySmall, color = Muted)
            FoodIdentifier(posText(Res.string.pos_food_sku_label_en, Res.string.pos_food_sku_label_ar), recipe.outputSkuId.value)
            FoodIdentifier(foodCopy(FoodCopy.UNIT_ID), recipe.portionQuantity.unitId.value)
            FoodIdentifier(foodCopy(FoodCopy.CHOICE_ID), selectedChoice.choiceId.value)
            if (selectedChoice.modifierIds.isEmpty()) Text(foodCopy(FoodCopy.NO_MODIFIERS), style = MaterialTheme.typography.bodySmall, color = Muted)
            selectedChoice.modifierIds.forEach { FoodIdentifier(foodCopy(FoodCopy.MODIFIERS), it.value) }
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
