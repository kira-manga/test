package com.ukkera.pos.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalInventorySection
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
    val extraSteps = setOf(
        CatalogPublicationStep.FOOD_CONFIG,
        CatalogPublicationStep.RETURN_RIGHTS,
        CatalogPublicationStep.SERIAL_REGISTRATION,
        CatalogPublicationStep.ALL,
    )
    var showMoreTools by remember(selectedStep) { mutableStateOf(selectedStep in extraSteps) }
    val activeCoreIndex = when (selectedStep) {
        CatalogPublicationStep.PRODUCT_SKU -> 0
        CatalogPublicationStep.PRICE_POLICY -> 1
        CatalogPublicationStep.CATALOG_RELEASE -> 2
        else -> -1
    }
    PosCard(padding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = language.text(LocalText("Product & Branch Pricing", "المنتجات وتسعير الفرع")),
                subtitle = language.text(LocalText(
                    "Create a product, set its selling price, and publish it to this branch.",
                    "أضف منتجًا وحدد سعر بيعه وانشره لهذا الفرع.",
                )),
                modifier = Modifier.weight(1f),
            )
            PosPrimaryButton(
                text = language.text(LocalText("Add product", "إضافة منتج")),
                onClick = { onSelectStep(CatalogPublicationStep.PRODUCT_SKU) },
                enabled = enabled,
                glyph = Glyph.PLUS,
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val coreSteps = listOf(
                Triple(CatalogPublicationStep.PRODUCT_SKU, 0, LocalText("Product & Barcode", "المنتج والباركود")),
                Triple(CatalogPublicationStep.PRICE_POLICY, 1, LocalText("Selling Price", "سعر البيع")),
                Triple(CatalogPublicationStep.CATALOG_RELEASE, 2, LocalText("Publish to Branch", "النشر للفرع")),
            )
            coreSteps.forEach { (step, index, label) ->
                val selected = selectedStep == step
                val completed = activeCoreIndex > index
                Surface(
                    onClick = { onSelectStep(if (selected) CatalogPublicationStep.NONE else step) },
                    enabled = enabled,
                    color = when {
                        selected -> Color(0xFFECFDF5)
                        completed -> SurfaceSubtle
                        else -> SurfaceWhite
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = when {
                            selected -> PrimaryEmerald
                            completed -> Color(0xFFA7F3D0)
                            else -> Outline
                        },
                    ),
                    modifier = Modifier.touchTarget(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .background(
                                    color = when {
                                        selected || completed -> PrimaryEmerald
                                        else -> SurfaceSubtle
                                    },
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (completed) {
                                PosIcon(Glyph.CHECK, tint = Color.White, modifier = Modifier.size(14.dp))
                            } else {
                                Text(
                                    language.digits((index + 1).toString()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) Color.White else Muted,
                                )
                            }
                        }
                        Text(
                            language.text(label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) OnMint else if (completed) TextPrimary else Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            PosChip(
                selected = showMoreTools || selectedStep in extraSteps,
                enabled = enabled,
                onClick = { showMoreTools = !showMoreTools },
                label = language.text(LocalText("More catalog tools", "أدوات كتالوج إضافية")),
                leadingGlyph = if (showMoreTools) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
            )
        }
        AnimatedVisibility(visible = showMoreTools) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider(color = Outline)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PosChip(
                        selected = selectedStep == CatalogPublicationStep.FOOD_CONFIG,
                        enabled = enabled,
                        onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.FOOD_CONFIG) CatalogPublicationStep.NONE else CatalogPublicationStep.FOOD_CONFIG) },
                        label = language.text(LocalText("Food / Kitchen setup", "إعداد الطعام والمطبخ")),
                    )
                    PosChip(
                        selected = selectedStep == CatalogPublicationStep.RETURN_RIGHTS,
                        enabled = enabled,
                        onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.RETURN_RIGHTS) CatalogPublicationStep.NONE else CatalogPublicationStep.RETURN_RIGHTS) },
                        label = language.text(LocalText("Return rights policy", "سياسة حقوق المرتجعات")),
                    )
                    PosChip(
                        selected = selectedStep == CatalogPublicationStep.SERIAL_REGISTRATION,
                        enabled = enabled,
                        onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.SERIAL_REGISTRATION) CatalogPublicationStep.NONE else CatalogPublicationStep.SERIAL_REGISTRATION) },
                        label = language.text(LocalText("Serial registration", "تسجيل الأرقام التسلسلية")),
                    )
                    PosChip(
                        selected = selectedStep == CatalogPublicationStep.ALL,
                        enabled = enabled,
                        onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.ALL) CatalogPublicationStep.NONE else CatalogPublicationStep.ALL) },
                        label = language.text(LocalText("Show all 6 panels", "عرض كل اللوحات الست")),
                    )
                }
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

@OptIn(ExperimentalLayoutApi::class)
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

    val secondaryModes = setOf(
        OrdersLookupMode.REASSIGN_ORDER,
        OrdersLookupMode.PAYMENT_CORRECTION,
        OrdersLookupMode.GOODS_RECEIPT,
    )
    var showMoreOrderTools by remember(initialMode) { mutableStateOf(initialMode in secondaryModes) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val primaryTabs = listOf(
                OrdersLookupMode.MY_OPEN_ORDERS to LocalText("My open orders", "طلباتي المفتوحة"),
                OrdersLookupMode.INCOMING_HANDOFF to LocalText("Incoming handoff", "تسليم وارد"),
                OrdersLookupMode.MANAGER_REVIEW to LocalText("Manager review", "مراجعة المدير"),
            )
            primaryTabs.forEach { (tab, label) ->
                PosChip(
                    selected = mode == tab,
                    enabled = enabled,
                    onClick = {
                        mode = tab
                        if (tab == OrdersLookupMode.MY_OPEN_ORDERS) {
                            targetId = ""
                            onApplySelector("")
                        }
                    },
                    label = language.text(label),
                )
            }
            PosChip(
                selected = showMoreOrderTools || mode in secondaryModes,
                enabled = enabled,
                onClick = { showMoreOrderTools = !showMoreOrderTools },
                label = language.text(LocalText("More order tools", "أدوات طلبات أخرى")),
                leadingGlyph = if (showMoreOrderTools) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
            )
        }
        if (showMoreOrderTools) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val secondaryTabs = listOf(
                    OrdersLookupMode.REASSIGN_ORDER to LocalText("Reassign order", "إعادة إسناد طلب"),
                    OrdersLookupMode.PAYMENT_CORRECTION to LocalText("Payment correction", "تصحيح الدفع"),
                    OrdersLookupMode.GOODS_RECEIPT to LocalText("Goods receipt", "استلام البضاعة"),
                )
                secondaryTabs.forEach { (tab, label) ->
                    PosChip(
                        selected = mode == tab,
                        enabled = enabled,
                        onClick = { mode = tab },
                        label = language.text(label),
                    )
                }
            }
        }
        if (mode != OrdersLookupMode.MY_OPEN_ORDERS) {
            val selector = buildOrderModeSelector(mode, targetId)
            val isSaleMode = mode == OrdersLookupMode.PAYMENT_CORRECTION || mode == OrdersLookupMode.GOODS_RECEIPT
            PosCard(padding = PaddingValues(14.dp)) {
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
                PosPrimaryButton(
                    text = language.text(LocalText("Open selected view", "فتح العرض المحدد")),
                    onClick = { selector?.let(onApplySelector) },
                    enabled = enabled && selector != null,
                )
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
    saleTrailingAction: (@Composable () -> Unit)? = null,
) {
    val language = LocalAppLanguage.current
    when (record.reference.kind) {
        LocalRecordKind.ORDER -> {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = { onApplySelector("manager:${record.reference.id.value}") },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(language.text(LocalText("Manager review", "مراجعة المدير"))) }
                OutlinedButton(
                    onClick = { onApplySelector("reassign:${record.reference.id.value}") },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(language.text(LocalText("Reassign", "إعادة إسناد"))) }
            }
        }
        LocalRecordKind.SALE -> {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = { onApplySelector("payment-correction:${record.reference.id.value}") },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(language.text(LocalText("Payment correction", "تصحيح الدفع"))) }
                OutlinedButton(
                    onClick = { onApplySelector("customer-receipt:${record.reference.id.value}") },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(language.text(LocalText("Goods receipt", "استلام البضاعة"))) }
                saleTrailingAction?.invoke()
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

@OptIn(ExperimentalLayoutApi::class)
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

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PosPrimaryButton(
                text = language.text(LocalText("Receive delivery", "استلام شحنة")),
                onClick = {
                    mode = if (mode == ReceivingLookupMode.NEW_ARRIVAL) ReceivingLookupMode.ALL_DELIVERIES
                        else ReceivingLookupMode.NEW_ARRIVAL
                },
                enabled = enabled,
                glyph = Glyph.PLUS,
            )
            val tabs = listOf(
                ReceivingLookupMode.ALL_DELIVERIES to LocalText("All deliveries", "كل الاستلامات"),
                ReceivingLookupMode.UNPRICED_ARRIVALS to LocalText("Unpriced arrivals", "وصول غير مسعّر"),
                ReceivingLookupMode.FIND_ARRIVAL to LocalText("Find arrival", "بحث عن وصول"),
                ReceivingLookupMode.FIND_SERIAL to LocalText("Find serial", "بحث عن رقم تسلسلي"),
            )
            tabs.forEach { (tab, label) ->
                PosChip(
                    selected = mode == tab,
                    enabled = enabled,
                    onClick = {
                        mode = tab
                        if (tab == ReceivingLookupMode.ALL_DELIVERIES) onApplySelector("")
                        else if (tab == ReceivingLookupMode.UNPRICED_ARRIVALS) onApplySelector("arrivals2")
                    },
                    label = language.text(label),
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
            PosCard(padding = PaddingValues(14.dp)) {
                Text(language.text(LocalText("Prepare unpriced supplier arrival", "تجهيز وصول مورد غير مسعّر")), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                OutlinedTextField(supplierId, { supplierId = it.take(64) }, enabled = enabled, singleLine = true, isError = supplierInvalid,
                    label = { Text(language.text(LocalText("Supplier ID (required)", "معرف المورد (مطلوب)"))) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(warehouseId, { warehouseId = it.take(64) }, enabled = enabled, singleLine = true, isError = warehouseInvalid,
                    label = { Text(language.text(LocalText("Warehouse ID (required)", "معرف المخزن (مطلوب)"))) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(skuId, { skuId = it.take(64) }, enabled = enabled, singleLine = true, isError = skuInvalid,
                    label = { Text(language.text(LocalText("Item / SKU ID (optional)", "معرف الصنف (اختياري)"))) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(docsCsv, { docsCsv = it.take(128) }, enabled = enabled, singleLine = true, isError = docsInvalid,
                    label = { Text(language.text(LocalText("Up to 2 unique supplier document IDs, comma-separated (optional)", "حتى معرفَين فريدين لمستندات المورد مفصولين بفواصل (اختياري)"))) }, modifier = Modifier.fillMaxWidth())
                PosPrimaryButton(
                    text = language.text(LocalText("Open arrival form", "فتح نموذج الوصول")),
                    onClick = { built?.let(onApplySelector) },
                    enabled = enabled && built != null,
                )
            }
        } else if (mode == ReceivingLookupMode.FIND_ARRIVAL || mode == ReceivingLookupMode.FIND_SERIAL) {
            val built = buildReceivingLookupSelector(mode, lookupId)
            PosCard(padding = PaddingValues(14.dp)) {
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
                PosPrimaryButton(
                    text = language.text(LocalText("Find", "بحث")),
                    onClick = { built?.let(onApplySelector) },
                    enabled = enabled && built != null,
                    glyph = Glyph.SEARCH,
                )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalInventoryQuickControls(
    section: LocalInventorySection,
    stockTransfersOnly: Boolean,
    currentSearch: String,
    enabled: Boolean,
    onSelectSection: (LocalInventorySection) -> Unit,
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
    val sections = if (stockTransfersOnly) {
        listOf(LocalInventorySection.QUANTITIES, LocalInventorySection.COSTS)
    } else {
        LocalInventorySection.entries
    }
    val supportsLookup = section in setOf(LocalInventorySection.QUANTITIES, LocalInventorySection.COSTS)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            sections.forEach { target ->
                val isSelected = section == target && (!supportsLookup || mode == InventoryLookupMode.BROWSE)
                PosChip(
                    selected = isSelected,
                    enabled = enabled,
                    onClick = {
                        mode = InventoryLookupMode.BROWSE
                        lookupId = ""
                        onSelectSection(target)
                        if (currentSearch.startsWith("sku:") || currentSearch.startsWith("transfer:")) {
                            onApplySelector("")
                        }
                    },
                    label = language.text(when (target) {
                        LocalInventorySection.QUANTITIES -> LocalText("Quantities", "الكميات")
                        LocalInventorySection.COSTS -> LocalText("Costs", "التكاليف")
                        LocalInventorySection.SETUP -> LocalText("Setup", "الإعداد")
                        LocalInventorySection.OPENING -> LocalText("Opening count", "الجرد الافتتاحي")
                    }),
                )
            }
            if (supportsLookup) {
                listOf(
                    InventoryLookupMode.FIND_SKU to LocalText("Find item by ID", "بحث عن صنف"),
                    InventoryLookupMode.FIND_TRANSFER to LocalText("Find transfer", "بحث عن نقل"),
                ).forEach { (tab, label) ->
                    PosChip(
                        selected = mode == tab,
                        enabled = enabled,
                        onClick = {
                            if (mode == tab) {
                                mode = InventoryLookupMode.BROWSE
                                lookupId = ""
                                onApplySelector("")
                            } else {
                                mode = tab
                            }
                        },
                        label = language.text(label),
                        leadingGlyph = Glyph.SEARCH,
                    )
                }
            }
        }
        if (section == LocalInventorySection.COSTS) {
            Text(
                language.text(LocalText(
                    "Viewing inventory costs requires active cost permission.",
                    "يتطلب عرض تكاليف المخزون صلاحية تكلفة سارية.",
                )),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
        }
        if (supportsLookup && mode != InventoryLookupMode.BROWSE) {
            val built = buildInventoryLookupSelector(mode, lookupId)
            PosCard(padding = PaddingValues(14.dp)) {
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
                PosPrimaryButton(
                    text = language.text(LocalText("Look up", "بحث")),
                    onClick = { built?.let(onApplySelector) },
                    enabled = enabled && built != null,
                    glyph = Glyph.SEARCH,
                )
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
