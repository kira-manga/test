package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.UtcInstant

private fun formatFoodObservedTime(observedAt: UtcInstant): String {
    val iso = observedAt.canonicalString()
    val short = if (iso.length >= 16 && iso[10] == 'T') "${iso.substring(11, 16)} UTC" else iso
    return BilingualRtlFormatting.isolateCode(short)
}

/** Content in the existing recovery/form LazyColumn; no gateway, mutation or second lifecycle. */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.localFoodContent(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken) {
    item("food-navigation") { FoodNavigation(state, controller, token) }
    if (controller.foodTableAssignmentsOnly && state.foodQuery is LocalFoodUiQuery.Check &&
        state.readProblem in setOf(LocalServiceProblem.UNAVAILABLE, LocalServiceProblem.FOOD_TARGET_UNAVAILABLE))
        item("food-table-check-unavailable") { Notice(LocalAppLanguage.current.text(LocalText(
            "This check's detail is unavailable through this connection. Delivery check details require a compatible workflow. A failed read does not establish an absent table assignment.",
            "تفاصيل هذا الطلب غير متاحة عبر هذا الاتصال. تتطلب تفاصيل طلب التوصيل مسارًا متوافقًا. فشل القراءة لا يثبت عدم وجود تعيين للطاولة.")), caution = true) }
    val page = state.page?.food ?: return
    val forms = state.page?.forms.orEmpty()
    val browse = !state.working && state.form == null && !state.formFrozen
    val isKitchen = state.workflow == LocalWorkflow.KITCHEN
    when (val body = page.body) {
        is LocalFoodUiBody.Floors, is LocalFoodUiBody.Tables, is LocalFoodUiBody.Table ->
            localFoodFloorContent(body, controller, token, browse, page.query.tableAssignmentTarget())
        is LocalFoodUiBody.TableAssignment -> item("food-table-assignment") {
            FoodPanel {
                val language = LocalAppLanguage.current
                FoodIdentifier(language.text(LocalText("Check ID", "معرف الطلب")), body.target.orderId.value)
                if (body.tableId == null) Notice(language.text(LocalText(
                    "This check has no managed table assignment. Its service reference is only a label.",
                    "هذا الطلب غير معيّن لطاولة مُدارة. مرجع الخدمة هو وصف فقط.")))
                else {
                    FoodIdentifier(language.text(LocalText("Assigned floor ID", "معرف القاعة المعيّنة")), checkNotNull(body.floorId).value)
                    FoodIdentifier(language.text(LocalText("Assigned table ID", "معرف الطاولة المعيّنة")), body.tableId.value)
                }
                Notice(language.text(LocalText(
                    "Assignment changes only the typed table binding, not the check owner, service labels, stock, kitchen work or payments. Destination availability is checked again by the Master.",
                    "التعيين يغير ربط الطاولة فقط، وليس مالك الطلب أو أوصاف الخدمة أو المخزون أو عمل المطبخ أو المدفوعات. يعيد الجهاز الرئيسي التحقق من الوجهة.")), caution = true)
                if (!body.eligible) Notice(language.text(LocalText(
                    "Closed work or a pending ownership handoff cannot be moved.",
                    "لا يمكن نقل طلب أُغلق عمله أو ينتظر تسليم الملكية.")), caution = true)
                else if (!body.assignmentAllowed) Notice(language.text(LocalText(
                    "Table assignment is not currently available with this session's permissions.",
                    "تعيين الطاولة غير متاح حاليًا بصلاحيات هذه الجلسة.")), caution = true)
                else if (body.assignmentAllowed) OutlinedButton(onClick = {
                    controller.selectFood(LocalFoodUiQuery.FloorDirectory(assignment = body.target), token)
                }, enabled = browse, modifier = Modifier.touchTarget()) {
                    Text(language.text(LocalText("Choose destination table", "اختيار الطاولة الوجهة")))
                }
                OutlinedButton(onClick = { controller.selectFood(LocalFoodUiQuery.Check(body.target.orderId), token) },
                    enabled = browse, modifier = Modifier.touchTarget()) {
                    Text(language.text(LocalText("Back to check", "العودة إلى الطلب")))
                }
            }
        }
        is LocalFoodUiBody.Financial -> {
            if (body.groups.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.WALLET, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            items(body.groups, key = { "food-financial-${it.key}" }) { group ->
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
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        body.checks.chunked(columns).forEach { rowChecks ->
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
                                                Modifier.fillMaxSize().padding(18.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                FoodCheckHeader(check, compact = true)
                                                Spacer(Modifier.weight(1f))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    PosPrimaryButton(
                                                        text = language.text(LocalText("Open check", "فتح الطلب")),
                                                        onClick = { controller.selectFood(LocalFoodUiQuery.Check(check.orderId), token) },
                                                        enabled = browse,
                                                    )
                                                }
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
                        Notice(LocalAppLanguage.current.text(foodDeliveryDraftNoticeText()), caution = true,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    if (body.check.portionCount == 0) {
                        val language = LocalAppLanguage.current
                        Text(language.text(if (controller.foodTableAssignmentsOnly || controller.foodCashFinancialOnly) LocalText(
                            "This check has no items.", "لا توجد أصناف في هذا الطلب.") else LocalText(
                            "Empty unpaid check: no items or captured quotation yet. Add menu items below.",
                            "طلب فارغ غير مدفوع: لا أصناف ولا عرض سعر مسجل بعد. أضف أصناف القائمة أدناه.")),
                            style = MaterialTheme.typography.bodySmall, color = Muted)
                    } else FoodQuote(body.originalQuotedTotal, body.chargeResolutionRequired)
                    if (!controller.foodTableAssignmentsOnly) FoodCurrentUnpaid(body.currentUnpaidPayable)
                    body.financial?.let { FoodFinancialResponsibility(it) }
                    if (!controller.foodTableAssignmentsOnly) {
                        Notice(LocalAppLanguage.current.text(if (controller.foodCashFinancialOnly) foodCashFinancialKitchenNoticeText(body)
                            else foodKitchenNoticeText(body)), caution = true,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        Text(foodCopy(FoodCopy.PREPARATION_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!controller.foodChecksOnly && !controller.foodCashFinancialOnly && state.workflow == LocalWorkflow.FOOD && body.tableAssignmentAvailable && body.check.service.channel == "DINE_IN" &&
                            !body.check.workClosed && body.check.handoffId == null) OutlinedButton(onClick = {
                            controller.selectFood(LocalFoodUiQuery.TableAssignment(body.check.orderId,
                                body.check.orderStorageRevision), token)
                        }, enabled = browse, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(LocalAppLanguage.current.text(LocalText("Review or change assigned table", "مراجعة الطاولة المعيّنة أو تغييرها")))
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
            val completeLines = if ((page.query as? LocalFoodUiQuery.Check)?.afterPortionId == null && page.next == null)
                body.completeCommercialLines() else null
            if (completeLines != null) items(completeLines, key = { "food-commercial-${it.lineId.value}" }) { line ->
                FoodPanel {
                    val language = LocalAppLanguage.current
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(line.description, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
                        StatusPill(language.text(LocalText("${line.portionCount} servings", "${language.digits(line.portionCount.toString())} حصص")))
                    }
                    FoodQuantity(line.quantity)
                    if (line.itemNote.isNotEmpty()) Text("${foodCopy(FoodCopy.ITEM_NOTE)}: ${line.itemNote}", style = MaterialTheme.typography.bodySmall, color = Muted)
                    if (line.seatNote.isNotEmpty()) Text("${language.text(LocalText("Line seat note", "ملاحظة مقعد السطر"))}: ${isolateIdentifiersInRtl(line.seatNote, language)}", style = MaterialTheme.typography.bodySmall, color = Muted)
                    FoodDisclosure { FoodIdentifier(language.text(LocalText("Original line ID", "معرف السطر الأصلي")), line.lineId.value) }
                }
            } else if (body.check.portionCount > 0) item("food-incomplete-commercial-quantity") {
                Notice(LocalAppLanguage.current.text(LocalText(
                    "This page is not a complete commercial-line quantity. Browse preparation members separately; no whole-line quantity is inferred from a partial page.",
                    "هذه الصفحة لا تعرض كمية السطر التجاري كاملة. استعرض حصص التحضير بصورة منفصلة؛ لا تُستنتج كمية السطر كاملة من صفحة جزئية.")), caution = true)
            }
            if (body.portions.isEmpty() && state.readProblem == null) item("food-empty") {
                PosEmptyState(glyph = Glyph.ORDER, title = foodCopy(FoodCopy.EMPTY_PAGE))
            }
            items(body.portions, key = { "food-portion-${it.portionId.value}" }) { portion -> FoodPanel {
                Text(LocalAppLanguage.current.text(LocalText("Preparation member", "حصة التحضير")), style = MaterialTheme.typography.labelMedium, color = Muted)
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
            items(body.recipes, key = { "food-recipe-${it.recipeId.value}" }) { recipe ->
                val language = LocalAppLanguage.current
                FoodPanel {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(foodCopy(if (recipe.active) FoodCopy.ACTIVE else FoodCopy.INACTIVE), caution = !recipe.active)
                        Text(language.foodQuantity(recipe.portionQuantity), style = MaterialTheme.typography.labelLarge, color = Muted)
                    }
                    recipe.choices.forEach { choice -> key(choice.choiceId) {
                        val name = language.text(choice.names).ifBlank { if (language == AppLanguage.ARABIC) choice.names.english else choice.names.arabic }
                        val canSelect = !state.working && !state.recoveryRequired && !state.formFrozen && recipe.active &&
                            forms.any { it.action in foodSelectionActions } &&
                            (state.form == null || state.form.descriptor.action in foodSelectionActions &&
                                state.form.lines.size < 8 && state.form.foodServingCount()?.let { it < 8 } == true)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            FoodDisclosure {
                                FoodIdentifier(foodCopy(FoodCopy.CHOICE_ID), choice.choiceId.value)
                                if (choice.modifierIds.isEmpty()) Text(foodCopy(FoodCopy.NO_MODIFIERS), style = MaterialTheme.typography.bodySmall, color = Muted)
                                choice.modifierIds.forEach { FoodIdentifier(foodCopy(FoodCopy.MODIFIERS), it.value) }
                            }
                            val selectLabel = foodCopy(FoodCopy.SELECT_SERVING)
                            Button(onClick = { controller.chooseFood(recipe.recipeId, choice.choiceId, token) }, enabled = canSelect,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget().semantics { contentDescription = "$selectLabel · $name" }) {
                                Text(selectLabel)
                            }
                        }
                    } }
                    FoodDisclosure {
                        FoodIdentifier(foodCopy(FoodCopy.RECIPE_ID), recipe.recipeId.value)
                        Text("${foodCopy(FoodCopy.RECIPE_REVISION)}: ${language.digits(recipe.recipeRevision.value.toString())}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        FoodIdentifier("SKU", recipe.outputSkuId.value)
                        FoodIdentifier(foodCopy(FoodCopy.UNIT_ID), recipe.portionQuantity.unitId.value)
                    }
                }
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
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            body.stations.chunked(columns).forEach { rowStations ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    rowStations.forEach { station ->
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
                                                            text = language.text(if (station.active) LocalText("Online", "نشط") else LocalText("Offline", "متوقف")),
                                                            caution = !station.active,
                                                        )
                                                    }
                                                    Row(
                                                        Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        StatusPill(
                                                            text = language.text(if (isPaper) LocalText("Ticket printer", "طابعة تذاكر") else LocalText("Kitchen screen", "شاشة المطبخ")),
                                                            info = true,
                                                        )
                                                        Text(
                                                            language.text(LocalText("Updated $updatedTime", "آخر تحديث $updatedTime")),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = Muted,
                                                        )
                                                    }
                                                    PosPrimaryButton(
                                                        text = language.text(LocalText("Open station queue", "فتح طابور المحطة")),
                                                        onClick = { controller.selectFood(LocalFoodUiQuery.StationTasks(station.stationId), token) },
                                                        enabled = browse,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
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
                items(body.stations, key = { "food-station-${it.stationId.value}" }) { station ->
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
                                text = language.text(if (station.active) LocalText("Active", "نشط") else LocalText("Inactive", "غير نشط")),
                                caution = !station.active,
                            )
                            StatusPill(
                                text = language.text(if (station.deliveryMode == LocalFoodDeliveryMode.PAPER) LocalText("Ticket printer", "طابعة") else LocalText("Display", "شاشة")),
                                info = true,
                            )
                        }
                        val direct = page.query is LocalFoodUiQuery.StationLabel
                        OutlinedButton(onClick = { controller.selectFood(if (direct) LocalFoodUiQuery.StationTasks(station.stationId)
                            else LocalFoodUiQuery.StationLabel(station.stationId), token) }, enabled = browse,
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                            Text(if (direct) foodCopy(FoodCopy.TASKS) else language.text(LocalText("Open station", "فتح المحطة")))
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
                    subtitle = if (isKitchen) LocalAppLanguage.current.text(LocalText(
                        "New orders sent to this station will appear here automatically.",
                        "ستظهر الطلبات الجديدة المرسلة إلى هذه المحطة هنا تلقائيًا.",
                    )) else null,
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
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            body.tasks.chunked(columns).forEach { rowTasks ->
                                Row(
                                    Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowTasks.forEach { task ->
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
                                            else -> Color(0xFFA7F3D0)
                                        }
                                        val statusLabel = when {
                                            isQueued -> language.text(LocalText("Queued", "في الانتظار"))
                                            isPreparing -> language.text(LocalText("Preparing", "قيد التحضير"))
                                            isReady -> language.text(LocalText("Ready", "جاهز"))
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
                                                    Row(
                                                        Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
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
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                            )
                                                        }
                                                        Spacer(Modifier.weight(1f))
                                                        StatusPill(
                                                            text = statusLabel,
                                                            caution = isQueued,
                                                            info = isPreparing,
                                                            error = isCancelled,
                                                        )
                                                    }
                                                    Row(
                                                        Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            language.text(LocalText("Updated $updatedTime", "آخر تحديث $updatedTime")),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = Muted,
                                                        )
                                                        Text("·", style = MaterialTheme.typography.bodySmall, color = Muted)
                                                        Text(
                                                            language.text(if (task.deliveryMode == LocalFoodDeliveryMode.PAPER) LocalText("Paper", "ورقي") else LocalText("Display", "شاشة")),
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
                                                                "${language.foodQuantity(task.quantity)}×",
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
                                                            language.text(LocalText(
                                                                "Cancellation pending. Verify whether preparation started before returning stock.",
                                                                "الإلغاء معلق. تحقق مما إذا كان التحضير قد بدأ قبل إعادة المخزون.",
                                                            )),
                                                            caution = true,
                                                        )
                                                    }
                                                    Spacer(Modifier.weight(1f))
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        if (page.query is LocalFoodUiQuery.StationTasks) {
                                                            task.kitchenBoardAction()?.let { action ->
                                                                val start = action == LocalAction.FOOD_STATION_START
                                                                val label = language.text(if (start) LocalText("Start preparing", "بدء التحضير")
                                                                    else LocalText("Mark ready", "جاهز للتسليم"))
                                                                val accessibleLabel = language.text(if (start)
                                                                    LocalText("Start preparation for ${task.serviceReference}", "بدء التحضير للطلب ${task.serviceReference}")
                                                                    else LocalText("Mark ${task.serviceReference} ready", "تسجيل جاهزية الطلب ${task.serviceReference}"))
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
                                                            ) { Text(language.text(LocalText("Details", "التفاصيل"))) }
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
                items(body.tasks, key = { "food-task-${it.taskId.value}" }) { task ->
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
                        }
                        Text(task.description, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        FoodQuantity(task.quantity)
                        Text("${foodCopy(FoodCopy.PREPARATION)}: ${language.text(foodPreparationText(task.preparation))}", style = MaterialTheme.typography.bodyMedium, color = Muted)
                        if (task.itemNote.isNotEmpty()) Text("${foodCopy(FoodCopy.ITEM_NOTE)}: ${task.itemNote}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        if (task.seatNote.isNotEmpty()) Text("${language.text(LocalText("Line seat note", "ملاحظة مقعد السطر"))}: ${isolateIdentifiersInRtl(task.seatNote, language)}", style = MaterialTheme.typography.bodySmall, color = Muted)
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
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), caution = true)
                }
            }
            if (body.recipients.isEmpty() && state.readProblem == null) item("food-recipients-empty") {
                PosEmptyState(glyph = Glyph.PERSON, title = foodCopy(FoodCopy.NO_RECIPIENTS))
            }
            items(body.recipients, key = { "food-recipient-${it.actorId.value}" }) { recipient ->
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
                    Notice(foodCopy(if (body.cursorExpired) FoodCopy.INBOX_CURSOR_EXPIRED else FoodCopy.INBOX_HELP), caution = body.cursorExpired)
                    if (!body.cursorExpired && page.next != null) Notice(foodCopy(FoodCopy.INBOX_PROGRESS))
                    if (!body.cursorExpired && body.offers.isEmpty()) Text(foodCopy(
                        if (page.next == null) FoodCopy.INBOX_PAGE_EMPTY else FoodCopy.INBOX_SCANNING_EMPTY),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
            items(body.offers, key = { "food-incoming-${it.check.orderId.value}-${it.check.handoffId?.value.orEmpty()}" }) { offer ->
                val offeredAtIso = BilingualRtlFormatting.isolateCode(offer.offeredAt.canonicalString())
                FoodPanel {
                    FoodCheckHeader(offer.check)
                    offer.financial?.let { FoodFinancialResponsibility(it) }
                    Text("${foodCopy(FoodCopy.OFFERED_AT)}: $offeredAtIso", style = MaterialTheme.typography.bodySmall, color = Muted)
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), caution = true)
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
                    Notice(foodCopy(FoodCopy.HANDOFF_WARNING), caution = true)
                    FoodCheckHeader(body.check)
                    FoodQuote(body.originalQuotedTotal, body.chargeResolutionRequired)
                    body.financial?.let { FoodFinancialResponsibility(it) }
                }
            }
            items(body.portions, key = { "food-handoff-portion-${it.portionId.value}" }) { portion -> FoodPanel { FoodPortion(portion) } }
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
            language.text(LocalText("Station controls & diagnostics", "أدوات المحطة والتشخيص"))
        } else {
            language.text(LocalText("Station & source details", "تفاصيل المحطة والمصدر"))
        }
        val sectionSubtitle = language.text(LocalText(
            "Updated $updatedTime · Lookup & source controls",
            "آخر تحديث $updatedTime · البحث وأدوات المصدر",
        ))
        ExpandableDetailsSection(
            title = sectionTitle,
            subtitle = sectionSubtitle,
            initiallyExpanded = false,
            tag = if (isKitchen) "kitchen-station-diagnostics" else "food-station-source-details",
        ) {
            Text(
                language.text(LocalText(
                    "Updated $updatedTime · Branch revision ${page.branchRevision.value}",
                    "آخر تحديث $updatedTime · مراجعة الفرع $revIso",
                )),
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
                OutlinedButton(
                    onClick = { controller.refresh(token) },
                    enabled = browse,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(foodCopy(FoodCopy.REFRESH_FIRST)) }
                if (state.form == null) KitchenStationLookupFields(state, controller, token, browse)
            } else {
                if (controller.foodCashFinancialOnly) {
                    Notice(language.text(LocalText(
                        "Financial accounting only: apply a genuine already retained payment original, not a new cash capture. Attempt reads are data, not physical instructions. Draft/Add, Send, pickup, claims, refunds and UNKNOWN resolution are unavailable here. Missing original evidence remains unavailable, not a paid or empty result.",
                        "محاسبة مالية فقط: طبّق واقعة دفع أصلية فعلية محفوظة بالفعل، وليس تحصيلًا نقديًا جديدًا. قراءات المحاولة بيانات وليست تعليمات لإجراء فعلي. لا تتوفر هنا المسودة أو الإضافة أو الإرسال أو الاستلام أو المطالبات أو رد الأموال أو حسم UNKNOWN. يبقى الدليل الأصلي المفقود غير متاح، ولا يتحول إلى نتيجة مدفوعة أو فارغة.")), caution = true)
                } else if (state.workflow == LocalWorkflow.FOOD && !controller.foodChecksOnly && !controller.foodTableAssignmentsOnly) {
                    Notice(foodCopy(FoodCopy.PAYMENT_HELD), caution = true)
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

@Composable
private fun languageEmptyKitchenTitle(isKitchen: Boolean): String = if (isKitchen) {
    LocalAppLanguage.current.text(LocalText("No active kitchen tickets", "لا توجد تذاكر مطبخ نشطة"))
} else {
    foodCopy(FoodCopy.EMPTY_PAGE)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodNavigation(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken) {
    if (controller.foodCashFinancialOnly) {
        FoodCashFinancialNavigation(state, controller, token)
        return
    }
    if (state.workflow == LocalWorkflow.KITCHEN) {
        KitchenNavigation(state, controller, token)
        return
    }
    val language = LocalAppLanguage.current
    val browse = !state.working && state.form == null && !state.formFrozen
    val fulfillment = state.workflow == LocalWorkflow.FULFILLMENT
    val checksOnly = controller.foodChecksOnly
    val tablesOnly = controller.foodTableAssignmentsOnly
    val q = state.foodQuery
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (fulfillment) Text(
            language.text(LocalText(
                "Record dine-in serving and paid counter/takeaway pickup from an owned check or collection.",
                "سجّل تقديم الطعام داخل المكان واستلام الطلب المدفوع من المنضدة أو للسفري من طلب تملكه أو تحصيله.",
            )),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PosChip(
                selected = q is LocalFoodUiQuery.MyChecks || q is LocalFoodUiQuery.Check,
                enabled = browse,
                onClick = { controller.selectFood(LocalFoodUiQuery.MyChecks(), token) },
                label = foodCopy(FoodCopy.MY_CHECKS),
            )
            if (!fulfillment) {
                if (!checksOnly && !tablesOnly) PosChip(
                    selected = q is LocalFoodUiQuery.Incoming || q is LocalFoodUiQuery.IncomingKnownOrder,
                    enabled = browse,
                    onClick = { controller.selectFood(LocalFoodUiQuery.Incoming(), token) },
                    label = foodCopy(FoodCopy.INBOX),
                )
                if (!tablesOnly) PosChip(
                    selected = q is LocalFoodUiQuery.Menu,
                    enabled = browse,
                    onClick = { controller.openFoodMenu(token) },
                    label = foodCopy(FoodCopy.MENU),
                )
                if (!checksOnly) {
                    if (!tablesOnly) PosChip(
                        selected = q is LocalFoodUiQuery.ConfiguredStations || q is LocalFoodUiQuery.StationLabel || q is LocalFoodUiQuery.StationTasks || q is LocalFoodUiQuery.Task,
                        enabled = browse,
                        onClick = { controller.selectFood(LocalFoodUiQuery.ConfiguredStations(), token) },
                        label = foodCopy(FoodCopy.STATIONS),
                    )
                    PosChip(
                        selected = q is LocalFoodUiQuery.FloorDirectory || q is LocalFoodUiQuery.FloorTables || q is LocalFoodUiQuery.TableDefinition || q is LocalFoodUiQuery.TableAssignment,
                        enabled = browse,
                        onClick = { controller.selectFood(LocalFoodUiQuery.FloorDirectory(), token) },
                        label = language.text(LocalText("Floors and tables", "القاعات والطاولات")),
                    )
                    if (!tablesOnly) PosChip(
                        selected = q is LocalFoodUiQuery.OwnClaims || q is LocalFoodUiQuery.Claim,
                        enabled = browse,
                        onClick = { controller.selectFood(LocalFoodUiQuery.OwnClaims(), token) },
                        label = foodCopy(FoodCopy.MY_CLAIMS),
                    )
                }
            }
            OutlinedButton(
                onClick = { controller.refresh(token) },
                enabled = browse || !state.working && !state.formFrozen && !state.recoveryRequired && state.form?.descriptor?.action in foodSelectionActions,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                PosIcon(Glyph.REFRESH, tint = Muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(copy(Copy.REFRESH))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodExactLookupFields(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken, browse: Boolean) {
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
    if (invalid) Notice(foodCopy(FoodCopy.INVALID_ID), caution = true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodCashFinancialNavigation(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken) {
    val language = LocalAppLanguage.current
    val browse = !state.working && state.form == null && state.formInput == null && !state.formFrozen
    val q = state.foodQuery
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PosChip(
            selected = q is LocalFoodUiQuery.MyChecks || q is LocalFoodUiQuery.Check,
            enabled = browse,
            onClick = { controller.selectFood(LocalFoodUiQuery.MyChecks(), token) },
            label = foodCopy(FoodCopy.MY_CHECKS),
        )
        PosChip(
            selected = q is LocalFoodUiQuery.OwnPendingPayments,
            enabled = browse,
            onClick = { controller.selectFood(LocalFoodUiQuery.OwnPendingPayments(), token) },
            label = language.text(LocalText("Own pending payment originals", "وقائع الدفع الأصلية المعلقة الخاصة بي")),
        )
        OutlinedButton(onClick = { controller.refresh(token) }, enabled = browse && !state.attachmentReviewRequired,
            shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
            PosIcon(Glyph.REFRESH, tint = Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(copy(Copy.REFRESH))
        }
    }
}

@Composable
private fun FoodCashFinancialLookupFields(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken, browse: Boolean) {
    val language = LocalAppLanguage.current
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
    Notice(language.text(LocalText(
        "Read a genuine payment original by its recording operation ID. The Master checks CASH_READ and original ownership. Applying its retained outcome is a separate reviewed and saved operation; this lookup cannot capture money.",
        "اقرأ واقعة دفع أصلية فعلية بمعرف عملية تسجيلها. يتحقق الجهاز الرئيسي من CASH_READ والملكية الأصلية. تطبيق نتيجتها المحفوظة عملية منفصلة تُراجع وتُحفظ؛ ولا يمكن لهذه القراءة تحصيل مال.")))
    FoodFinancialIdentifierInput(recording, browse, LocalText("Payment recording operation ID", "معرف عملية تسجيل الدفع")) {
        recording = it; invalid = false
    }
    OutlinedButton(onClick = { lookup(recording) { LocalFoodUiQuery.PaymentOriginal(OperationId(it.value)) } }, enabled = browse,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(language.text(LocalText("Read retained payment original", "قراءة واقعة الدفع الأصلية المحفوظة"))) }

    CardHeading(language.text(LocalText("Owned check and collection", "الطلب والتحصيل المملوكان")))
    FoodFinancialIdentifierInput(order, browse, LocalText("Owned check ID", "معرف الطلب المملوك")) { order = it; invalid = false }
    OutlinedButton(onClick = { lookup(order) { LocalFoodUiQuery.Check(it) } }, enabled = browse,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_CHECK)) }
    FoodFinancialIdentifierInput(collection, browse, LocalText("Owned collection ID", "معرف التحصيل المملوك")) { collection = it; invalid = false }
    OutlinedButton(onClick = { lookup(collection) { LocalFoodUiQuery.Collection(it) } }, enabled = browse,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_COLLECTION)) }
    Notice(language.text(LocalText(
        "Paid receipt lookup requires the separate scoped RETURN_RECEIPT_LOOKUP permission. ORDER_READ alone does not grant receipt or payment-original access.",
        "تتطلب قراءة الإيصال المدفوع صلاحية RETURN_RECEIPT_LOOKUP المحددة المستقلة. لا يمنح ORDER_READ وحده الوصول إلى الإيصال أو واقعة الدفع الأصلية.")))
    FoodFinancialIdentifierInput(sale, browse, LocalText("Paid sale ID for receipt", "معرف البيع المدفوع لقراءة الإيصال")) { sale = it; invalid = false }
    OutlinedButton(onClick = { lookup(sale) { LocalFoodUiQuery.Receipt(it) } }, enabled = browse,
        shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(foodCopy(FoodCopy.OPEN_RECEIPT)) }

    CardHeading(language.text(LocalText("Exact attempt recording lookup", "قراءة تسجيل المحاولة المحددة")))
    Notice(language.text(LocalText(
        "Enter all five original coordinates: order, collection, cash session, attempt and intent operation. No ID is guessed from a collection or generated here. A successful read is retained DATA only, not permission or a physical Start instruction.",
        "أدخل الإحداثيات الأصلية الخمسة كاملة: الطلب والتحصيل والجلسة النقدية والمحاولة وعملية الطلب الأصلي. لا يُخمّن أي معرف من التحصيل ولا يُنشأ هنا. القراءة الناجحة بيانات محفوظة فقط وليست إذنًا أو تعليمات لبدء إجراء فعلي.")))
    FoodFinancialIdentifierInput(attemptOrder, browse, LocalText("Original attempt order ID", "معرف طلب المحاولة الأصلي")) { attemptOrder = it; invalid = false }
    FoodFinancialIdentifierInput(attemptCollection, browse, LocalText("Original attempt collection ID", "معرف تحصيل المحاولة الأصلي")) { attemptCollection = it; invalid = false }
    FoodFinancialIdentifierInput(attemptSession, browse, LocalText("Original cash session ID", "معرف الجلسة النقدية الأصلي")) { attemptSession = it; invalid = false }
    FoodFinancialIdentifierInput(attemptId, browse, LocalText("Original attempt ID", "معرف المحاولة الأصلي")) { attemptId = it; invalid = false }
    FoodFinancialIdentifierInput(attemptIntent, browse, LocalText("Original intent operation ID", "معرف عملية الطلب الأصلي")) { attemptIntent = it; invalid = false }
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
    }, enabled = browse, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(language.text(LocalText("Read exact attempt recording", "قراءة تسجيل المحاولة المحددة"))) }
    if (invalid) Notice(foodCopy(FoodCopy.INVALID_ID), caution = true)
}

@Composable
private fun FoodFinancialIdentifierInput(value: String, enabled: Boolean, label: LocalText, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 36) change(it) }, enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
        singleLine = true, label = { Text(LocalAppLanguage.current.text(label)) }, modifier = Modifier.fillMaxWidth())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KitchenNavigation(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken) {
    val language = LocalAppLanguage.current
    val browse = !state.working && state.form == null && state.formInput == null && !state.formFrozen
    val q = state.foodQuery
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PosChip(
            selected = q is LocalFoodUiQuery.ConfiguredStations || q is LocalFoodUiQuery.StationLabel,
            enabled = browse,
            onClick = { controller.selectFood(LocalFoodUiQuery.ConfiguredStations(), token) },
            label = language.text(LocalText("Stations", "المحطات")),
            leadingGlyph = Glyph.GRID,
        )
        (state.foodQuery as? LocalFoodUiQuery.Task)?.let {
            PosChip(
                selected = false,
                enabled = browse,
                onClick = { controller.returnKitchenBoard(token) },
                label = language.text(LocalText("Back to queue", "العودة للطابور")),
                leadingGlyph = Glyph.BACK,
            )
        }
        OutlinedButton(
            onClick = { controller.refresh(token) },
            enabled = browse,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.touchTarget(),
        ) {
            PosIcon(Glyph.REFRESH, tint = Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(copy(Copy.REFRESH))
        }
    }
}

@Composable
private fun KitchenStationLookupFields(state: LocalWorkspaceState, controller: LocalWorkflowController, token: NavigationToken, browse: Boolean) {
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
    if (invalid) Notice(foodCopy(FoodCopy.INVALID_ID), caution = true)
}

@Composable
private fun FoodPanel(content: @Composable ColumnScope.() -> Unit) {
    PosCard(padding = PaddingValues(18.dp), content = content)
}

@Composable
private fun FoodDeliveryDetails(details: LocalFoodUiDeliveryDetails) {
    val language = LocalAppLanguage.current
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(language.text(LocalText("Delivery recipient", "مستلم التوصيل")), style = MaterialTheme.typography.labelLarge)
            Text(details.recipient, style = MaterialTheme.typography.bodyLarge)
            Text(language.text(LocalText("Contact", "بيانات التواصل")), style = MaterialTheme.typography.labelLarge)
            Text(details.contact, style = MaterialTheme.typography.bodyLarge)
            Text(language.text(LocalText("Delivery address", "عنوان التوصيل")), style = MaterialTheme.typography.labelLarge)
            Text(details.address, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun formatFoodItemCount(count: Int, language: AppLanguage): String = language.text(
    LocalText(
        english = if (count == 1) "1 item" else "$count items",
        arabic = when {
            count == 0 -> "لا أصناف"
            count == 1 -> "صنف واحد"
            count == 2 -> "صنفان"
            count % 100 in 3..10 -> "${language.digits(count.toString())} أصناف"
            else -> "${language.digits(count.toString())} صنفًا"
        },
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodCheckHeader(check: LocalFoodUiCheck, compact: Boolean = false) {
    val language = LocalAppLanguage.current
    val itemsCountLabel = if (compact) {
        formatFoodItemCount(check.portionCount, language)
    } else {
        "${foodCopy(FoodCopy.PORTION_COUNT)}: ${language.digits(check.portionCount.toString())}"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            isolateIdentifiersInRtl(check.service.reference, language),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        StatusPill(language.text(foodChannelText(check.service.channel)), info = true)
        StatusPill(itemsCountLabel)
    }
    if (!compact) {
        Text(foodCopy(FoodCopy.TABLE_REFERENCE), style = MaterialTheme.typography.bodySmall, color = Muted)
    }
    if (check.service.seatNote.isNotEmpty()) {
        val seatNoteDisplay = isolateIdentifiersInRtl(check.service.seatNote, language)
        Text(
            if (compact) seatNoteDisplay else "${foodCopy(FoodCopy.SEAT_NOTE)}: $seatNoteDisplay",
            style = MaterialTheme.typography.bodyMedium,
            color = if (compact) Muted else TextPrimary,
        )
    }
    if (!compact) {
        FoodDisclosure {
            FoodIdentifier(foodCopy(FoodCopy.ORDER_ID), check.orderId.value)
            FoodIdentifier(foodCopy(FoodCopy.OWNER_ID), check.ownerId.value)
            check.handoffId?.let { FoodIdentifier(foodCopy(FoodCopy.HANDOFF_ID), it.value) }
            check.recipientId?.let { FoodIdentifier(foodCopy(FoodCopy.RECIPIENT_ID), it.value) }
            check.collectionId?.let { FoodIdentifier(foodCopy(FoodCopy.COLLECTION_ID), it.value) }
            Text("${foodCopy(FoodCopy.ORDER_STORAGE)}: ${language.digits(check.orderStorageRevision.value.toString())}", style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
private fun FoodCurrentUnpaid(amount: Money?) {
    val value = amount?.let { LocalAppLanguage.current.foodMoney(it) } ?: foodCopy(FoodCopy.CURRENT_UNPAID_UNKNOWN)
    Text("${foodCopy(FoodCopy.CURRENT_UNPAID)}: $value", style = MaterialTheme.typography.titleMedium)
    if (amount != null) Text(foodCopy(FoodCopy.CURRENT_UNPAID_WARNING), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun FoodQuote(total: Money, chargeDecision: Boolean) {
    Text("${foodCopy(FoodCopy.QUOTE)}: ${LocalAppLanguage.current.foodMoney(total)}", style = MaterialTheme.typography.titleMedium)
    Text(foodCopy(FoodCopy.QUOTE_WARNING), style = MaterialTheme.typography.bodySmall)
    if (chargeDecision) Notice(foodCopy(FoodCopy.CHARGE_REQUIRED), caution = true)
}

@Composable
private fun FoodFinancialResponsibility(value: LocalFoodUiFinancial) {
    val language = LocalAppLanguage.current
    Text("${foodCopy(FoodCopy.COLLECTION_STATUS)}: ${language.text(foodCollectionStatusText(value.status))}",
        style = MaterialTheme.typography.titleMedium)
    Text("${foodCopy(FoodCopy.COLLECTED)}: ${language.foodMoney(value.collected)}")
    Text("${foodCopy(FoodCopy.REMAINING)}: ${language.foodMoney(value.remaining)}")
    value.refundDue?.let { Text("${foodCopy(FoodCopy.REFUND_DUE)}: ${language.foodMoney(it)}") }
    if (value.pendingClaimCount > 0) Text("${foodCopy(FoodCopy.CLAIM_COUNT)}: ${language.digits(value.pendingClaimCount.toString())}")
    if (value.paymentUnresolved) Notice(language.text(foodUnavailableText(LocalFoodUnavailable.PAYMENT_UNRESOLVED)), caution = true)
    FoodDisclosure {
        FoodIdentifier(foodCopy(FoodCopy.COLLECTION_ID), value.collectionId.value)
        Text("${foodCopy(FoodCopy.COLLECTION_REVISION)}: ${language.digits(value.collectionDomainRevision.value.toString())}")
    }
}

@Composable
private fun FoodPortion(portion: LocalFoodUiPortion) {
    val language = LocalAppLanguage.current
    Text(portion.description, style = MaterialTheme.typography.titleMedium)
    FoodQuantity(portion.quantity)
    Text("${foodCopy(FoodCopy.PREPARATION)}: ${language.text(foodPreparationText(portion.preparation))}")
    Text("${foodCopy(FoodCopy.FULFILLMENT)}: ${language.text(foodFulfillmentText(portion.fulfillment))}")
    if (portion.started) Text(foodCopy(FoodCopy.STARTED))
    if (portion.cancellationRequested) Text(foodCopy(FoodCopy.CANCEL_REQUESTED))
    if (portion.itemNote.isNotEmpty()) Text("${foodCopy(FoodCopy.ITEM_NOTE)}: ${portion.itemNote}")
    if (portion.seatNote.isNotEmpty()) Text("${language.text(LocalText("Line seat note", "ملاحظة مقعد السطر"))}: ${isolateIdentifiersInRtl(portion.seatNote, language)}")
    FoodDisclosure {
        FoodIdentifier(language.text(LocalText("Original commercial line ID", "معرف السطر التجاري الأصلي")), portion.commercialLineId.value)
        FoodIdentifier(foodCopy(FoodCopy.PORTION_ID), portion.portionId.value)
        Text("${foodCopy(FoodCopy.PORTION_DOMAIN)}: ${language.digits(portion.preparationDomainRevision.value.toString())}")
    }
}

@Composable
private fun FoodQuantity(quantity: Quantity) {
    Text(LocalAppLanguage.current.foodQuantity(quantity), style = MaterialTheme.typography.titleMedium)
    FoodIdentifier(foodCopy(FoodCopy.UNIT_ID), quantity.unitId.value)
}

@Composable
internal fun FoodIdentifier(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace,
            textDirection = TextDirection.Ltr)) }
    }
}

@Composable
private fun FoodDisclosure(content: @Composable ColumnScope.() -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val stateLabel = foodCopy(if (expanded) FoodCopy.EXPANDED else FoodCopy.COLLAPSED)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = SurfaceSubtle,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .touchTarget()
                    .semantics { stateDescription = stateLabel }
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    foodCopy(if (expanded) FoodCopy.HIDE_DETAILS else FoodCopy.DETAILS),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                PosIcon(if (expanded) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT, tint = Muted)
            }
            if (expanded) {
                HorizontalDivider(color = Outline)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content,
                )
            }
        }
    }
}

/** Read-only captured metadata is inspectable, not manually editable/replaced with a live name. */
@Composable
internal fun FoodDraftDetails(fields: List<LocalFormField.Scalar>, values: Map<LocalField, LocalDraftValue>, servingId: DomainId? = null) {
    val language = LocalAppLanguage.current
    FoodDisclosure {
        servingId?.let { FoodIdentifier(foodCopy(FoodCopy.PORTION_ID), it.value) }
        fields.filter { it.readOnly }.forEach { field ->
            val draft = values[field.field] ?: LocalDraftValue()
            if (field.kind == LocalInputKind.IDENTIFIER || field.field == LocalField.MODIFIER_IDS)
                FoodIdentifier(language.text(field.label), draft.text.ifEmpty { "—" })
            else Text("${language.text(field.label)}: ${draft.text.ifEmpty { "—" }}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun FoodDraftSelectionHeader(line: LocalDraftLine) {
    val language = LocalAppLanguage.current
    val english = line.values[LocalField.NAME_ENGLISH]?.text.orEmpty()
    val arabic = line.values[LocalField.NAME_ARABIC]?.text.orEmpty()
    Text(language.text(LocalText(english, arabic)).ifBlank { if (language == AppLanguage.ARABIC) english else arabic },
        style = MaterialTheme.typography.titleMedium)
    Text(language.text(LocalText("Configured quantity per serving: ${line.values[LocalField.QUANTITY]?.text.orEmpty()}",
        "الكمية المُعدّة لكل حصة: ${language.digits(line.values[LocalField.QUANTITY]?.text.orEmpty())}")))
    Text(language.text(LocalText("Configured serving count: ${line.values[LocalField.FOOD_SERVING_COUNT]?.text.orEmpty()}",
        "عدد الحصص المُعدّة: ${language.digits(line.values[LocalField.FOOD_SERVING_COUNT]?.text.orEmpty())}")))
    FoodIdentifier(foodCopy(FoodCopy.UNIT_ID), line.values[LocalField.UNIT]?.text.orEmpty())
}

@Composable
internal fun FoodRecordedDetails(details: LocalFoodOperationDetails) {
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoodIdentifier(foodCopy(FoodCopy.RESULT_CODE), details.code)
        details.orderId?.let { FoodIdentifier(foodCopy(FoodCopy.ORDER_ID), it.value) }
        details.orderStorageRevision?.let { Text("${foodCopy(FoodCopy.ORDER_STORAGE)}: ${language.digits(it.value.toString())}") }
        details.portions.forEach { portion ->
            FoodIdentifier(foodCopy(FoodCopy.PORTION_ID), portion.portionId.value)
            Text(language.text(foodPreparationText(portion.preparation)))
            Text("${foodCopy(FoodCopy.PORTION_DOMAIN)}: ${language.digits(portion.preparationDomainRevision.value.toString())}")
            portion.originalIssueId?.let { FoodIdentifier(foodCopy(FoodCopy.ISSUE_ID), it.value) }
        }
    }
}

@Composable
internal fun FoodUnavailableTraining() {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeading(foodCopy(FoodCopy.TITLE))
        Notice(foodCopy(FoodCopy.TRAINING_UNAVAILABLE), caution = true)
    }
}
