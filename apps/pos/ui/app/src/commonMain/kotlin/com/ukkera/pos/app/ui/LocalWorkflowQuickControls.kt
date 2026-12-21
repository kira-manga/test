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
import com.ukkera.pos.app.resources.*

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
                title = posText(Res.string.pos_workflow_product_branch_pricing_en, Res.string.pos_workflow_product_branch_pricing_ar),
                subtitle = posText(Res.string.pos_workflow_create_a_product_set_its_selling_pri_en, Res.string.pos_workflow_create_a_product_set_its_selling_pri_ar),
                modifier = Modifier.weight(1f),
            )
            PosPrimaryButton(
                text = posText(Res.string.pos_workflow_add_product_en, Res.string.pos_workflow_add_product_ar),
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
                Triple(CatalogPublicationStep.PRODUCT_SKU, 0, posLocalText(Res.string.pos_workflow_product_barcode_en, Res.string.pos_workflow_product_barcode_ar)),
                Triple(CatalogPublicationStep.PRICE_POLICY, 1, posLocalText(Res.string.pos_workflow_selling_price_en, Res.string.pos_workflow_selling_price_ar)),
                Triple(CatalogPublicationStep.CATALOG_RELEASE, 2, posLocalText(Res.string.pos_workflow_publish_to_branch_en, Res.string.pos_workflow_publish_to_branch_ar)),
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
                label = posText(Res.string.pos_workflow_more_catalog_tools_en, Res.string.pos_workflow_more_catalog_tools_ar),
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
                        label = posText(Res.string.pos_workflow_food_kitchen_setup_en, Res.string.pos_workflow_food_kitchen_setup_ar),
                    )
                    PosChip(
                        selected = selectedStep == CatalogPublicationStep.RETURN_RIGHTS,
                        enabled = enabled,
                        onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.RETURN_RIGHTS) CatalogPublicationStep.NONE else CatalogPublicationStep.RETURN_RIGHTS) },
                        label = posText(Res.string.pos_workflow_return_rights_policy_en, Res.string.pos_workflow_return_rights_policy_ar),
                    )
                    PosChip(
                        selected = selectedStep == CatalogPublicationStep.SERIAL_REGISTRATION,
                        enabled = enabled,
                        onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.SERIAL_REGISTRATION) CatalogPublicationStep.NONE else CatalogPublicationStep.SERIAL_REGISTRATION) },
                        label = posText(Res.string.pos_workflow_serial_registration_en, Res.string.pos_workflow_serial_registration_ar),
                    )
                    PosChip(
                        selected = selectedStep == CatalogPublicationStep.ALL,
                        enabled = enabled,
                        onClick = { onSelectStep(if (selectedStep == CatalogPublicationStep.ALL) CatalogPublicationStep.NONE else CatalogPublicationStep.ALL) },
                        label = posText(Res.string.pos_workflow_show_all_6_panels_en, Res.string.pos_workflow_show_all_6_panels_ar),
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
                OrdersLookupMode.MY_OPEN_ORDERS to posLocalText(Res.string.pos_workflow_my_open_orders_en, Res.string.pos_workflow_my_open_orders_ar),
                OrdersLookupMode.INCOMING_HANDOFF to posLocalText(Res.string.pos_workflow_incoming_handoff_en, Res.string.pos_workflow_incoming_handoff_ar),
                OrdersLookupMode.MANAGER_REVIEW to posLocalText(Res.string.pos_workflow_manager_review_en, Res.string.pos_workflow_manager_review_ar),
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
                label = posText(Res.string.pos_workflow_more_order_tools_en, Res.string.pos_workflow_more_order_tools_ar),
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
                    OrdersLookupMode.REASSIGN_ORDER to posLocalText(Res.string.pos_workflow_reassign_order_en, Res.string.pos_workflow_reassign_order_ar),
                    OrdersLookupMode.PAYMENT_CORRECTION to posLocalText(Res.string.pos_workflow_payment_correction_en, Res.string.pos_workflow_payment_correction_ar),
                    OrdersLookupMode.GOODS_RECEIPT to posLocalText(Res.string.pos_workflow_goods_receipt_en, Res.string.pos_workflow_goods_receipt_ar),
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
                        Text(language.text(if (isSaleMode) posLocalText(Res.string.pos_workflow_paid_sale_id_en, Res.string.pos_workflow_paid_sale_id_ar)
                            else posLocalText(Res.string.pos_workflow_order_id_en, Res.string.pos_workflow_order_id_ar)))
                    },
                    supportingText = {
                        Text(posText(Res.string.pos_workflow_paste_or_tap_an_order_sale_id_below_en, Res.string.pos_workflow_paste_or_tap_an_order_sale_id_below_ar))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_open_selected_view_en, Res.string.pos_workflow_open_selected_view_ar),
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
                ) { Text(posText(Res.string.pos_workflow_manager_review_en, Res.string.pos_workflow_manager_review_ar)) }
                OutlinedButton(
                    onClick = { onApplySelector("reassign:${record.reference.id.value}") },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_reassign_en, Res.string.pos_workflow_reassign_ar)) }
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
                ) { Text(posText(Res.string.pos_workflow_payment_correction_en, Res.string.pos_workflow_payment_correction_ar)) }
                OutlinedButton(
                    onClick = { onApplySelector("customer-receipt:${record.reference.id.value}") },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_goods_receipt_en, Res.string.pos_workflow_goods_receipt_ar)) }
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
                text = posText(Res.string.pos_workflow_receive_delivery_en, Res.string.pos_workflow_receive_delivery_ar),
                onClick = {
                    mode = if (mode == ReceivingLookupMode.NEW_ARRIVAL) ReceivingLookupMode.ALL_DELIVERIES
                        else ReceivingLookupMode.NEW_ARRIVAL
                },
                enabled = enabled,
                glyph = Glyph.PLUS,
            )
            val tabs = listOf(
                ReceivingLookupMode.ALL_DELIVERIES to posLocalText(Res.string.pos_workflow_all_deliveries_en, Res.string.pos_workflow_all_deliveries_ar),
                ReceivingLookupMode.UNPRICED_ARRIVALS to posLocalText(Res.string.pos_workflow_unpriced_arrivals_en, Res.string.pos_workflow_unpriced_arrivals_ar),
                ReceivingLookupMode.FIND_ARRIVAL to posLocalText(Res.string.pos_workflow_find_arrival_en, Res.string.pos_workflow_find_arrival_ar),
                ReceivingLookupMode.FIND_SERIAL to posLocalText(Res.string.pos_workflow_find_serial_en, Res.string.pos_workflow_find_serial_ar),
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
                Text(posText(Res.string.pos_workflow_prepare_unpriced_supplier_arrival_en, Res.string.pos_workflow_prepare_unpriced_supplier_arrival_ar), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                OutlinedTextField(supplierId, { supplierId = it.take(64) }, enabled = enabled, singleLine = true, isError = supplierInvalid,
                    label = { Text(posText(Res.string.pos_workflow_supplier_id_required_en, Res.string.pos_workflow_supplier_id_required_ar)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(warehouseId, { warehouseId = it.take(64) }, enabled = enabled, singleLine = true, isError = warehouseInvalid,
                    label = { Text(posText(Res.string.pos_workflow_warehouse_id_required_en, Res.string.pos_workflow_warehouse_id_required_ar)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(skuId, { skuId = it.take(64) }, enabled = enabled, singleLine = true, isError = skuInvalid,
                    label = { Text(posText(Res.string.pos_workflow_item_sku_id_optional_en, Res.string.pos_workflow_item_sku_id_optional_ar)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(docsCsv, { docsCsv = it.take(128) }, enabled = enabled, singleLine = true, isError = docsInvalid,
                    label = { Text(posText(Res.string.pos_workflow_up_to_2_unique_supplier_document_ids_en, Res.string.pos_workflow_up_to_2_unique_supplier_document_ids_ar)) }, modifier = Modifier.fillMaxWidth())
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_open_arrival_form_en, Res.string.pos_workflow_open_arrival_form_ar),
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
                        Text(language.text(if (mode == ReceivingLookupMode.FIND_ARRIVAL) posLocalText(Res.string.pos_workflow_arrival_id_en, Res.string.pos_workflow_arrival_id_ar)
                            else posLocalText(Res.string.pos_workflow_serial_registration_id_en, Res.string.pos_workflow_serial_registration_id_ar)))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_find_en, Res.string.pos_workflow_find_ar),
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
                        LocalInventorySection.QUANTITIES -> posLocalText(Res.string.pos_workflow_quantities_en, Res.string.pos_workflow_quantities_ar)
                        LocalInventorySection.COSTS -> posLocalText(Res.string.pos_workflow_costs_en, Res.string.pos_workflow_costs_ar)
                        LocalInventorySection.SETUP -> posLocalText(Res.string.pos_workflow_setup_en, Res.string.pos_workflow_setup_ar)
                        LocalInventorySection.OPENING -> posLocalText(Res.string.pos_workflow_opening_count_en, Res.string.pos_workflow_opening_count_ar)
                    }),
                )
            }
            if (supportsLookup) {
                listOf(
                    InventoryLookupMode.FIND_SKU to posLocalText(Res.string.pos_workflow_find_item_by_id_en, Res.string.pos_workflow_find_item_by_id_ar),
                    InventoryLookupMode.FIND_TRANSFER to posLocalText(Res.string.pos_workflow_find_transfer_en, Res.string.pos_workflow_find_transfer_ar),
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
                posText(Res.string.pos_workflow_viewing_inventory_costs_requires_act_en, Res.string.pos_workflow_viewing_inventory_costs_requires_act_ar),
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
                        Text(language.text(if (mode == InventoryLookupMode.FIND_SKU) posLocalText(Res.string.pos_workflow_sku_id_en, Res.string.pos_workflow_sku_id_ar)
                            else posLocalText(Res.string.pos_workflow_transfer_id_en, Res.string.pos_workflow_transfer_id_ar)))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_look_up_en, Res.string.pos_workflow_look_up_ar),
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
