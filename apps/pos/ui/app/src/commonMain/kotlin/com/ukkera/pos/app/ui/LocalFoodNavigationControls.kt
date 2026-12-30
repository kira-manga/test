package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId

@Composable
internal fun languageEmptyKitchenTitle(isKitchen: Boolean): String = if (isKitchen) {
    posText(Res.string.pos_food_no_active_kitchen_tickets_en, Res.string.pos_food_no_active_kitchen_tickets_ar)
} else {
    foodCopy(FoodCopy.EMPTY_PAGE)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoodNavigation(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    sessionProblem: LocalServiceProblem? = null,
) {
    if (controller.foodCashFinancialOnly) {
        FoodCashFinancialNavigation(state, controller, token, sessionProblem = sessionProblem)
        return
    }
    if (state.workflow == LocalWorkflow.KITCHEN) {
        KitchenNavigation(state, controller, token, sessionProblem = sessionProblem)
        return
    }
    val browse = !state.working && state.form == null && !state.formFrozen
    val fulfillment = state.workflow == LocalWorkflow.FULFILLMENT
    val checksOnly = controller.foodChecksOnly
    val tablesOnly = controller.foodTableAssignmentsOnly
    val q = state.foodQuery
    val fullFoodNav = !fulfillment && !checksOnly && !tablesOnly
    var moreExpanded by remember(browse, q) { mutableStateOf(false) }

    val checksLabel = foodCopy(FoodCopy.MY_CHECKS)
    val menuLabel = posText(Res.string.pos_food_nav_menu_en, Res.string.pos_food_nav_menu_ar)
    val floorsLabel = posText(Res.string.pos_food_nav_floors_en, Res.string.pos_food_nav_floors_ar)
    val kitchenLabel = posText(Res.string.pos_w12_b5_tab_kitchen_en, Res.string.pos_w12_b5_tab_kitchen_ar)
    val moreLabel = posText(Res.string.pos_food_nav_more_en, Res.string.pos_food_nav_more_ar)

    val tabs = buildList {
        add(PosTabItem("checks", checksLabel, glyph = Glyph.ORDER))
        if (!fulfillment && !tablesOnly) add(PosTabItem("menu", menuLabel, glyph = Glyph.GRID))
        if (!fulfillment && !checksOnly) add(PosTabItem("floors", floorsLabel, glyph = Glyph.MENU))
        if (fullFoodNav) {
            add(PosTabItem("kitchen", kitchenLabel, glyph = Glyph.PRINTER))
            add(PosTabItem("more", moreLabel, glyph = Glyph.CHEVRON_DOWN))
        }
    }

    val activeTabId = when {
        q is LocalFoodUiQuery.Menu -> "menu"
        q is LocalFoodUiQuery.FloorDirectory || q is LocalFoodUiQuery.FloorTables ||
            q is LocalFoodUiQuery.TableDefinition || q is LocalFoodUiQuery.TableAssignment -> "floors"
        q is LocalFoodUiQuery.ConfiguredStations || q is LocalFoodUiQuery.StationLabel ||
            q is LocalFoodUiQuery.StationTasks || q is LocalFoodUiQuery.Task -> "kitchen"
        q is LocalFoodUiQuery.Incoming || q is LocalFoodUiQuery.IncomingKnownOrder ||
            q is LocalFoodUiQuery.OwnPendingPayments || q is LocalFoodUiQuery.OwnClaims ||
            q is LocalFoodUiQuery.Collection || q is LocalFoodUiQuery.Receipt ||
            q is LocalFoodUiQuery.Refund || q is LocalFoodUiQuery.Claim ||
            q is LocalFoodUiQuery.PaymentOriginal || q is LocalFoodUiQuery.PaymentAttempt -> "more"
        else -> "checks"
    }
    val selectedIndex = tabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)

    val moreOptions = listOf(
        LocalFoodUiQuery.Incoming() to posText(Res.string.pos_w12_b5_tab_incoming_en, Res.string.pos_w12_b5_tab_incoming_ar),
        LocalFoodUiQuery.OwnPendingPayments() to posText(Res.string.pos_food_nav_pending_payments_en, Res.string.pos_food_nav_pending_payments_ar),
        LocalFoodUiQuery.OwnClaims() to posText(Res.string.pos_w12_b5_tab_claims_en, Res.string.pos_w12_b5_tab_claims_ar),
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (fulfillment) {
                Text(
                    posText(Res.string.pos_food_record_dine_in_serving_and_paid_coun_en, Res.string.pos_food_record_dine_in_serving_and_paid_coun_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            LiveSyncStatusPill(
                readProblem = state.readProblem,
                sessionProblem = sessionProblem,
                working = state.working,
                onlineText = posText(Res.string.pos_workflow_live_auto_sync_en, Res.string.pos_workflow_live_auto_sync_ar),
                wasOffline = state.reconnectingFromOffline,
            )
        }
        Box(Modifier.fillMaxWidth()) {
            PosTabBar(
                tabs = tabs,
                selectedIndex = selectedIndex,
                onSelect = { idx ->
                    if (!browse) return@PosTabBar
                    when (tabs.getOrNull(idx)?.id) {
                        "checks" -> controller.selectFood(LocalFoodUiQuery.MyChecks(), token)
                        "menu" -> controller.openFoodMenu(token)
                        "floors" -> controller.browseFood(LocalFoodUiQuery.FloorDirectory(), token)
                        "kitchen" -> controller.selectFood(LocalFoodUiQuery.ConfiguredStations(), token)
                        "more" -> moreExpanded = true
                    }
                },
            )
            if (fullFoodNav) {
                Box(Modifier.align(Alignment.BottomEnd)) {
                    DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                        moreOptions.forEach { (query, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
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
        }
        if (fullFoodNav && activeTabId == "more") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                moreOptions.forEach { (query, label) ->
                    val isCurrent = query::class == q::class ||
                        (query is LocalFoodUiQuery.Incoming && q is LocalFoodUiQuery.IncomingKnownOrder)
                    PosChip(
                        selected = isCurrent,
                        enabled = browse,
                        onClick = { controller.selectFood(query, token) },
                        label = label,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoodExactLookupFields(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken, browse: Boolean) {
    val fulfillment = state.workflow == LocalWorkflow.FULFILLMENT
    val checksOnly = controller.foodChecksOnly
    val tablesOnly = controller.foodTableAssignmentsOnly
    Notice(foodCopy(FoodCopy.LOOKUP_HELP))
    var order by remember(controller, state.workflow, state.foodQuery) { mutableStateOf("") }
    var station by remember(controller, state.workflow, state.foodQuery) { mutableStateOf("") }
    var financial by remember(controller, state.workflow, state.foodQuery) { mutableStateOf("") }
    var invalid by remember(controller, state.workflow, state.foodQuery) { mutableStateOf(false) }
    fun lookup(value: String, selector: (DomainId) -> LocalFoodUiQuery) {
        val id = try { DomainId(value) } catch (_: IllegalArgumentException) { null }
        invalid = id == null
        if (id != null) controller.selectFood(selector(id), token)
    }
    OutlinedTextField(order, { if (it.length <= 36) { order = it; invalid = false } }, enabled = browse,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
        singleLine = true, label = { Text(foodCopy(FoodCopy.OWNED_ORDER)) }, modifier = Modifier.fillMaxWidth())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { lookup(order) { LocalFoodUiQuery.Check(it) } }, enabled = browse,
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_CHECK)) }
        if (!fulfillment && !checksOnly && !tablesOnly) {
            OutlinedButton(onClick = { lookup(order) { LocalFoodUiQuery.IncomingKnownOrder(it) } }, enabled = browse,
                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.REVIEW_HANDOFF)) }
        }
    }
    if (!fulfillment && !checksOnly && !tablesOnly) {
        OutlinedTextField(station, { if (it.length <= 36) { station = it; invalid = false } }, enabled = browse,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
            singleLine = true, label = { Text(foodCopy(FoodCopy.STATION_LOOKUP)) }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { lookup(station) { LocalFoodUiQuery.StationLabel(it) } }, enabled = browse,
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_STATION)) }
    }
    if (!checksOnly && !tablesOnly) {
        OutlinedTextField(financial, { if (it.length <= 36) { financial = it; invalid = false } }, enabled = browse,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
            singleLine = true, label = { Text(foodCopy(FoodCopy.FINANCIAL_LOOKUP)) }, modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { lookup(financial) { LocalFoodUiQuery.Collection(it) } }, enabled = browse,
                shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_COLLECTION)) }
            if (!fulfillment) {
                OutlinedButton(onClick = { lookup(financial) { LocalFoodUiQuery.Receipt(it) } }, enabled = browse,
                    shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_RECEIPT)) }
                OutlinedButton(onClick = { lookup(financial) { LocalFoodUiQuery.Refund(it) } }, enabled = browse,
                    shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_REFUND)) }
                OutlinedButton(onClick = { lookup(financial) { LocalFoodUiQuery.Claim(it) } }, enabled = browse,
                    shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_CLAIM)) }
            }
        }
    }
    if (invalid) Notice(foodCopy(FoodCopy.INVALID_ID), caution = true, code = "POS-FOD-012", screen = "food.navigation.controls")
}

@Composable
private fun FoodCashFinancialNavigation(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    sessionProblem: LocalServiceProblem? = null,
) {
    val browse = !state.working && state.form == null && state.formInput == null && !state.formFrozen
    val q = state.foodQuery
    val tabs = listOf(
        PosTabItem("checks", foodCopy(FoodCopy.MY_CHECKS), glyph = Glyph.ORDER),
        PosTabItem("pending", posText(Res.string.pos_food_nav_pending_payments_en, Res.string.pos_food_nav_pending_payments_ar), glyph = Glyph.WALLET),
    )
    val selectedIndex = if (q is LocalFoodUiQuery.OwnPendingPayments) 1 else 0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            LiveSyncStatusPill(
                readProblem = state.readProblem,
                sessionProblem = sessionProblem,
                working = state.working,
                onlineText = posText(Res.string.pos_workflow_live_auto_sync_en, Res.string.pos_workflow_live_auto_sync_ar),
                wasOffline = state.reconnectingFromOffline,
            )
        }
        PosTabBar(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = { idx ->
                if (!browse) return@PosTabBar
                if (idx == 0) controller.selectFood(LocalFoodUiQuery.MyChecks(), token)
                else controller.selectFood(LocalFoodUiQuery.OwnPendingPayments(), token)
            },
        )
    }
}

@Composable
internal fun FoodCashFinancialLookupFields(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken, browse: Boolean) {
    // Unsaved selectors are ephemeral. A new query or attachment review drops them;
    // no selector is a staged operation, native source or instruction capability.
    var recording by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var order by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var collection by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var sale by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var attemptOrder by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var attemptCollection by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var attemptSession by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var attemptId by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var attemptIntent by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf("") }
    var invalid by remember(controller, state.foodQuery, state.attachmentReviewRequired) { mutableStateOf(false) }
    fun id(value: String): DomainId? = try { DomainId(value) } catch (_: IllegalArgumentException) { null }
    fun lookup(value: String, selector: (DomainId) -> LocalFoodUiQuery) {
        val selected = id(value)
        invalid = selected == null
        if (selected != null) controller.selectFood(selector(selected), token)
    }
    Notice(posText(Res.string.pos_food_read_a_genuine_payment_original_by_i_en, Res.string.pos_food_read_a_genuine_payment_original_by_i_ar))
    FoodFinancialIdentifierInput(recording, browse, posLocalText(Res.string.pos_food_payment_recording_operation_id_en, Res.string.pos_food_payment_recording_operation_id_ar)) {
        recording = it; invalid = false
    }
    OutlinedButton(onClick = { lookup(recording) { LocalFoodUiQuery.PaymentOriginal(OperationId(it.value)) } }, enabled = browse,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_food_read_retained_payment_original_en, Res.string.pos_food_read_retained_payment_original_ar)) }

    CardHeading(posText(Res.string.pos_food_owned_check_and_collection_en, Res.string.pos_food_owned_check_and_collection_ar))
    FoodFinancialIdentifierInput(order, browse, posLocalText(Res.string.pos_food_owned_check_id_en, Res.string.pos_food_owned_check_id_ar)) { order = it; invalid = false }
    OutlinedButton(onClick = { lookup(order) { LocalFoodUiQuery.Check(it) } }, enabled = browse,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_CHECK)) }
    FoodFinancialIdentifierInput(collection, browse, posLocalText(Res.string.pos_food_owned_collection_id_en, Res.string.pos_food_owned_collection_id_ar)) { collection = it; invalid = false }
    OutlinedButton(onClick = { lookup(collection) { LocalFoodUiQuery.Collection(it) } }, enabled = browse,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_COLLECTION)) }
    Notice(posText(Res.string.pos_food_paid_receipt_lookup_requires_the_sep_en, Res.string.pos_food_paid_receipt_lookup_requires_the_sep_ar))
    FoodFinancialIdentifierInput(sale, browse, posLocalText(Res.string.pos_food_paid_sale_id_for_receipt_en, Res.string.pos_food_paid_sale_id_for_receipt_ar)) { sale = it; invalid = false }
    OutlinedButton(onClick = { lookup(sale) { LocalFoodUiQuery.Receipt(it) } }, enabled = browse,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_RECEIPT)) }

    CardHeading(posText(Res.string.pos_food_exact_attempt_recording_lookup_en, Res.string.pos_food_exact_attempt_recording_lookup_ar))
    Notice(posText(Res.string.pos_food_enter_all_five_original_coordinates_en, Res.string.pos_food_enter_all_five_original_coordinates_ar))
    FoodFinancialIdentifierInput(attemptOrder, browse, posLocalText(Res.string.pos_food_original_attempt_order_id_en, Res.string.pos_food_original_attempt_order_id_ar)) { attemptOrder = it; invalid = false }
    FoodFinancialIdentifierInput(attemptCollection, browse, posLocalText(Res.string.pos_food_original_attempt_collection_id_en, Res.string.pos_food_original_attempt_collection_id_ar)) { attemptCollection = it; invalid = false }
    FoodFinancialIdentifierInput(attemptSession, browse, posLocalText(Res.string.pos_food_original_cash_session_id_en, Res.string.pos_food_original_cash_session_id_ar)) { attemptSession = it; invalid = false }
    FoodFinancialIdentifierInput(attemptId, browse, posLocalText(Res.string.pos_food_original_attempt_id_en, Res.string.pos_food_original_attempt_id_ar)) { attemptId = it; invalid = false }
    FoodFinancialIdentifierInput(attemptIntent, browse, posLocalText(Res.string.pos_food_original_intent_operation_id_en, Res.string.pos_food_original_intent_operation_id_ar)) { attemptIntent = it; invalid = false }
    OutlinedButton(onClick = {
        val orderId = id(attemptOrder)
        val collectionId = id(attemptCollection)
        val sessionId = id(attemptSession)
        val originalAttemptId = id(attemptId)
        val intentId = id(attemptIntent)
        invalid = orderId == null || collectionId == null || sessionId == null || originalAttemptId == null || intentId == null
        if (orderId != null && collectionId != null && sessionId != null && originalAttemptId != null && intentId != null)
            controller.selectFood(LocalFoodUiQuery.PaymentAttempt(orderId, collectionId, sessionId, originalAttemptId,
                OperationId(intentId.value)), token)
    }, enabled = browse, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_food_read_exact_attempt_recording_en, Res.string.pos_food_read_exact_attempt_recording_ar)) }
    if (invalid) Notice(foodCopy(FoodCopy.INVALID_ID), caution = true, code = "POS-FOD-011", screen = "food.navigation.controls")
}

@Composable
private fun FoodFinancialIdentifierInput(value: String, enabled: Boolean, label: LocalText, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 36) change(it) }, enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
        singleLine = true, label = { Text(LocalAppLanguage.current.text(label)) }, modifier = Modifier.fillMaxWidth())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KitchenNavigation(
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    sessionProblem: LocalServiceProblem? = null,
) {
    val language = LocalAppLanguage.current
    val browse = !state.working && state.form == null && state.formInput == null && !state.formFrozen
    val q = state.foodQuery
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        PosChip(
            selected = q is LocalFoodUiQuery.ConfiguredStations || q is LocalFoodUiQuery.StationLabel,
            enabled = browse,
            onClick = { controller.selectFood(LocalFoodUiQuery.ConfiguredStations(), token) },
            label = posText(Res.string.pos_food_stations_en, Res.string.pos_food_stations_ar),
            leadingGlyph = Glyph.GRID,
        )
        (state.foodQuery as? LocalFoodUiQuery.Task)?.let {
            PosChip(
                selected = false,
                enabled = browse,
                onClick = { controller.returnKitchenBoard(token) },
                label = posResolvedText(language, Res.string.pos_food_back_to_queue_en, Res.string.pos_food_back_to_queue_ar),
                leadingGlyph = Glyph.BACK,
            )
        }
        LiveSyncStatusPill(
            readProblem = state.readProblem,
            sessionProblem = sessionProblem,
            working = state.working,
            onlineText = posText(Res.string.pos_workflow_live_auto_sync_en, Res.string.pos_workflow_live_auto_sync_ar),
            wasOffline = state.reconnectingFromOffline,
        )
    }
}

@Composable
internal fun KitchenStationLookupFields(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken, browse: Boolean) {
    var station by remember(controller, state.workflow, state.foodQuery) { mutableStateOf("") }
    var invalid by remember(controller, state.workflow, state.foodQuery) { mutableStateOf(false) }
    OutlinedTextField(station, { if (it.length <= 36) { station = it; invalid = false } }, enabled = browse,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
        singleLine = true, label = { Text(foodCopy(FoodCopy.STATION_LOOKUP)) }, modifier = Modifier.fillMaxWidth())
    OutlinedButton(onClick = {
        val id = try { DomainId(station) } catch (_: IllegalArgumentException) { null }
        invalid = id == null
        if (id != null) controller.selectFood(LocalFoodUiQuery.StationLabel(id), token)
    }, enabled = browse, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_STATION)) }
    if (invalid) Notice(foodCopy(FoodCopy.INVALID_ID), caution = true, code = "POS-FOD-010", screen = "food.navigation.controls")
}
