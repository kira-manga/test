package com.ukkera.pos.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalReferenceChoice
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CancellationException

internal enum class CatalogPublicationStep {
    NONE,
    QUICK_ADD,
    PRODUCT_SKU,
    PRICE_POLICY,
    CATALOG_RELEASE,
    FOOD_CONFIG,
    RETURN_RIGHTS,
    SERIAL_REGISTRATION,
}

@Immutable
internal data class CatalogAvailableSections(
    val canAuthorCatalog: Boolean = true,
    val showDetailedForm: Boolean = true,
    val showPricePolicy: Boolean = false,
    val showFoodConfig: Boolean = false,
    val showReturnRights: Boolean = false,
    val showCatalogRelease: Boolean = false,
    val showSerialRegistration: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCatalogQuickGuideCard(
    onOpen: (CatalogPublicationStep) -> Unit,
    enabled: Boolean,
    canAuthorCatalog: Boolean = true,
    available: CatalogAvailableSections = CatalogAvailableSections(canAuthorCatalog = canAuthorCatalog),
) {
    var showMoreTools by remember { mutableStateOf(false) }
    PosCard(padding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = posText(Res.string.pos_workflow_catalog_header_title_en, Res.string.pos_workflow_catalog_header_title_ar),
                subtitle = posText(Res.string.pos_workflow_catalog_header_subtitle_en, Res.string.pos_workflow_catalog_header_subtitle_ar),
                modifier = Modifier.weight(1f),
            )
            if (canAuthorCatalog) PosPrimaryButton(
                text = posText(Res.string.pos_workflow_add_product_en, Res.string.pos_workflow_add_product_ar),
                onClick = { onOpen(CatalogPublicationStep.QUICK_ADD) },
                enabled = enabled,
                glyph = Glyph.PLUS,
            )
        }
        if (!canAuthorCatalog) {
            Notice(
                posText(
                    Res.string.pos_workflow_catalog_counter_readonly_notice_en,
                    Res.string.pos_workflow_catalog_counter_readonly_notice_ar,
                ),
                info = true,
            )
            return@PosCard
        }
        val everydayTools = listOf(
            Triple(CatalogPublicationStep.PRODUCT_SKU, available.showDetailedForm,
                posText(Res.string.pos_workflow_quick_add_full_form_en, Res.string.pos_workflow_quick_add_full_form_ar)),
            Triple(CatalogPublicationStep.FOOD_CONFIG, available.showFoodConfig,
                posText(Res.string.pos_workflow_food_kitchen_setup_en, Res.string.pos_workflow_food_kitchen_setup_ar)),
        ).filter { it.second }
        val complianceTools = listOf(
            Triple(CatalogPublicationStep.CATALOG_RELEASE, available.showCatalogRelease,
                posText(Res.string.pos_workflow_quick_add_catalog_release_en, Res.string.pos_workflow_quick_add_catalog_release_ar)),
            Triple(CatalogPublicationStep.PRICE_POLICY, available.showPricePolicy,
                posText(Res.string.pos_workflow_quick_add_price_policy_en, Res.string.pos_workflow_quick_add_price_policy_ar)),
            Triple(CatalogPublicationStep.RETURN_RIGHTS, available.showReturnRights,
                posText(Res.string.pos_workflow_return_rights_policy_en, Res.string.pos_workflow_return_rights_policy_ar)),
            Triple(CatalogPublicationStep.SERIAL_REGISTRATION, available.showSerialRegistration,
                posText(Res.string.pos_workflow_serial_registration_en, Res.string.pos_workflow_serial_registration_ar)),
        ).filter { it.second }
        if (everydayTools.isEmpty() && complianceTools.isEmpty()) return@PosCard
        if (everydayTools.isNotEmpty()) {
            PosChip(
                selected = showMoreTools,
                enabled = enabled,
                onClick = { showMoreTools = !showMoreTools },
                label = posText(Res.string.pos_workflow_more_catalog_tools_en, Res.string.pos_workflow_more_catalog_tools_ar),
                leadingGlyph = if (showMoreTools) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
            )
            AnimatedVisibility(visible = showMoreTools) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    everydayTools.forEach { (step, _, label) ->
                        PosSecondaryButton(text = label, onClick = { onOpen(step) }, enabled = enabled)
                    }
                }
            }
        }
        if (complianceTools.isNotEmpty()) {
            ExpandableDetailsSection(
                title = posText(
                    Res.string.pos_w12_b4_catalog_advanced_tools_en,
                    Res.string.pos_w12_b4_catalog_advanced_tools_ar,
                ),
                subtitle = posText(
                    Res.string.pos_w12_b4_catalog_advanced_tools_sub_en,
                    Res.string.pos_w12_b4_catalog_advanced_tools_sub_ar,
                ),
                initiallyExpanded = false,
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    complianceTools.forEach { (step, _, label) ->
                        PosSecondaryButton(text = label, onClick = { onOpen(step) }, enabled = enabled)
                    }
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
    views: (@Composable () -> Unit)? = null,
    currentSearch: String,
    enabled: Boolean,
    onApplySelector: (String) -> Unit,
    uiHints: com.ukkera.pos.app.LocalSessionUiHints = com.ukkera.pos.app.LocalSessionUiHints.ALL,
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

    val lookupTabs = remember(uiHints) {
        buildList {
            if (uiHints.canViewOrderIncomingHandoff) {
                add(OrdersLookupMode.INCOMING_HANDOFF to posLocalText(Res.string.pos_workflow_incoming_handoff_en, Res.string.pos_workflow_incoming_handoff_ar))
            }
            if (uiHints.canViewOrderManagerReview) {
                add(OrdersLookupMode.MANAGER_REVIEW to posLocalText(Res.string.pos_workflow_manager_review_en, Res.string.pos_workflow_manager_review_ar))
            }
            if (uiHints.canReassignOrder) {
                add(OrdersLookupMode.REASSIGN_ORDER to posLocalText(Res.string.pos_workflow_reassign_order_en, Res.string.pos_workflow_reassign_order_ar))
            }
            if (uiHints.canCorrectPayment) {
                add(OrdersLookupMode.PAYMENT_CORRECTION to posLocalText(Res.string.pos_workflow_payment_correction_en, Res.string.pos_workflow_payment_correction_ar))
            }
            if (uiHints.canRecordCustomerReceipt) {
                add(OrdersLookupMode.GOODS_RECEIPT to posLocalText(Res.string.pos_workflow_goods_receipt_en, Res.string.pos_workflow_goods_receipt_ar))
            }
        }
    }
    var showMoreOrderTools by remember(initialMode) { mutableStateOf(initialMode != OrdersLookupMode.MY_OPEN_ORDERS) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (lookupTabs.isNotEmpty() || views != null) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                views?.invoke()
                if (lookupTabs.isEmpty()) return@Row
                PosChip(
                    selected = mode == OrdersLookupMode.MY_OPEN_ORDERS,
                    enabled = enabled,
                    onClick = {
                        mode = OrdersLookupMode.MY_OPEN_ORDERS
                        showMoreOrderTools = false
                        targetId = ""
                        onApplySelector("")
                    },
                    label = posText(Res.string.pos_workflow_my_open_orders_en, Res.string.pos_workflow_my_open_orders_ar),
                )
                PosChip(
                    selected = showMoreOrderTools || mode != OrdersLookupMode.MY_OPEN_ORDERS,
                    enabled = enabled,
                    onClick = { showMoreOrderTools = !showMoreOrderTools },
                    label = posText(Res.string.pos_w12_b4_support_id_lookup_en, Res.string.pos_w12_b4_support_id_lookup_ar),
                    leadingGlyph = if (showMoreOrderTools) Glyph.CHEVRON_DOWN else Glyph.SEARCH,
                )
            }
        }
        AnimatedVisibility(visible = showMoreOrderTools && lookupTabs.isNotEmpty()) {
            Box {
                var expanded by remember(enabled) { mutableStateOf(false) }
                val selected = lookupTabs.firstOrNull { it.first == mode }
                TextButton(enabled = enabled, onClick = { expanded = true }) {
                    Text(selected?.second?.let { language.text(it) } ?: posText(Res.string.pos_workflow_choose_an_action_en, Res.string.pos_workflow_choose_an_action_ar))
                    PosIcon(Glyph.CHEVRON_DOWN)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    lookupTabs.forEach { (tab, label) ->
                        DropdownMenuItem(text = { Text(language.text(label)) }, onClick = {
                            expanded = false
                            mode = tab
                        }, enabled = enabled)
                    }
                }
            }
        }
        if (showMoreOrderTools && lookupTabs.any { it.first == mode }) {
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
    reprintLabel: String? = null,
    onReprint: (() -> Unit)? = null,
    uiHints: com.ukkera.pos.app.LocalSessionUiHints = com.ukkera.pos.app.LocalSessionUiHints.ALL,
) {
    val actions = buildList {
        when (record.reference.kind) {
            LocalRecordKind.ORDER -> {
                if (uiHints.canViewOrderManagerReview) add("manager" to posText(Res.string.pos_workflow_manager_review_en, Res.string.pos_workflow_manager_review_ar))
                if (uiHints.canReassignOrder) add("reassign" to posText(Res.string.pos_workflow_reassign_en, Res.string.pos_workflow_reassign_ar))
            }
            LocalRecordKind.SALE -> {
                if (uiHints.canCorrectPayment) add("payment-correction" to posText(Res.string.pos_workflow_payment_correction_en, Res.string.pos_workflow_payment_correction_ar))
                if (uiHints.canRecordCustomerReceipt) add("customer-receipt" to posText(Res.string.pos_workflow_goods_receipt_en, Res.string.pos_workflow_goods_receipt_ar))
            }
            else -> return
        }
    }
    val trailing = reprintLabel.takeIf { record.reference.kind == LocalRecordKind.SALE }
    if (actions.isEmpty() && trailing == null) return
    fun apply(prefix: String) = onApplySelector(prefix + ":" + record.reference.id.value)
    if (actions.size == 1 && trailing == null) {
        TextButton(onClick = { apply(actions.single().first) }, enabled = enabled) { Text(actions.single().second) }
        return
    }
    Box {
        var expanded by remember(record.reference, enabled) { mutableStateOf(false) }
        TextButton(onClick = { expanded = true }, enabled = enabled) {
            Text(posText(Res.string.pos_workflow_more_actions_en, Res.string.pos_workflow_more_actions_ar))
            PosIcon(Glyph.CHEVRON_DOWN)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            actions.forEach { (prefix, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    expanded = false
                    apply(prefix)
                }, enabled = enabled)
            }
            if (trailing != null) DropdownMenuItem(
                text = { Text(trailing) },
                enabled = enabled && onReprint != null,
                onClick = {
                    expanded = false
                    onReprint?.invoke()
                },
            )
        }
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
    canReceiveDelivery: Boolean = true,
    canViewDocuments: Boolean,
    loadChoices: suspend (LocalRecordKind, String?, DomainId?) -> LocalWorkflowController.ReceivingChoices,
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
    var selected by remember(canReceiveDelivery, canViewDocuments) { mutableStateOf(emptyList<LocalReferenceChoice>()) }
    var picking by remember(canReceiveDelivery, canViewDocuments) { mutableStateOf<LocalRecordKind?>(null) }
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
            if (canReceiveDelivery) PosPrimaryButton(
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
        if (canReceiveDelivery && mode == ReceivingLookupMode.NEW_ARRIVAL) {
            val documents = LocalRecordKind.PURCHASING_DOCUMENT
            fun choices(kind: LocalRecordKind) = selected.filter { it.reference.kind == kind }
            fun id(kind: LocalRecordKind) = choices(kind).singleOrNull()?.reference?.id?.value.orEmpty()
            val built = buildReceivingNewArrivalSelector(
                id(LocalRecordKind.SUPPLIER), id(LocalRecordKind.WAREHOUSE), id(LocalRecordKind.SKU),
                choices(documents).joinToString(",") { it.reference.id.value },
            )
            val labels = listOfNotNull(
                LocalRecordKind.SUPPLIER to posLocalText(Res.string.pos_workflow_receiving_picker_supplier_en, Res.string.pos_workflow_receiving_picker_supplier_ar),
                LocalRecordKind.WAREHOUSE to posLocalText(Res.string.pos_workflow_receiving_picker_warehouse_en, Res.string.pos_workflow_receiving_picker_warehouse_ar),
                LocalRecordKind.SKU to posLocalText(Res.string.pos_workflow_receiving_picker_product_optional_en, Res.string.pos_workflow_receiving_picker_product_optional_ar),
                if (canViewDocuments) documents to posLocalText(Res.string.pos_workflow_receiving_picker_documents_en, Res.string.pos_workflow_receiving_picker_documents_ar) else null,
            )
            PosCard(padding = PaddingValues(14.dp)) {
                Text(posText(Res.string.pos_workflow_prepare_unpriced_supplier_arrival_en, Res.string.pos_workflow_prepare_unpriced_supplier_arrival_ar), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                labels.forEach { (kind, label) ->
                    val current = choices(kind)
                    OutlinedButton(
                        onClick = { picking = kind },
                        enabled = enabled && (kind != documents || current.size < 2 && choices(LocalRecordKind.SUPPLIER).isNotEmpty()),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(language.text(label)) }
                    current.forEach { choice ->
                        TextButton(onClick = {
                            selected = selected.filterNot { it == choice || kind == LocalRecordKind.SUPPLIER && it.reference.kind == documents }
                        }, enabled = enabled) {
                            Text(language.text(choice.label) + " ×")
                        }
                    }
                }
                picking?.let { kind ->
                    var cursor by remember(kind) { mutableStateOf<String?>(null) }
                    var page by remember(kind, cursor) { mutableStateOf<LocalWorkflowController.ReceivingChoices?>(null) }
                    val currentLoadChoices by rememberUpdatedState(loadChoices)
                    val supplierId = choices(LocalRecordKind.SUPPLIER).singleOrNull()?.reference?.id
                    LaunchedEffect(kind, cursor, supplierId) {
                        page = try {
                            currentLoadChoices(kind, cursor, supplierId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            LocalWorkflowController.ReceivingChoices(problem = com.ukkera.pos.app.LocalServiceProblem.UNAVAILABLE)
                        }
                    }
                    AlertDialog(
                        onDismissRequest = { picking = null },
                        title = { Text(language.text(labels.first { it.first == kind }.second)) },
                        text = {
                            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                                item(key = "receiving-picker-progress", contentType = "progress") { PosFixedProgressSlot(visible = page == null) }
                                page?.problem?.let { problem ->
                                    item(key = "receiving-picker-problem", contentType = "notice") {
                                        Notice(localProblem(problem), caution = true, code = "POS-OPS-987", screen = "receiving.references")
                                    }
                                }
                                if (page?.problem == null && page?.choices?.isEmpty() == true) {
                                    item(key = "receiving-picker-empty", contentType = "empty") { Text(copy(Copy.NO_RECORDS)) }
                                }
                                items(
                                    page?.choices.orEmpty(),
                                    key = { "receiving-choice-${it.reference.kind}-${it.reference.id.value}-${it.reference.revision?.value}" },
                                    contentType = { "receiving-choice" },
                                ) { choice ->
                                    TextButton(
                                        enabled = enabled && selected.none { it.reference.id == choice.reference.id && it.reference.kind == kind },
                                        onClick = {
                                            selected = selected.filterNot {
                                                kind != documents && (it.reference.kind == kind ||
                                                    kind == LocalRecordKind.SUPPLIER && it.reference.kind == documents)
                                            } + choice
                                            picking = null
                                        },
                                    ) { Text(language.text(choice.label)) }
                                }
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { picking = null }) { Text(posText(Res.string.back_en, Res.string.back_ar)) }
                        },
                        confirmButton = {
                            page?.next?.let { next ->
                                TextButton(onClick = { cursor = next }) { Text(foodCopy(FoodCopy.NEXT)) }
                            }
                        },
                    )
                }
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
    showSections: Boolean = true,
    uiHints: com.ukkera.pos.app.LocalSessionUiHints = com.ukkera.pos.app.LocalSessionUiHints.ALL,
    onOpenReceiving: (() -> Unit)? = null,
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
    val showSetupOption = !stockTransfersOnly && uiHints.canConfigureWarehouse
    val supportsLookup = section in setOf(LocalInventorySection.QUANTITIES, LocalInventorySection.COSTS)
    var showAdvancedStockTools by remember(currentSearch, section) {
        mutableStateOf(mode != InventoryLookupMode.BROWSE || section == LocalInventorySection.SETUP)
    }

    val businessTabs = buildList<Pair<String, PosTabItem>> {
        add(
            "on-hand" to PosTabItem(
                id = "on-hand",
                label = posText(Res.string.pos_w12_b4_stock_tab_on_hand_en, Res.string.pos_w12_b4_stock_tab_on_hand_ar),
            ),
        )
        if (uiHints.canViewInventoryCosts) {
            add(
                "costs" to PosTabItem(
                    id = "costs",
                    label = posText(Res.string.pos_w12_b4_stock_tab_costs_en, Res.string.pos_w12_b4_stock_tab_costs_ar),
                ),
            )
        }
        if (!stockTransfersOnly && onOpenReceiving != null) {
            add(
                "receiving" to PosTabItem(
                    id = "receiving",
                    label = posText(Res.string.pos_w12_b4_stock_tab_receiving_en, Res.string.pos_w12_b4_stock_tab_receiving_ar),
                ),
            )
        }
        if (!stockTransfersOnly && uiHints.canManageInventoryOpening) {
            add(
                "opening" to PosTabItem(
                    id = "opening",
                    label = posText(Res.string.pos_w12_b4_stock_tab_opening_en, Res.string.pos_w12_b4_stock_tab_opening_ar),
                ),
            )
        }
    }
    val selectedTabIndex = when (section) {
        LocalInventorySection.QUANTITIES -> businessTabs.indexOfFirst { it.first == "on-hand" }
        LocalInventorySection.COSTS -> businessTabs.indexOfFirst { it.first == "costs" }
        LocalInventorySection.OPENING -> businessTabs.indexOfFirst { it.first == "opening" }
        LocalInventorySection.SETUP -> 0
    }.coerceAtLeast(0)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showSections && businessTabs.size > 1) {
            PosTabBar(
                tabs = businessTabs.map { it.second },
                selectedIndex = selectedTabIndex,
                onSelect = { idx ->
                    if (!enabled) return@PosTabBar
                    val tabId = businessTabs.getOrNull(idx)?.first ?: return@PosTabBar
                    mode = InventoryLookupMode.BROWSE
                    lookupId = ""
                    when (tabId) {
                        "on-hand" -> {
                            onSelectSection(LocalInventorySection.QUANTITIES)
                            if (currentSearch.startsWith("sku:") || currentSearch.startsWith("transfer:")) {
                                onApplySelector("")
                            }
                        }
                        "costs" -> {
                            onSelectSection(LocalInventorySection.COSTS)
                            if (currentSearch.startsWith("sku:") || currentSearch.startsWith("transfer:")) {
                                onApplySelector("")
                            }
                        }
                        "receiving" -> onOpenReceiving?.invoke()
                        "opening" -> onSelectSection(LocalInventorySection.OPENING)
                    }
                },
            )
        }
        if (supportsLookup || showSetupOption) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PosChip(
                    selected = showAdvancedStockTools || mode != InventoryLookupMode.BROWSE || section == LocalInventorySection.SETUP,
                    enabled = enabled,
                    onClick = {
                        if (showAdvancedStockTools && mode == InventoryLookupMode.BROWSE && section != LocalInventorySection.SETUP) {
                            showAdvancedStockTools = false
                        } else if (showAdvancedStockTools) {
                            showAdvancedStockTools = false
                            mode = InventoryLookupMode.BROWSE
                            lookupId = ""
                            if (section == LocalInventorySection.SETUP) {
                                onSelectSection(LocalInventorySection.QUANTITIES)
                            } else if (currentSearch.startsWith("sku:") || currentSearch.startsWith("transfer:")) {
                                onApplySelector("")
                            }
                        } else {
                            showAdvancedStockTools = true
                        }
                    },
                    label = posText(Res.string.pos_w12_b4_stock_advanced_tools_en, Res.string.pos_w12_b4_stock_advanced_tools_ar),
                    leadingGlyph = if (showAdvancedStockTools) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                )
            }
        }
        AnimatedVisibility(visible = showAdvancedStockTools && (supportsLookup || showSetupOption)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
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
                if (showSetupOption && showSections) {
                    PosChip(
                        selected = section == LocalInventorySection.SETUP,
                        enabled = enabled,
                        onClick = {
                            mode = InventoryLookupMode.BROWSE
                            lookupId = ""
                            onSelectSection(
                                if (section == LocalInventorySection.SETUP) LocalInventorySection.QUANTITIES
                                else LocalInventorySection.SETUP,
                            )
                        },
                        label = inventorySectionTitle(LocalInventorySection.SETUP),
                        leadingGlyph = Glyph.SETTINGS,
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
