package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.navigation.NavigationToken

/** Read-only table selection uses the existing controller and attachment lifetime. */
internal fun LazyListScope.localFoodFloorContent(body: LocalFoodUiBody,
    controller: LocalWorkflowController, token: NavigationToken, browse: Boolean,
    assignment: LocalFoodUiTableTarget? = null): Unit =
    localFoodFloorContent(
        body = body,
        foodTableAssignmentsOnly = controller.foodTableAssignmentsOnly,
        browse = browse,
        assignment = assignment,
        onSelectFood = { controller.selectFood(it, token) },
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
                    if (assignment == null && foodTableAssignmentsOnly) LocalText(
                        "Browse configured floors and tables; start assignment from your check's current table view.",
                        "تصفح القاعات والطاولات المُعدّة؛ ابدأ التعيين من عرض الطاولة الحالية لطلبك.",
                    ) else if (assignment == null) LocalText(
                        "Open a floor or table to view your authorized occupancy, seats, and open checks.",
                        "افتح قاعة أو طاولة لعرض الإشغال والمقاعد والفواتير المفتوحة المصرح بها.",
                    ) else LocalText(
                        "Choose an active destination table below, then confirm the assignment separately.",
                        "اختر طاولة وجهة مفعّلة أدناه، ثم أكّد التعيين بصورة منفصلة.",
                    ),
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
                        Text(language.text(LocalText("Review current assignment again", "مراجعة التعيين الحالي مجددًا")))
                    }
                    OutlinedButton(
                        onClick = { onSelectFood(LocalFoodUiQuery.Check(assignment.orderId)) },
                        enabled = browse,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(language.text(LocalText("Back to check", "العودة إلى الطلب")))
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
                    title = LocalAppLanguage.current.text(LocalText("No floors configured", "لا توجد قاعات مُعدّة")),
                    subtitle = LocalAppLanguage.current.text(LocalText("No floors were returned on this page.", "لم تُرجع قاعات في هذه الصفحة.")),
                )
            }
            items(body.floors, key = { "food-floor-${it.id.value}" }) { floor ->
                val language = LocalAppLanguage.current
                val rawName = language.text(floor.names)
                val duplicateName = body.floors.count { language.text(it.names) == rawName } > 1
                val displayName = if (duplicateName) "$rawName (${floor.id.value.take(8)})" else rawName
                PosCard(padding = PaddingValues(16.dp)) {
                    FloorDefinition(floor)
                    OutlinedButton(
                        onClick = { onSelectFood(LocalFoodUiQuery.FloorTables(floor.id, assignment = assignment)) },
                        enabled = browse && (assignment == null || floor.active),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(language.text(if (assignment == null && foodTableAssignmentsOnly)
                            LocalText("Browse tables in $displayName", "تصفح طاولات $displayName") else if (assignment == null)
                            LocalText("Open $displayName configuration and tables", "فتح إعداد $displayName وطاولاتها") else
                            LocalText("Choose a table in $displayName", "اختيار طاولة في $displayName")))
                    }
                }
            }
        }
        is LocalFoodUiBody.Tables -> {
            item("food-floor-definition") {
                PosCard(subtle = true, padding = PaddingValues(16.dp)) {
                    FloorDefinition(body.floor)
                }
            }
            if (body.tables.isEmpty()) item("food-table-empty") {
                PosEmptyState(
                    glyph = Glyph.GRID,
                    title = LocalAppLanguage.current.text(LocalText("No tables on this floor", "لا توجد طاولات في هذه القاعة")),
                    subtitle = LocalAppLanguage.current.text(LocalText("No tables were returned on this page.", "لم تُرجع طاولات في هذه الصفحة.")),
                )
            }
            items(body.tables, key = { "food-table-${it.id.value}" }) { table ->
                val language = LocalAppLanguage.current
                val rawName = language.text(table.names)
                val duplicateName = body.tables.count { language.text(it.names) == rawName } > 1
                val displayName = if (duplicateName) "$rawName (${table.id.value.take(8)})" else rawName
                PosCard(padding = PaddingValues(16.dp)) {
                    TableDefinition(table)
                    OutlinedButton(
                        onClick = { onSelectFood(LocalFoodUiQuery.TableDefinition(table.id, assignment)) },
                        enabled = browse && (assignment == null || body.floor.active && table.active),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(language.text(if (assignment == null)
                            LocalText("Open table definition: $displayName", "فتح تعريف الطاولة: $displayName") else
                            LocalText("Review destination table: $displayName", "مراجعة الطاولة الوجهة: $displayName")))
                    }
                }
            }
        }
        is LocalFoodUiBody.Table -> item("food-selected-table") {
            val language = LocalAppLanguage.current
            PosCard(padding = PaddingValues(18.dp)) {
                FloorDefinition(body.floor)
                HorizontalDivider(color = Outline)
                TableDefinition(body.table)
                if (assignment == null && !foodTableAssignmentsOnly) {
                    val state = body.tableState
                    if (state != null) {
                        val guestsIso = BilingualRtlFormatting.isolateCode(state.guestCount.toString())
                        val revIso = BilingualRtlFormatting.isolateCode(state.revision.value.toString())
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StatusPill(
                                text = language.text(LocalText(
                                    "Occupancy: ${state.occupancy}",
                                    "الإشغال: ${BilingualRtlFormatting.isolateCode(state.occupancy.toString())}",
                                )),
                                info = true,
                            )
                            StatusPill(
                                text = language.text(LocalText(
                                    "Guests: ${state.guestCount}",
                                    "الضيوف: $guestsIso",
                                )),
                            )
                            StatusPill(
                                text = language.text(LocalText(
                                    "Table rev ${state.revision.value}",
                                    "مراجعة $revIso",
                                )),
                                info = true,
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
                                        language.text(LocalText(
                                            "Check $shortId",
                                            "الفاتورة ${BilingualRtlFormatting.isolateCode(shortId)}",
                                        )),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    StatusPill(
                                        text = language.text(if (check.paymentLocked) LocalText("Payment locked", "مقفل للدفع")
                                            else LocalText("Unlocked", "غير مقفل")),
                                        caution = check.paymentLocked,
                                    )
                                }
                                Text(
                                    language.text(LocalText(
                                        "${check.currencyCode} · ${check.portionIds.size} portions",
                                        "$currencyIso · $portionsIso عناصر",
                                    )),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                                if (check.seats.isNotEmpty()) {
                                    Text(
                                        language.text(LocalText(
                                            "Seats: ${check.seats.joinToString { "#${it.seatNumber} ${it.guestLabel}" }}",
                                            "المقاعد: ${check.seats.joinToString { "#${it.seatNumber} ${it.guestLabel}" }}",
                                        )),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onSelectFood(LocalFoodUiQuery.Check(check.orderId)) },
                                    enabled = browse,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(
                                        language.text(LocalText(
                                            "Open check: $shortId",
                                            "فتح الفاتورة: ${BilingualRtlFormatting.isolateCode(shortId)}",
                                        )),
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            language.text(LocalText(
                                "No active floor seating recorded for your account on this table.",
                                "لا يوجد جلوس نشط مسجل لحسابك على هذه الطاولة.",
                            )),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Muted,
                        )
                    }
                }
                ExpandableDetailsSection(
                    title = language.text(LocalText("Technical IDs & revisions", "المعرفات التقنية والمراجعات")),
                    initiallyExpanded = false,
                ) {
                    IdentifierText(language.text(LocalText("Floor ID", "معرف القاعة")), body.floor.id.value)
                    IdentifierText(language.text(LocalText("Table ID", "معرف الطاولة")), body.table.id.value)
                    Text(
                        language.text(LocalText(
                            "Floor rev ${body.floor.storageRevision.value} · Table rev ${body.table.storageRevision.value}",
                            "مراجعة القاعة ${BilingualRtlFormatting.isolateCode(body.floor.storageRevision.value.toString())} · مراجعة الطاولة ${BilingualRtlFormatting.isolateCode(body.table.storageRevision.value.toString())}",
                        )),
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
                    Text(language.text(LocalText("Back to floor tables", "العودة إلى طاولات القاعة")))
                }
            }
        }
        else -> error("food.floor.body.invalid")
    }
}

@Composable
private fun FloorDefinition(floor: LocalFoodUiFloor) {
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                text = language.text(if (floor.active) LocalText("Active", "مُفعّل") else LocalText("Disabled", "مُعطّل")),
                caution = !floor.active,
            )
        }
        ConfigurationMeta(floor.id.value, floor.storageRevision.value, floor.layoutOrder)
    }
}

@Composable
private fun TableDefinition(table: LocalFoodUiTable) {
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                text = language.text(if (table.active) LocalText("Active", "مُفعّل") else LocalText("Disabled", "مُعطّل")),
                caution = !table.active,
            )
        }
        ConfigurationMeta(table.id.value, table.storageRevision.value, table.layoutOrder)
    }
}

@Composable
private fun ConfigurationMeta(id: String, revision: Long, order: Int) {
    val language = LocalAppLanguage.current
    val orderIso = BilingualRtlFormatting.isolateCode("#$order")
    val revIso = BilingualRtlFormatting.isolateCode(revision.toString())
    val shortIdIso = BilingualRtlFormatting.isolateCode(id.take(8))
    Text(
        language.text(LocalText(
            "Layout #$order · rev $revision · ${id.take(8)}",
            "الترتيب $orderIso · مراجعة $revIso · $shortIdIso",
        )),
        style = MaterialTheme.typography.bodySmall,
        color = Muted,
    )
}
