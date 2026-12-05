package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

internal fun LazyListScope.localFoodFloorContent(body: LocalFoodUiBody,
    foodTableAssignmentsOnly: Boolean, browse: Boolean,
    assignment: LocalFoodUiTableTarget? = null,
    onSelectFood: (LocalFoodUiQuery) -> Unit) {
    item("food-floor-scope") {
        Notice(LocalAppLanguage.current.text(if (assignment == null && foodTableAssignmentsOnly) LocalText(
            "Browse configured floors and tables. Begin assignment from your own check's current table observation; selecting a table alone changes nothing. Enabled does not mean free or occupied.",
            "تصفح القاعات والطاولات المُعدّة. ابدأ التعيين من قراءة الطاولة الحالية لطلبك؛ اختيار الطاولة وحده لا يغير شيئًا. التفعيل لا يعني أن الطاولة شاغرة أو مشغولة.") else if (assignment == null) LocalText(
            "Configured floors and tables. Open a table to inspect your authorized occupancy, seats, and payable checks, or split and merge unlocked checks. Enabled does not mean free or occupied; selecting a table never discloses another employee's checks. Pages use stable ID order; layout order is configuration metadata.",
            "القاعات والطاولات المُعدّة. افتح طاولة لعرض حالة الإشغال والمقاعد والفواتير القابلة للدفع المصرح بها، أو لتقسيم الفواتير غير المقفلة ودمجها. التفعيل لا يعني أن الطاولة شاغرة أو مشغولة؛ اختيار الطاولة لا يكشف فواتير موظف آخر. ترتيب الصفحات حسب المعرف الثابت؛ ترتيب المخطط من بيانات الإعداد.") else LocalText(
            "Choose an active destination for this check, then confirm the assignment separately. Browsing does not move the check. Table assignment does not transfer ownership, replay preparation or change stock/payments. Enabled is not an occupancy status.",
            "اختر وجهة مفعّلة لهذا الطلب، ثم أكّد التعيين بصورة منفصلة. التصفح لا ينقل الطلب. تعيين الطاولة لا ينقل الملكية ولا يكرر التحضير ولا يغير المخزون أو المدفوعات. التفعيل ليس حالة إشغال.")), caution = true)
        if (assignment != null) {
            OutlinedButton(onClick = { onSelectFood(LocalFoodUiQuery.TableAssignment(assignment.orderId,
                assignment.expectedOrderStorageRevision)) }, enabled = browse, modifier = Modifier.touchTarget()) {
                Text(LocalAppLanguage.current.text(LocalText("Review current assignment again", "مراجعة التعيين الحالي مجددًا")))
            }
            OutlinedButton(onClick = { onSelectFood(LocalFoodUiQuery.Check(assignment.orderId)) },
                enabled = browse, modifier = Modifier.touchTarget()) {
                Text(LocalAppLanguage.current.text(LocalText("Back to check", "العودة إلى الطلب")))
            }
        }
    }
    when (body) {
        is LocalFoodUiBody.Floors -> {
            if (body.floors.isEmpty()) item("food-floor-empty") {
                Notice(LocalAppLanguage.current.text(LocalText("No floors on this page.", "لا توجد قاعات في هذه الصفحة.")))
            }
            items(body.floors, key = { "food-floor-${it.id.value}" }) { floor ->
                val language = LocalAppLanguage.current
                val rawName = language.text(floor.names)
                val duplicateName = body.floors.count { language.text(it.names) == rawName } > 1
                val displayName = if (duplicateName) "$rawName (${floor.id.value.take(8)})" else rawName
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FloorDefinition(floor)
                    OutlinedButton(onClick = { onSelectFood(LocalFoodUiQuery.FloorTables(floor.id, assignment = assignment)) },
                        enabled = browse && (assignment == null || floor.active), modifier = Modifier.touchTarget()) {
                        Text(language.text(if (assignment == null && foodTableAssignmentsOnly)
                            LocalText("Browse tables in $displayName", "تصفح طاولات $displayName") else if (assignment == null)
                            LocalText("Open $displayName configuration and tables", "فتح إعداد $displayName وطاولاتها") else
                            LocalText("Choose a table in $displayName", "اختيار طاولة في $displayName")))
                    }
                }
            }
        }
        is LocalFoodUiBody.Tables -> {
            item("food-floor-definition") { FloorDefinition(body.floor) }
            if (body.tables.isEmpty()) item("food-table-empty") {
                Notice(LocalAppLanguage.current.text(LocalText("No tables on this page.", "لا توجد طاولات في هذه الصفحة.")))
            }
            items(body.tables, key = { "food-table-${it.id.value}" }) { table ->
                val language = LocalAppLanguage.current
                val rawName = language.text(table.names)
                val duplicateName = body.tables.count { language.text(it.names) == rawName } > 1
                val displayName = if (duplicateName) "$rawName (${table.id.value.take(8)})" else rawName
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TableDefinition(table)
                    OutlinedButton(onClick = { onSelectFood(LocalFoodUiQuery.TableDefinition(table.id, assignment)) },
                        enabled = browse && (assignment == null || body.floor.active && table.active), modifier = Modifier.touchTarget()) {
                        Text(language.text(if (assignment == null)
                            LocalText("Open table definition: $displayName", "فتح تعريف الطاولة: $displayName") else
                            LocalText("Review destination table: $displayName", "مراجعة الطاولة الوجهة: $displayName")))
                    }
                }
            }
        }
        is LocalFoodUiBody.Table -> item("food-selected-table") {
            val language = LocalAppLanguage.current
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FloorDefinition(body.floor)
                TableDefinition(body.table)
                if (assignment == null && !foodTableAssignmentsOnly) {
                    val state = body.tableState
                    if (state != null) {
                        Text(
                            language.text(
                                LocalText(
                                    "Occupancy: ${state.occupancy} · Guests: ${state.guestCount} · Table rev ${state.revision.value}",
                                    "الإشغال: ${state.occupancy} · الضيوف: ${state.guestCount} · مراجعة الطاولة ${state.revision.value}",
                                ),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        state.checks.forEach { check ->
                            val lockLabel = if (check.paymentLocked) "PAYMENT_LOCKED" else "UNLOCKED"
                            Text(
                                language.text(
                                    LocalText(
                                        "Check ${check.orderId.value} (${check.currencyCode}, ${check.portionIds.size} portions, $lockLabel)",
                                        "الفاتورة ${check.orderId.value} (${check.currencyCode}، ${check.portionIds.size} عناصر، $lockLabel)",
                                    ),
                                ),
                            )
                            if (check.seats.isNotEmpty()) {
                                Text(
                                    language.text(
                                        LocalText(
                                            "Seats: ${check.seats.joinToString { "#${it.seatNumber} ${it.guestLabel}" }}",
                                            "المقاعد: ${check.seats.joinToString { "#${it.seatNumber} ${it.guestLabel}" }}",
                                        ),
                                    ),
                                )
                            }
                            OutlinedButton(
                                onClick = { onSelectFood(LocalFoodUiQuery.Check(check.orderId)) },
                                enabled = browse,
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(
                                    language.text(
                                        LocalText(
                                            "Open check: ${check.orderId.value.take(8)}",
                                            "فتح الفاتورة: ${check.orderId.value.take(8)}",
                                        ),
                                    ),
                                )
                            }
                        }
                    } else {
                        Text(
                            language.text(
                                LocalText(
                                    "No active floor seating recorded for your account on this table.",
                                    "لا يوجد جلوس نشط مسجل لحسابك على هذه الطاولة.",
                                ),
                            ),
                        )
                    }
                }
                OutlinedButton(onClick = { onSelectFood(LocalFoodUiQuery.FloorTables(body.floor.id, assignment = assignment)) },
                    enabled = browse, modifier = Modifier.touchTarget()) {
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
        Text(language.text(floor.names), style = MaterialTheme.typography.titleLarge)
        Text(language.text(LocalText("Floor ID: ${floor.id.value}", "معرف القاعة: ${floor.id.value}")))
        ConfigurationState(floor.storageRevision.value, floor.layoutOrder, floor.active)
    }
}

@Composable
private fun TableDefinition(table: LocalFoodUiTable) {
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(language.text(table.names), style = MaterialTheme.typography.titleMedium)
        Text(language.text(LocalText("Table ID: ${table.id.value}", "معرف الطاولة: ${table.id.value}")))
        ConfigurationState(table.storageRevision.value, table.layoutOrder, table.active)
    }
}

@Composable
private fun ConfigurationState(revision: Long, order: Int, active: Boolean) {
    val language = LocalAppLanguage.current
    Text(language.text(if (active) LocalText("Enabled configuration", "إعداد مُفعّل")
        else LocalText("Disabled configuration", "إعداد مُعطّل")), style = MaterialTheme.typography.labelLarge)
    Text(language.text(LocalText("Storage revision $revision · layout order $order",
        "مراجعة التخزين $revision · ترتيب المخطط $order")), style = MaterialTheme.typography.bodySmall)
}
