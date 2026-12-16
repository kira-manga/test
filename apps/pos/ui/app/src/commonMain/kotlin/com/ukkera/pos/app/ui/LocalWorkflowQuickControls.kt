package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

internal enum class CatalogPublicationStep {
    NONE,
    PRODUCT_SKU,
    PRICE_POLICY,
    CATALOG_RELEASE,
    FOOD_CONFIG,
    RETURN_RIGHTS,
    SERIAL_REGISTRATION,
    ALL,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCatalogQuickGuideCard(
    selectedStep: CatalogPublicationStep,
    onSelectStep: (CatalogPublicationStep) -> Unit,
    enabled: Boolean,
) {
    val language = LocalAppLanguage.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading(
                language.text(LocalText("Add / Edit Product & Branch Pricing", "إضافة أو تعديل منتج وتسعير الفرع")),
                language.text(LocalText(
                    "Follow the 3 guided steps below to add a product, set its selling price, and activate it for this branch. Company Head approval and signed publications stay enforced at every step.",
                    "اتبع الخطوات الإرشادية الثلاث أدناه لإضافة منتج وتحديد سعر بيعه وتفعيله لهذا الفرع. يظل اعتماد رئيس الشركة والمنشورات الموقّعة مفعّلة في كل خطوة.",
                )),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedStep == CatalogPublicationStep.PRODUCT_SKU,
                    enabled = enabled,
                    onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.PRODUCT_SKU) CatalogPublicationStep.NONE else CatalogPublicationStep.PRODUCT_SKU) },
                    label = { Text(language.text(LocalText("1. Product & Barcode", "1. المنتج والباركود"))) },
                    modifier = Modifier.touchTarget(),
                )
                FilterChip(
                    selected = selectedStep == CatalogPublicationStep.PRICE_POLICY,
                    enabled = enabled,
                    onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.PRICE_POLICY) CatalogPublicationStep.NONE else CatalogPublicationStep.PRICE_POLICY) },
                    label = { Text(language.text(LocalText("2. Selling Price", "2. سعر البيع"))) },
                    modifier = Modifier.touchTarget(),
                )
                FilterChip(
                    selected = selectedStep == CatalogPublicationStep.CATALOG_RELEASE,
                    enabled = enabled,
                    onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.CATALOG_RELEASE) CatalogPublicationStep.NONE else CatalogPublicationStep.CATALOG_RELEASE) },
                    label = { Text(language.text(LocalText("3. Publish to Branch", "3. النشر للفرع"))) },
                    modifier = Modifier.touchTarget(),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedStep == CatalogPublicationStep.FOOD_CONFIG,
                    enabled = enabled,
                    onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.FOOD_CONFIG) CatalogPublicationStep.NONE else CatalogPublicationStep.FOOD_CONFIG) },
                    label = { Text(language.text(LocalText("Food / Kitchen setup", "إعداد الطعام والمطبخ"))) },
                    modifier = Modifier.touchTarget(),
                )
                FilterChip(
                    selected = selectedStep == CatalogPublicationStep.RETURN_RIGHTS,
                    enabled = enabled,
                    onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.RETURN_RIGHTS) CatalogPublicationStep.NONE else CatalogPublicationStep.RETURN_RIGHTS) },
                    label = { Text(language.text(LocalText("Return rights policy", "سياسة حقوق المرتجعات"))) },
                    modifier = Modifier.touchTarget(),
                )
                FilterChip(
                    selected = selectedStep == CatalogPublicationStep.SERIAL_REGISTRATION,
                    enabled = enabled,
                    onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.SERIAL_REGISTRATION) CatalogPublicationStep.NONE else CatalogPublicationStep.SERIAL_REGISTRATION) },
                    label = { Text(language.text(LocalText("Serial registration", "تسجيل الأرقام التسلسلية"))) },
                    modifier = Modifier.touchTarget(),
                )
                FilterChip(
                    selected = selectedStep == CatalogPublicationStep.ALL,
                    enabled = enabled,
                    onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.ALL) CatalogPublicationStep.NONE else CatalogPublicationStep.ALL) },
                    label = { Text(language.text(LocalText("Show all 6 panels", "عرض كل اللوحات الست"))) },
                    modifier = Modifier.touchTarget(),
                )
            }
        }
    }
}

internal enum class OrdersLookupMode {
    MY_OPEN_ORDERS,
    INCOMING_HANDOFF,
    MANAGER_REVIEW,
    REASSIGN_ORDER,
    PAYMENT_CORRECTION,
    GOODS_RECEIPT,
}

internal fun buildOrderModeSelector(mode: OrdersLookupMode, rawId: String): String? {
    if (mode == OrdersLookupMode.MY_OPEN_ORDERS) return ""
    val trimmed = rawId.trim()
    val valid = runCatching { DomainId(trimmed) }.getOrNull() ?: return null
    return when (mode) {
        OrdersLookupMode.MY_OPEN_ORDERS -> ""
        OrdersLookupMode.INCOMING_HANDOFF -> "handoff:${valid.value}"
        OrdersLookupMode.MANAGER_REVIEW -> "manager:${valid.value}"
        OrdersLookupMode.REASSIGN_ORDER -> "reassign:${valid.value}"
        OrdersLookupMode.PAYMENT_CORRECTION -> "payment-correction:${valid.value}"
        OrdersLookupMode.GOODS_RECEIPT -> "customer-receipt:${valid.value}"
    }
}

@Composable
internal fun LocalOrdersQuickControls(
    currentSearch: String,
    enabled: Boolean,
    onApplySelector: (String) -> Unit,
) {
    val language = LocalAppLanguage.current
    val initialMode = when {
        currentSearch.startsWith("handoff:") -> OrdersLookupMode.INCOMING_HANDOFF
        currentSearch.startsWith("manager:") -> OrdersLookupMode.MANAGER_REVIEW
        currentSearch.startsWith("reassign:") -> OrdersLookupMode.REASSIGN_ORDER
        currentSearch.startsWith("payment-correction:") -> OrdersLookupMode.PAYMENT_CORRECTION
        currentSearch.startsWith("customer-receipt:") -> OrdersLookupMode.GOODS_RECEIPT
        else -> OrdersLookupMode.MY_OPEN_ORDERS
    }
    var mode by remember(currentSearch) { mutableStateOf(initialMode) }
    var targetId by remember(currentSearch) {
        mutableStateOf(
            when {
                currentSearch.contains(':') -> currentSearch.substringAfter(':').substringBefore(':')
                else -> ""
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tabs = listOf(
                OrdersLookupMode.MY_OPEN_ORDERS to LocalText("My open orders", "طلباتي المفتوحة"),
                OrdersLookupMode.INCOMING_HANDOFF to LocalText("Incoming handoff", "تسليم وارد"),
                OrdersLookupMode.MANAGER_REVIEW to LocalText("Manager review", "مراجعة المدير"),
                OrdersLookupMode.REASSIGN_ORDER to LocalText("Reassign order", "إعادة إسناد طلب"),
                OrdersLookupMode.PAYMENT_CORRECTION to LocalText("Payment correction", "تصحيح الدفع"),
                OrdersLookupMode.GOODS_RECEIPT to LocalText("Goods receipt", "استلام البضاعة"),
            )
            items(tabs, key = { it.first.name }) { (tab, label) ->
                FilterChip(
                    selected = mode == tab,
                    enabled = enabled,
                    onClick = {
                        mode = tab
                        if (tab == OrdersLookupMode.MY_OPEN_ORDERS) {
                            targetId = ""
                            onApplySelector("")
                        }
                    },
                    label = { Text(language.text(label)) },
                    modifier = Modifier.touchTarget(),
                )
            }
        }
        if (mode != OrdersLookupMode.MY_OPEN_ORDERS) {
            val selector = buildOrderModeSelector(mode, targetId)
            val isSaleMode = mode == OrdersLookupMode.PAYMENT_CORRECTION || mode == OrdersLookupMode.GOODS_RECEIPT
            Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetId,
                        onValueChange = { targetId = it.take(64) },
                        enabled = enabled,
                        singleLine = true,
                        isError = targetId.isNotBlank() && selector == null,
                        label = {
                            Text(language.text(if (isSaleMode) LocalText("Paid sale ID", "معرف البيع المدفوع")
                                else LocalText("Order ID", "معرف الطلب")))
                        },
                        supportingText = {
                            Text(language.text(LocalText(
                                "Paste or tap an order/sale ID below — no command prefix needed.",
                                "الصق أو اختر معرف الطلب أو البيع أدناه — دون الحاجة لكتابة أوامر خاصة.",
                            )))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { selector?.let(onApplySelector) },
                        enabled = enabled && selector != null,
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(language.text(LocalText("Open selected view", "فتح العرض المحدد")))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalOrdersRecordQuickActions(
    record: LocalRecord,
    enabled: Boolean,
    onApplySelector: (String) -> Unit,
) {
    val language = LocalAppLanguage.current
    when (record.reference.kind) {
        LocalRecordKind.ORDER -> {
            FlowRow(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = { onApplySelector("manager:${record.reference.id.value}") },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) { Text(language.text(LocalText("Manager review", "مراجعة المدير"))) }
                OutlinedButton(
                    onClick = { onApplySelector("reassign:${record.reference.id.value}") },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) { Text(language.text(LocalText("Reassign", "إعادة إسناد"))) }
            }
        }
        LocalRecordKind.SALE -> {
            FlowRow(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = { onApplySelector("payment-correction:${record.reference.id.value}") },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) { Text(language.text(LocalText("Payment correction", "تصحيح الدفع"))) }
                OutlinedButton(
                    onClick = { onApplySelector("customer-receipt:${record.reference.id.value}") },
                    enabled = enabled,
                    modifier = Modifier.touchTarget(),
                ) { Text(language.text(LocalText("Goods receipt", "استلام البضاعة"))) }
            }
        }
        else -> Unit
    }
}

internal enum class ReceivingLookupMode {
    ALL_DELIVERIES,
    UNPRICED_ARRIVALS,
    NEW_ARRIVAL,
    FIND_ARRIVAL,
    FIND_SERIAL,
}

internal fun buildReceivingNewArrivalSelector(
    supplierId: String,
    warehouseId: String,
    optionalSkuId: String,
    optionalDocumentsCsv: String,
): String? {
    val sup = runCatching { DomainId(supplierId.trim()) }.getOrNull() ?: return null
    val wh = runCatching { DomainId(warehouseId.trim()) }.getOrNull() ?: return null
    val skuTrimmed = optionalSkuId.trim()
    val sku = if (skuTrimmed.isEmpty()) null else runCatching { DomainId(skuTrimmed) }.getOrNull() ?: return null
    val docs = optionalDocumentsCsv.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    if (docs.size > 2) return null
    val parsedDocs = docs.map { runCatching { DomainId(it) }.getOrNull() ?: return null }
    if (parsedDocs.map { it.value }.distinct().size != parsedDocs.size) return null
    val selector = buildString {
        append("arrival2-new:")
        append(sup.value).append('/').append(wh.value)
        if (sku != null || parsedDocs.isNotEmpty()) {
            append('/').append(sku?.value ?: "-")
            if (parsedDocs.isNotEmpty()) append('/').append(parsedDocs.joinToString(",") { it.value })
        }
    }
    return selector.takeIf { it.length <= 256 }
}

internal fun buildReceivingLookupSelector(mode: ReceivingLookupMode, rawId: String): String? = when (mode) {
    ReceivingLookupMode.ALL_DELIVERIES -> ""
    ReceivingLookupMode.UNPRICED_ARRIVALS -> "arrivals2"
    ReceivingLookupMode.FIND_ARRIVAL -> runCatching { DomainId(rawId.trim()) }.getOrNull()?.let { "arrival2:${it.value}" }
    ReceivingLookupMode.FIND_SERIAL -> runCatching { DomainId(rawId.trim()) }.getOrNull()?.let { "arrival2-serial:${it.value}" }
    ReceivingLookupMode.NEW_ARRIVAL -> null
}

@Composable
internal fun LocalReceivingQuickControls(
    currentSearch: String,
    enabled: Boolean,
    onApplySelector: (String) -> Unit,
) {
    val language = LocalAppLanguage.current
    var mode by remember(currentSearch) {
        mutableStateOf(
            when {
                currentSearch == "arrivals2" -> ReceivingLookupMode.UNPRICED_ARRIVALS
                currentSearch.startsWith("arrival2-new:") -> ReceivingLookupMode.NEW_ARRIVAL
                currentSearch.startsWith("arrival2-serial:") -> ReceivingLookupMode.FIND_SERIAL
                currentSearch.startsWith("arrival2:") -> ReceivingLookupMode.FIND_ARRIVAL
                else -> ReceivingLookupMode.ALL_DELIVERIES
            },
        )
    }
    var supplierId by remember { mutableStateOf("") }
    var warehouseId by remember { mutableStateOf("") }
    var skuId by remember { mutableStateOf("") }
    var docsCsv by remember { mutableStateOf("") }
    var lookupId by remember(currentSearch) {
        mutableStateOf(
            when {
                currentSearch.startsWith("arrival2-serial:") -> currentSearch.removePrefix("arrival2-serial:")
                currentSearch.startsWith("arrival2:") -> currentSearch.removePrefix("arrival2:")
                else -> ""
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tabs = listOf(
                ReceivingLookupMode.ALL_DELIVERIES to LocalText("All deliveries", "كل الاستلامات"),
                ReceivingLookupMode.UNPRICED_ARRIVALS to LocalText("Unpriced arrivals", "وصول غير مسعّر"),
                ReceivingLookupMode.NEW_ARRIVAL to LocalText("New arrival", "تسجيل وصول جديد"),
                ReceivingLookupMode.FIND_ARRIVAL to LocalText("Find arrival", "بحث عن وصول"),
                ReceivingLookupMode.FIND_SERIAL to LocalText("Find serial", "بحث عن رقم تسلسلي"),
            )
            items(tabs, key = { it.first.name }) { (tab, label) ->
                FilterChip(
                    selected = mode == tab,
                    enabled = enabled,
                    onClick = {
                        mode = tab
                        if (tab == ReceivingLookupMode.ALL_DELIVERIES) onApplySelector("")
                        else if (tab == ReceivingLookupMode.UNPRICED_ARRIVALS) onApplySelector("arrivals2")
                    },
                    label = { Text(language.text(label)) },
                    modifier = Modifier.touchTarget(),
                )
            }
        }
        if (mode == ReceivingLookupMode.NEW_ARRIVAL) {
            val built = buildReceivingNewArrivalSelector(supplierId, warehouseId, skuId, docsCsv)
            val supplierInvalid = supplierId.isNotBlank() && runCatching { DomainId(supplierId.trim()) }.isFailure
            val warehouseInvalid = warehouseId.isNotBlank() && runCatching { DomainId(warehouseId.trim()) }.isFailure
            val skuInvalid = skuId.isNotBlank() && runCatching { DomainId(skuId.trim()) }.isFailure
            val rawDocs = docsCsv.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
            val docsInvalid = rawDocs.size > 2 ||
                rawDocs.any { runCatching { DomainId(it) }.isFailure } ||
                rawDocs.map { runCatching { DomainId(it).value }.getOrNull() }.distinct().size != rawDocs.size
            Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(language.text(LocalText("Prepare unpriced supplier arrival", "تجهيز وصول مورد غير مسعّر")), style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(supplierId, { supplierId = it.take(64) }, enabled = enabled, singleLine = true, isError = supplierInvalid,
                        label = { Text(language.text(LocalText("Supplier ID (required)", "معرف المورد (مطلوب)"))) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(warehouseId, { warehouseId = it.take(64) }, enabled = enabled, singleLine = true, isError = warehouseInvalid,
                        label = { Text(language.text(LocalText("Warehouse ID (required)", "معرف المخزن (مطلوب)"))) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(skuId, { skuId = it.take(64) }, enabled = enabled, singleLine = true, isError = skuInvalid,
                        label = { Text(language.text(LocalText("Item / SKU ID (optional)", "معرف الصنف (اختياري)"))) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(docsCsv, { docsCsv = it.take(128) }, enabled = enabled, singleLine = true, isError = docsInvalid,
                        label = { Text(language.text(LocalText("Up to 2 unique supplier document IDs, comma-separated (optional)", "حتى معرفَين فريدين لمستندات المورد مفصولين بفواصل (اختياري)"))) }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = { built?.let(onApplySelector) },
                        enabled = enabled && built != null,
                        modifier = Modifier.touchTarget(),
                    ) { Text(language.text(LocalText("Open arrival form", "فتح نموذج الوصول"))) }
                }
            }
        } else if (mode == ReceivingLookupMode.FIND_ARRIVAL || mode == ReceivingLookupMode.FIND_SERIAL) {
            val built = buildReceivingLookupSelector(mode, lookupId)
            Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lookupId,
                        onValueChange = { lookupId = it.take(64) },
                        enabled = enabled,
                        singleLine = true,
                        isError = lookupId.isNotBlank() && built == null,
                        label = {
                            Text(language.text(if (mode == ReceivingLookupMode.FIND_ARRIVAL) LocalText("Arrival ID", "معرف الوصول")
                                else LocalText("Serial registration ID", "معرف الرقم التسلسلي")))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { built?.let(onApplySelector) },
                        enabled = enabled && built != null,
                        modifier = Modifier.touchTarget(),
                    ) { Text(language.text(LocalText("Find", "بحث"))) }
                }
            }
        }
    }
}

internal enum class InventoryLookupMode { BROWSE, FIND_SKU, FIND_TRANSFER }

internal fun buildInventoryLookupSelector(mode: InventoryLookupMode, rawId: String): String? = when (mode) {
    InventoryLookupMode.BROWSE -> ""
    InventoryLookupMode.FIND_SKU -> runCatching { DomainId(rawId.trim()) }.getOrNull()?.let { "sku:${it.value}" }
    InventoryLookupMode.FIND_TRANSFER -> runCatching { DomainId(rawId.trim()) }.getOrNull()?.let { "transfer:${it.value}" }
}

@Composable
internal fun LocalInventoryQuickControls(
    currentSearch: String,
    enabled: Boolean,
    onApplySelector: (String) -> Unit,
) {
    val language = LocalAppLanguage.current
    var mode by remember(currentSearch) {
        mutableStateOf(
            when {
                currentSearch.startsWith("sku:") -> InventoryLookupMode.FIND_SKU
                currentSearch.startsWith("transfer:") -> InventoryLookupMode.FIND_TRANSFER
                else -> InventoryLookupMode.BROWSE
            },
        )
    }
    var lookupId by remember(currentSearch) {
        mutableStateOf(if (currentSearch.contains(':')) currentSearch.substringAfter(':') else "")
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tabs = listOf(
                InventoryLookupMode.BROWSE to LocalText("Browse stock", "تصفح المخزون"),
                InventoryLookupMode.FIND_SKU to LocalText("Find item by ID", "بحث عن صنف"),
                InventoryLookupMode.FIND_TRANSFER to LocalText("Find stock transfer", "بحث عن نقل مخزون"),
            )
            items(tabs, key = { it.first.name }) { (tab, label) ->
                FilterChip(
                    selected = mode == tab,
                    enabled = enabled,
                    onClick = {
                        mode = tab
                        if (tab == InventoryLookupMode.BROWSE) {
                            lookupId = ""
                            onApplySelector("")
                        }
                    },
                    label = { Text(language.text(label)) },
                    modifier = Modifier.touchTarget(),
                )
            }
        }
        if (mode != InventoryLookupMode.BROWSE) {
            val built = buildInventoryLookupSelector(mode, lookupId)
            Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Outline)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lookupId,
                        onValueChange = { lookupId = it.take(64) },
                        enabled = enabled,
                        singleLine = true,
                        isError = lookupId.isNotBlank() && built == null,
                        label = {
                            Text(language.text(if (mode == InventoryLookupMode.FIND_SKU) LocalText("SKU ID", "معرف الصنف")
                                else LocalText("Transfer ID", "معرف النقل")))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { built?.let(onApplySelector) },
                        enabled = enabled && built != null,
                        modifier = Modifier.touchTarget(),
                    ) { Text(language.text(LocalText("Look up", "بحث"))) }
                }
            }
        }
    }
}

internal enum class ReportPeriodPreset { ALL_TIME, TODAY_UTC, LAST_7_DAYS, LAST_30_DAYS }

/** Computes exact half-open UTC [from, through) day boundaries from a supplied clock instant. */
internal fun buildReportPeriodPresetBounds(
    preset: ReportPeriodPreset,
    now: UtcInstant = UtcInstant(Clock.System.now()),
): Pair<UtcInstant?, UtcInstant?> {
    if (preset == ReportPeriodPreset.ALL_TIME) return null to null
    val dayPrefix = now.canonicalString().substring(0, 10) // YYYY-MM-DD
    val startOfToday = UtcInstant.parseCanonical("${dayPrefix}T00:00:00Z")
    val startOfTomorrow = UtcInstant(startOfToday.value + 1.days)
    return when (preset) {
        ReportPeriodPreset.ALL_TIME -> null to null
        ReportPeriodPreset.TODAY_UTC -> startOfToday to startOfTomorrow
        ReportPeriodPreset.LAST_7_DAYS -> UtcInstant(startOfToday.value - 6.days) to startOfTomorrow
        ReportPeriodPreset.LAST_30_DAYS -> UtcInstant(startOfToday.value - 29.days) to startOfTomorrow
    }
}
