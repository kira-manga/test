package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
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

/** Compact 48dp icon button styled consistently with workflow search controls. */
@Composable
internal fun WorkflowTrailingIconButton(
    glyph: Glyph,
    description: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val containerColor = if (active) tokens.brand.container else tokens.surface.card
    val borderColor = if (active) tokens.brand.containerBorder else tokens.border.default
    val tint = when {
        !enabled -> tokens.text.muted
        active -> tokens.brand.onContainer
        else -> tokens.text.secondary
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(tokens.radius.xl),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.size(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            PosIcon(
                glyph = glyph,
                description = description,
                tint = tint,
                size = 20.dp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalCatalogQuickGuideCard(
    onOpen: (CatalogPublicationStep) -> Unit,
    enabled: Boolean,
    canAuthorCatalog: Boolean = true,
    available: CatalogAvailableSections = CatalogAvailableSections(canAuthorCatalog = canAuthorCatalog),
) {
    if (!canAuthorCatalog) {
        PosCard(padding = PaddingValues(16.dp)) {
            CardHeading(
                title = posText(Res.string.pos_workflow_catalog_header_title_en, Res.string.pos_workflow_catalog_header_title_ar),
                subtitle = posText(Res.string.pos_workflow_catalog_header_subtitle_en, Res.string.pos_workflow_catalog_header_subtitle_ar),
            )
            Notice(
                posText(
                    Res.string.pos_workflow_catalog_counter_readonly_notice_en,
                    Res.string.pos_workflow_catalog_counter_readonly_notice_ar,
                ),
                info = true,
            )
        }
        return
    }

    val toolItems = listOf(
        Triple(
            CatalogPublicationStep.PRICE_POLICY,
            available.showPricePolicy,
            posText(Res.string.pos_w18_catalog_tool_pricing_en, Res.string.pos_w18_catalog_tool_pricing_ar),
        ),
        Triple(
            CatalogPublicationStep.FOOD_CONFIG,
            available.showFoodConfig,
            posText(Res.string.pos_w18_catalog_tool_kitchen_recipes_en, Res.string.pos_w18_catalog_tool_kitchen_recipes_ar),
        ),
        Triple(
            CatalogPublicationStep.CATALOG_RELEASE,
            available.showCatalogRelease,
            posText(Res.string.pos_w18_catalog_tool_releases_en, Res.string.pos_w18_catalog_tool_releases_ar),
        ),
        Triple(
            CatalogPublicationStep.RETURN_RIGHTS,
            available.showReturnRights,
            posText(Res.string.pos_w18_catalog_tool_return_rules_en, Res.string.pos_w18_catalog_tool_return_rules_ar),
        ),
        Triple(
            CatalogPublicationStep.SERIAL_REGISTRATION,
            available.showSerialRegistration,
            posText(Res.string.pos_w18_catalog_tool_serials_en, Res.string.pos_w18_catalog_tool_serials_ar),
        ),
        Triple(
            CatalogPublicationStep.PRODUCT_SKU,
            available.showDetailedForm,
            posText(Res.string.pos_w18_catalog_tool_detailed_product_en, Res.string.pos_w18_catalog_tool_detailed_product_ar),
        ),
    ).filter { it.second }

    var moreToolsExpanded by remember { mutableStateOf(false) }

    PosCard(padding = PaddingValues(16.dp)) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 560.dp
            val actions: @Composable () -> Unit = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (toolItems.isNotEmpty()) {
                        Box {
                            PosSecondaryButton(
                                text = posText(Res.string.pos_w18_catalog_more_tools_en, Res.string.pos_w18_catalog_more_tools_ar),
                                onClick = { moreToolsExpanded = true },
                                enabled = enabled,
                                glyph = Glyph.CHEVRON_DOWN,
                                modifier = if (available.showDetailedForm) {
                                    Modifier.spotlightAnchor(TrainingAnchorIds.CATALOG_DETAILED_ADD)
                                } else {
                                    Modifier
                                },
                            )
                            DropdownMenu(
                                expanded = moreToolsExpanded,
                                onDismissRequest = { moreToolsExpanded = false },
                            ) {
                                toolItems.forEach { (step, _, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        enabled = enabled,
                                        onClick = {
                                            moreToolsExpanded = false
                                            onOpen(step)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    PosPrimaryButton(
                        text = posText(Res.string.pos_workflow_add_product_en, Res.string.pos_workflow_add_product_ar),
                        onClick = { onOpen(CatalogPublicationStep.QUICK_ADD) },
                        enabled = enabled,
                        glyph = Glyph.PLUS,
                        modifier = Modifier.spotlightAnchor(TrainingAnchorIds.CATALOG_QUICK_ADD),
                    )
                }
            }
            if (wide) {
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
                    actions()
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CardHeading(
                        title = posText(Res.string.pos_workflow_catalog_header_title_en, Res.string.pos_workflow_catalog_header_title_ar),
                        subtitle = posText(Res.string.pos_workflow_catalog_header_subtitle_en, Res.string.pos_workflow_catalog_header_subtitle_ar),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        actions()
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

/** Trailing icon trigger + 1-step lookup modal for Orders search-by-reference (zero stacked chip bar). */
@Composable
internal fun LocalOrdersLookupTriggerAndSheet(
    currentSearch: String,
    enabled: Boolean,
    onApplySelector: (String) -> Unit,
    uiHints: com.ukkera.pos.app.LocalSessionUiHints = com.ukkera.pos.app.LocalSessionUiHints.ALL,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val lookupModes = remember(uiHints) {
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
    if (lookupModes.isEmpty()) return

    val activeMode = when {
        currentSearch.startsWith("handoff:") -> OrdersLookupMode.INCOMING_HANDOFF
        currentSearch.startsWith("manager:") -> OrdersLookupMode.MANAGER_REVIEW
        currentSearch.startsWith("reassign:") -> OrdersLookupMode.REASSIGN_ORDER
        currentSearch.startsWith("payment-correction:") -> OrdersLookupMode.PAYMENT_CORRECTION
        currentSearch.startsWith("customer-receipt:") -> OrdersLookupMode.GOODS_RECEIPT
        else -> OrdersLookupMode.MY_OPEN_ORDERS
    }
    var sheetOpen by remember { mutableStateOf(false) }
    var selectedMode by remember(sheetOpen, activeMode, lookupModes) {
        mutableStateOf(
            if (activeMode != OrdersLookupMode.MY_OPEN_ORDERS && lookupModes.any { it.first == activeMode }) {
                activeMode
            } else {
                lookupModes.first().first
            },
        )
    }
    var targetId by remember(sheetOpen, currentSearch) {
        mutableStateOf(
            if (currentSearch.contains(':')) currentSearch.substringAfter(':').substringBefore(':') else "",
        )
    }

    WorkflowTrailingIconButton(
        glyph = Glyph.COMPASS,
        description = posText(Res.string.pos_w18_orders_lookup_button_desc_en, Res.string.pos_w18_orders_lookup_button_desc_ar),
        active = activeMode != OrdersLookupMode.MY_OPEN_ORDERS,
        enabled = enabled,
        onClick = { sheetOpen = true },
    )

    if (sheetOpen) {
        val selector = buildOrderModeSelector(selectedMode, targetId)
        val dropdownOptions = remember(lookupModes, language) {
            lookupModes.map { (modeItem, label) -> PosDropdownOption(value = modeItem, label = language.text(label)) }
        }
        PosModalSheet(
            visible = true,
            onDismissRequest = { sheetOpen = false },
            title = posText(Res.string.pos_w18_orders_lookup_modal_title_en, Res.string.pos_w18_orders_lookup_modal_title_ar),
            subtitle = posText(Res.string.pos_w18_orders_lookup_modal_subtitle_en, Res.string.pos_w18_orders_lookup_modal_subtitle_ar),
            footer = {
                if (activeMode != OrdersLookupMode.MY_OPEN_ORDERS) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w18_orders_lookup_reset_en, Res.string.pos_w18_orders_lookup_reset_ar),
                        onClick = {
                            sheetOpen = false
                            onApplySelector("")
                        },
                        enabled = enabled,
                        glyph = Glyph.CLOSE,
                    )
                }
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_form_discard_close_en, Res.string.pos_w17_form_discard_close_ar),
                    onClick = { sheetOpen = false },
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_open_selected_view_en, Res.string.pos_workflow_open_selected_view_ar),
                    onClick = {
                        selector?.let { built ->
                            sheetOpen = false
                            onApplySelector(built)
                        }
                    },
                    enabled = enabled && selector != null,
                    glyph = Glyph.SEARCH,
                )
            },
        ) {
            PosDropdownField(
                selected = selectedMode,
                options = dropdownOptions,
                onSelect = { selectedMode = it },
                label = posText(Res.string.pos_w17_lookup_orders_action_label_en, Res.string.pos_w17_lookup_orders_action_label_ar),
                placeholder = posText(Res.string.pos_workflow_choose_an_action_en, Res.string.pos_workflow_choose_an_action_ar),
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = targetId,
                onValueChange = { targetId = it.take(64) },
                enabled = enabled,
                singleLine = true,
                shape = RoundedCornerShape(tokens.radius.xl),
                leadingIcon = { PosIcon(Glyph.SEARCH, tint = tokens.text.secondary, size = 18.dp) },
                isError = targetId.isNotBlank() && selector == null,
                label = {
                    Text(posText(Res.string.pos_w17_lookup_orders_label_en, Res.string.pos_w17_lookup_orders_label_ar))
                },
                supportingText = {
                    Text(
                        if (targetId.isNotBlank() && selector == null) {
                            posText(Res.string.pos_w17_lookup_invalid_reference_en, Res.string.pos_w17_lookup_invalid_reference_ar)
                        } else {
                            posText(Res.string.pos_w17_lookup_orders_helper_en, Res.string.pos_w17_lookup_orders_helper_ar)
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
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
        PosSecondaryButton(text = actions.single().second, onClick = { apply(actions.single().first) }, enabled = enabled)
        return
    }
    Box {
        var expanded by remember(record.reference, enabled) { mutableStateOf(false) }
        PosSecondaryButton(
            text = posText(Res.string.pos_workflow_more_actions_en, Res.string.pos_workflow_more_actions_ar),
            onClick = { expanded = true },
            enabled = enabled,
            glyph = Glyph.CHEVRON_DOWN,
        )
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

/** Receiving header CTA + new-arrival preparation form (ZERO Level-2 PosTabBar). */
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
    if (!canReceiveDelivery) return
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    var newArrivalOpen by remember(currentSearch) {
        mutableStateOf(currentSearch.startsWith("arrival2-new:"))
    }
    var selected by remember(canReceiveDelivery, canViewDocuments) { mutableStateOf(emptyList<LocalReferenceChoice>()) }
    var picking by remember(canReceiveDelivery, canViewDocuments) { mutableStateOf<LocalRecordKind?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosPrimaryButton(
                text = posText(Res.string.pos_workflow_receive_delivery_en, Res.string.pos_workflow_receive_delivery_ar),
                onClick = { newArrivalOpen = !newArrivalOpen },
                enabled = enabled,
                glyph = if (newArrivalOpen) Glyph.CLOSE else Glyph.PLUS,
            )
        }
        if (newArrivalOpen) {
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
            PosCard(padding = PaddingValues(16.dp)) {
                CardHeading(posText(Res.string.pos_workflow_prepare_unpriced_supplier_arrival_en, Res.string.pos_workflow_prepare_unpriced_supplier_arrival_ar))
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 640.dp) 2 else 1
                    val rows = remember(labels, columns) { labels.chunked(columns) }
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        rows.forEach { rowItems ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                rowItems.forEach { (kind, label) ->
                                    val current = choices(kind)
                                    val canPick = enabled && (kind != documents || (current.size < 2 && choices(LocalRecordKind.SUPPLIER).isNotEmpty()))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        PosSecondaryButton(
                                            text = language.text(label),
                                            onClick = { picking = kind },
                                            enabled = canPick,
                                            glyph = Glyph.SEARCH,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        if (kind == documents && choices(LocalRecordKind.SUPPLIER).isEmpty()) {
                                            Text(
                                                posText(Res.string.pos_w17_receiving_select_supplier_first_en, Res.string.pos_w17_receiving_select_supplier_first_ar),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.text.secondary,
                                            )
                                        }
                                        if (current.isNotEmpty()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                current.forEach { choice ->
                                                    PosChip(
                                                        selected = true,
                                                        enabled = enabled,
                                                        onClick = {
                                                            selected = selected.filterNot {
                                                                it == choice || (kind == LocalRecordKind.SUPPLIER && it.reference.kind == documents)
                                                            }
                                                        },
                                                        label = language.text(choice.label),
                                                        leadingGlyph = Glyph.CLOSE,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (rowItems.size < columns) Box(Modifier.weight(1f))
                            }
                        }
                    }
                }
                picking?.let { kind ->
                    var cursor by remember(kind) { mutableStateOf<String?>(null) }
                    var accumulatedChoices by remember(kind) { mutableStateOf<List<LocalReferenceChoice>>(emptyList()) }
                    var nextCursor by remember(kind) { mutableStateOf<String?>(null) }
                    var loadingFirst by remember(kind) { mutableStateOf(true) }
                    var loadingMore by remember(kind) { mutableStateOf(false) }
                    var pickerProblem by remember(kind) { mutableStateOf<LocalServiceProblem?>(null) }
                    val currentLoadChoices by rememberUpdatedState(loadChoices)
                    val supplierId = choices(LocalRecordKind.SUPPLIER).singleOrNull()?.reference?.id
                    LaunchedEffect(kind, cursor, supplierId) {
                        if (cursor == null) loadingFirst = true else loadingMore = true
                        pickerProblem = null
                        val result = try {
                            currentLoadChoices(kind, cursor, supplierId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            LocalWorkflowController.ReceivingChoices(problem = LocalServiceProblem.UNAVAILABLE)
                        }
                        pickerProblem = result.problem
                        if (result.problem == null) {
                            accumulatedChoices = if (cursor == null) {
                                result.choices
                            } else {
                                (accumulatedChoices + result.choices).distinctBy {
                                    "${it.reference.kind}-${it.reference.id.value}-${it.reference.revision?.value}"
                                }
                            }
                            nextCursor = result.next
                        }
                        loadingFirst = false
                        loadingMore = false
                    }
                    val pickerOptions = remember(accumulatedChoices, selected, kind, language) {
                        accumulatedChoices.map { choice ->
                            val alreadyPicked = selected.any { it.reference.id == choice.reference.id && it.reference.kind == kind }
                            PosPickerOption(
                                id = "${choice.reference.kind}-${choice.reference.id.value}-${choice.reference.revision?.value}",
                                value = choice,
                                title = language.text(choice.label),
                                enabled = enabled && !alreadyPicked,
                            )
                        }
                    }
                    val selectedIds = remember(selected, kind) {
                        selected.filter { it.reference.kind == kind }
                            .map { "${it.reference.kind}-${it.reference.id.value}-${it.reference.revision?.value}" }
                            .toSet()
                    }
                    if (pickerProblem != null) {
                        PosModalSheet(
                            visible = true,
                            onDismissRequest = { picking = null },
                            title = language.text(labels.first { it.first == kind }.second),
                            footer = {
                                PosSecondaryButton(
                                    text = posText(Res.string.back_en, Res.string.back_ar),
                                    onClick = { picking = null },
                                )
                            },
                        ) {
                            Notice(
                                localProblem(pickerProblem!!),
                                caution = true,
                                code = "POS-OPS-987",
                                screen = "receiving.references",
                            )
                        }
                    } else {
                        PosSearchablePickerSheet(
                            visible = true,
                            title = language.text(labels.first { it.first == kind }.second),
                            options = pickerOptions,
                            selectedIds = selectedIds,
                            searchPlaceholder = posText(Res.string.pos_w17_receiving_picker_search_hint_en, Res.string.pos_w17_receiving_picker_search_hint_ar),
                            loading = loadingFirst,
                            hasMore = nextCursor != null,
                            loadingMore = loadingMore,
                            onLoadMore = { nextCursor?.let { cursor = it } },
                            emptyTitle = copy(Copy.NO_RECORDS),
                            onOptionClick = { picked ->
                                val choice = picked.value
                                selected = selected.filterNot {
                                    kind != documents && (it.reference.kind == kind ||
                                        (kind == LocalRecordKind.SUPPLIER && it.reference.kind == documents))
                                } + choice
                                picking = null
                            },
                            onDismissRequest = { picking = null },
                        )
                    }
                }
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_open_arrival_form_en, Res.string.pos_workflow_open_arrival_form_ar),
                    onClick = { built?.let(onApplySelector) },
                    enabled = enabled && built != null,
                    glyph = Glyph.TRUCK,
                )
            }
        }
    }
}

/** Trailing icon button + 1-step lookup modal for Find Arrival / Find Serial. */
@Composable
internal fun LocalReceivingLookupTriggerAndSheet(
    currentSearch: String,
    enabled: Boolean,
    onApplySelector: (String) -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    val activeLookup = currentSearch.startsWith("arrival2:") || currentSearch.startsWith("arrival2-serial:")
    var sheetOpen by remember { mutableStateOf(false) }
    var lookupMode by remember(sheetOpen, currentSearch) {
        mutableStateOf(
            if (currentSearch.startsWith("arrival2-serial:")) ReceivingLookupMode.FIND_SERIAL
            else ReceivingLookupMode.FIND_ARRIVAL,
        )
    }
    var lookupId by remember(sheetOpen, currentSearch) {
        mutableStateOf(
            when {
                currentSearch.startsWith("arrival2-serial:") -> currentSearch.removePrefix("arrival2-serial:")
                currentSearch.startsWith("arrival2:") -> currentSearch.removePrefix("arrival2:")
                else -> ""
            },
        )
    }

    WorkflowTrailingIconButton(
        glyph = Glyph.COMPASS,
        description = posText(Res.string.pos_w18_receiving_lookup_button_desc_en, Res.string.pos_w18_receiving_lookup_button_desc_ar),
        active = activeLookup,
        enabled = enabled,
        onClick = { sheetOpen = true },
    )

    if (sheetOpen) {
        val built = buildReceivingLookupSelector(lookupMode, lookupId)
        val options = listOf(
            PosDropdownOption(
                value = ReceivingLookupMode.FIND_ARRIVAL,
                label = posText(Res.string.pos_workflow_find_arrival_en, Res.string.pos_workflow_find_arrival_ar),
            ),
            PosDropdownOption(
                value = ReceivingLookupMode.FIND_SERIAL,
                label = posText(Res.string.pos_workflow_find_serial_en, Res.string.pos_workflow_find_serial_ar),
            ),
        )
        PosModalSheet(
            visible = true,
            onDismissRequest = { sheetOpen = false },
            title = posText(Res.string.pos_w18_receiving_lookup_modal_title_en, Res.string.pos_w18_receiving_lookup_modal_title_ar),
            subtitle = posText(Res.string.pos_w18_receiving_lookup_modal_subtitle_en, Res.string.pos_w18_receiving_lookup_modal_subtitle_ar),
            footer = {
                if (activeLookup) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w18_receiving_reset_lookup_en, Res.string.pos_w18_receiving_reset_lookup_ar),
                        onClick = {
                            sheetOpen = false
                            onApplySelector("")
                        },
                        enabled = enabled,
                        glyph = Glyph.CLOSE,
                    )
                }
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_form_discard_close_en, Res.string.pos_w17_form_discard_close_ar),
                    onClick = { sheetOpen = false },
                )
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_find_en, Res.string.pos_workflow_find_ar),
                    onClick = {
                        built?.let { selector ->
                            sheetOpen = false
                            onApplySelector(selector)
                        }
                    },
                    enabled = enabled && built != null,
                    glyph = Glyph.SEARCH,
                )
            },
        ) {
            PosDropdownField(
                selected = lookupMode,
                options = options,
                onSelect = { lookupMode = it },
                label = posText(Res.string.pos_w18_stock_lookup_type_label_en, Res.string.pos_w18_stock_lookup_type_label_ar),
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = lookupId,
                onValueChange = { lookupId = it.take(64) },
                enabled = enabled,
                singleLine = true,
                shape = RoundedCornerShape(tokens.radius.xl),
                leadingIcon = { PosIcon(Glyph.SEARCH, tint = tokens.text.secondary, size = 18.dp) },
                isError = lookupId.isNotBlank() && built == null,
                label = {
                    Text(
                        if (lookupMode == ReceivingLookupMode.FIND_ARRIVAL) {
                            posText(Res.string.pos_w17_lookup_receiving_arrival_label_en, Res.string.pos_w17_lookup_receiving_arrival_label_ar)
                        } else {
                            posText(Res.string.pos_w17_lookup_receiving_serial_label_en, Res.string.pos_w17_lookup_receiving_serial_label_ar)
                        },
                    )
                },
                supportingText = if (lookupId.isNotBlank() && built == null) ({
                    Text(posText(Res.string.pos_w17_lookup_invalid_reference_en, Res.string.pos_w17_lookup_invalid_reference_ar))
                }) else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

internal enum class InventoryLookupMode { BROWSE, FIND_SKU, FIND_TRANSFER }

internal fun buildInventoryLookupSelector(mode: InventoryLookupMode, rawId: String): String? = when (mode) {
    InventoryLookupMode.BROWSE -> ""
    InventoryLookupMode.FIND_SKU -> runCatching { DomainId(rawId.trim()) }.getOrNull()?.let { "sku:${it.value}" }
    InventoryLookupMode.FIND_TRANSFER -> runCatching { DomainId(rawId.trim()) }.getOrNull()?.let { "transfer:${it.value}" }
}

/** Single flat Stock PosTabBar (`On Hand | Deliveries | Opening | Costs`, permission-gated; ZERO chip strip). */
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
    val tokens = LocalUkkeraTokens.current

    val businessTabs = buildList<Pair<String, PosTabItem>> {
        add(
            "on-hand" to PosTabItem(
                id = "on-hand",
                label = posText(Res.string.pos_w12_b4_stock_tab_on_hand_en, Res.string.pos_w12_b4_stock_tab_on_hand_ar),
            ),
        )
        if (!stockTransfersOnly && onOpenReceiving != null) {
            add(
                "receiving" to PosTabItem(
                    id = "receiving",
                    label = posText(Res.string.pos_w18_stock_tab_deliveries_en, Res.string.pos_w18_stock_tab_deliveries_ar),
                ),
            )
        }
        if (!stockTransfersOnly && uiHints.canManageInventoryOpening) {
            add(
                "opening" to PosTabItem(
                    id = "opening",
                    label = posText(Res.string.pos_w18_stock_tab_opening_en, Res.string.pos_w18_stock_tab_opening_ar),
                ),
            )
        }
        if (uiHints.canViewInventoryCosts) {
            add(
                "costs" to PosTabItem(
                    id = "costs",
                    label = posText(Res.string.pos_w12_b4_stock_tab_costs_en, Res.string.pos_w12_b4_stock_tab_costs_ar),
                ),
            )
        }
    }
    val selectedTabIndex = when (section) {
        LocalInventorySection.QUANTITIES -> businessTabs.indexOfFirst { it.first == "on-hand" }
        LocalInventorySection.OPENING -> businessTabs.indexOfFirst { it.first == "opening" }
        LocalInventorySection.COSTS -> businessTabs.indexOfFirst { it.first == "costs" }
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
                    when (tabId) {
                        "on-hand" -> {
                            onSelectSection(LocalInventorySection.QUANTITIES)
                            if (currentSearch.startsWith("sku:") || currentSearch.startsWith("transfer:")) {
                                onApplySelector("")
                            }
                        }
                        "receiving" -> onOpenReceiving?.invoke()
                        "opening" -> onSelectSection(LocalInventorySection.OPENING)
                        "costs" -> {
                            onSelectSection(LocalInventorySection.COSTS)
                            if (currentSearch.startsWith("sku:") || currentSearch.startsWith("transfer:")) {
                                onApplySelector("")
                            }
                        }
                    }
                },
            )
        }
        if (section == LocalInventorySection.SETUP && showSections) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    inventorySectionTitle(LocalInventorySection.SETUP),
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.text.primary,
                )
                if (LocalTopBarOverrideRegistry.current == null) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w18_stock_back_to_on_hand_en, Res.string.pos_w18_stock_back_to_on_hand_ar),
                        onClick = { onSelectSection(LocalInventorySection.QUANTITIES) },
                        enabled = enabled,
                        glyph = Glyph.BACK,
                    )
                }
            }
        }
        if (section == LocalInventorySection.COSTS) {
            Text(
                posText(Res.string.pos_workflow_viewing_inventory_costs_requires_act_en, Res.string.pos_workflow_viewing_inventory_costs_requires_act_ar),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
            )
        }
    }
}

/** Trailing icon button + 1-step lookup modal for Find Item / Find Transfer (+ optional Warehouse Setup). */
@Composable
internal fun LocalInventoryLookupTriggerAndSheet(
    section: LocalInventorySection,
    stockTransfersOnly: Boolean,
    currentSearch: String,
    enabled: Boolean,
    showSections: Boolean,
    uiHints: com.ukkera.pos.app.LocalSessionUiHints,
    onSelectSection: (LocalInventorySection) -> Unit,
    onApplySelector: (String) -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    val showSetupOption = !stockTransfersOnly && uiHints.canConfigureWarehouse && showSections
    val supportsLookup = section in setOf(LocalInventorySection.QUANTITIES, LocalInventorySection.COSTS)
    if (!supportsLookup && !showSetupOption) return

    val activeLookup = currentSearch.startsWith("sku:") || currentSearch.startsWith("transfer:") ||
        section == LocalInventorySection.SETUP
    var sheetOpen by remember { mutableStateOf(false) }
    var lookupMode by remember(sheetOpen, currentSearch) {
        mutableStateOf(
            if (currentSearch.startsWith("transfer:")) InventoryLookupMode.FIND_TRANSFER
            else InventoryLookupMode.FIND_SKU,
        )
    }
    var lookupId by remember(sheetOpen, currentSearch) {
        mutableStateOf(if (currentSearch.contains(':')) currentSearch.substringAfter(':') else "")
    }

    WorkflowTrailingIconButton(
        glyph = Glyph.COMPASS,
        description = posText(Res.string.pos_w18_stock_lookup_button_desc_en, Res.string.pos_w18_stock_lookup_button_desc_ar),
        active = activeLookup,
        enabled = enabled,
        onClick = { sheetOpen = true },
    )

    if (sheetOpen) {
        val built = if (supportsLookup) buildInventoryLookupSelector(lookupMode, lookupId) else null
        val options = listOf(
            PosDropdownOption(
                value = InventoryLookupMode.FIND_SKU,
                label = posText(Res.string.pos_workflow_find_item_by_id_en, Res.string.pos_workflow_find_item_by_id_ar),
            ),
            PosDropdownOption(
                value = InventoryLookupMode.FIND_TRANSFER,
                label = posText(Res.string.pos_workflow_find_transfer_en, Res.string.pos_workflow_find_transfer_ar),
            ),
        )
        PosModalSheet(
            visible = true,
            onDismissRequest = { sheetOpen = false },
            title = posText(Res.string.pos_w18_stock_lookup_modal_title_en, Res.string.pos_w18_stock_lookup_modal_title_ar),
            subtitle = posText(Res.string.pos_w18_stock_lookup_modal_subtitle_en, Res.string.pos_w18_stock_lookup_modal_subtitle_ar),
            footer = {
                if (currentSearch.startsWith("sku:") || currentSearch.startsWith("transfer:")) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w18_stock_reset_lookup_en, Res.string.pos_w18_stock_reset_lookup_ar),
                        onClick = {
                            sheetOpen = false
                            onApplySelector("")
                        },
                        enabled = enabled,
                        glyph = Glyph.CLOSE,
                    )
                }
                PosSecondaryButton(
                    text = posText(Res.string.pos_w17_form_discard_close_en, Res.string.pos_w17_form_discard_close_ar),
                    onClick = { sheetOpen = false },
                )
                if (supportsLookup) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_workflow_look_up_en, Res.string.pos_workflow_look_up_ar),
                        onClick = {
                            built?.let { selector ->
                                sheetOpen = false
                                onApplySelector(selector)
                            }
                        },
                        enabled = enabled && built != null,
                        glyph = Glyph.SEARCH,
                    )
                }
            },
        ) {
            if (supportsLookup) {
                PosDropdownField(
                    selected = lookupMode,
                    options = options,
                    onSelect = { lookupMode = it },
                    label = posText(Res.string.pos_w18_stock_lookup_type_label_en, Res.string.pos_w18_stock_lookup_type_label_ar),
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = lookupId,
                    onValueChange = { lookupId = it.take(64) },
                    enabled = enabled,
                    singleLine = true,
                    shape = RoundedCornerShape(tokens.radius.xl),
                    leadingIcon = { PosIcon(Glyph.SEARCH, tint = tokens.text.secondary, size = 18.dp) },
                    isError = lookupId.isNotBlank() && built == null,
                    label = {
                        Text(
                            if (lookupMode == InventoryLookupMode.FIND_SKU) {
                                posText(Res.string.pos_w17_lookup_stock_item_label_en, Res.string.pos_w17_lookup_stock_item_label_ar)
                            } else {
                                posText(Res.string.pos_w17_lookup_stock_transfer_label_en, Res.string.pos_w17_lookup_stock_transfer_label_ar)
                            },
                        )
                    },
                    supportingText = if (lookupId.isNotBlank() && built == null) ({
                        Text(posText(Res.string.pos_w17_lookup_invalid_reference_en, Res.string.pos_w17_lookup_invalid_reference_ar))
                    }) else null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (showSetupOption) {
                PosSecondaryButton(
                    text = if (section == LocalInventorySection.SETUP) {
                        posText(Res.string.pos_w18_stock_back_to_on_hand_en, Res.string.pos_w18_stock_back_to_on_hand_ar)
                    } else {
                        inventorySectionTitle(LocalInventorySection.SETUP)
                    },
                    onClick = {
                        sheetOpen = false
                        onSelectSection(
                            if (section == LocalInventorySection.SETUP) LocalInventorySection.QUANTITIES
                            else LocalInventorySection.SETUP,
                        )
                    },
                    enabled = enabled,
                    glyph = if (section == LocalInventorySection.SETUP) Glyph.BACK else Glyph.SETTINGS,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

internal enum class ReportPeriodPreset { ALL_TIME, TODAY_UTC, LAST_7_DAYS, LAST_30_DAYS }

/**
 * Computes exact half-open `[from, through)` local-branch day boundaries converted back to UTC
 * instants, using [utcOffsetMinutes] (default `0` for UTC).
 */
internal fun buildReportPeriodPresetBounds(
    preset: ReportPeriodPreset,
    now: UtcInstant = UtcInstant(Clock.System.now()),
    utcOffsetMinutes: Int = 0,
): Pair<UtcInstant?, UtcInstant?> {
    if (preset == ReportPeriodPreset.ALL_TIME) return null to null
    val offsetDuration = utcOffsetMinutes.minutes
    val localShifted = UtcInstant(now.value + offsetDuration)
    val dayPrefix = localShifted.canonicalString().substring(0, 10) // YYYY-MM-DD in branch local date
    val localMidnightAsUtc = UtcInstant.parseCanonical("${dayPrefix}T00:00:00Z")
    val startOfToday = UtcInstant(localMidnightAsUtc.value - offsetDuration)
    val startOfTomorrow = UtcInstant(startOfToday.value + 1.days)
    return when (preset) {
        ReportPeriodPreset.ALL_TIME -> null to null
        ReportPeriodPreset.TODAY_UTC -> startOfToday to startOfTomorrow
        ReportPeriodPreset.LAST_7_DAYS -> UtcInstant(startOfToday.value - 6.days) to startOfTomorrow
        ReportPeriodPreset.LAST_30_DAYS -> UtcInstant(startOfToday.value - 29.days) to startOfTomorrow
    }
}
