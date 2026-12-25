package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.app.peripherals.LocalSaleReceiptPrinter
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ukkera.pos.app.resources.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegisterTicketPanel(
    cart: List<RegisterCartItem>,
    channel: String,
    channels: List<LocalChoice>,
    busy: Boolean,
    canSell: Boolean,
    hasActiveDraftOrder: Boolean = false,
    onSelectChannel: (String) -> Unit,
    onStepQty: (DomainId, Int) -> Unit,
    onEditQty: (DomainId, String) -> Unit,
    onRemove: (DomainId) -> Unit,
    onClear: () -> Unit,
    onPayCash: () -> Unit,
    onPayCard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    var confirmClearOpen by remember { mutableStateOf(false) }

    if (confirmClearOpen) {
        AlertDialog(
            onDismissRequest = { confirmClearOpen = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(20.dp),
            title = { Text(posText(Res.string.pos_register_clear_ticket_title_en, Res.string.pos_register_clear_ticket_title_ar)) },
            text = { Text(posText(Res.string.pos_register_clear_ticket_body_en, Res.string.pos_register_clear_ticket_body_ar)) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearOpen = false
                        onClear()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_register_clear_en, Res.string.pos_register_clear_ar))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearOpen = false }, modifier = Modifier.touchTarget()) {
                    Text(copy(Copy.CLOSE), color = Muted)
                }
            },
        )
    }

    Surface(
        modifier = modifier,
        color = SurfaceWhite,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    posText(Res.string.pos_register_current_ticket_en, Res.string.pos_register_current_ticket_ar),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (cart.isNotEmpty()) {
                    StatusPill(registerTicketCountLabel(registerCartUnitCount(cart), language))
                    TextButton(
                        onClick = {
                            if (cart.size >= 2 || hasActiveDraftOrder) {
                                confirmClearOpen = true
                            } else {
                                onClear()
                            }
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.textButtonColors(contentColor = ErrorText),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(posText(Res.string.pos_register_clear_en, Res.string.pos_register_clear_ar))
                    }
                }
            }
            if (channels.size > 1) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    channels.forEach { choice ->
                        PosChip(
                            selected = channel == choice.code,
                            enabled = !busy,
                            onClick = { onSelectChannel(choice.code) },
                            label = language.text(choice.label),
                        )
                    }
                }
            }
            HorizontalDivider(color = Outline)
            if (cart.isEmpty()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(color = SurfaceSubtle, shape = CircleShape) {
                        PosIcon(Glyph.BAG, tint = Muted, modifier = Modifier.padding(16.dp).size(28.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        posText(Res.string.pos_register_ticket_is_empty_en, Res.string.pos_register_ticket_is_empty_ar),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        posText(Res.string.pos_register_tap_a_product_or_scan_a_barcode_to_s_en, Res.string.pos_register_tap_a_product_or_scan_a_barcode_to_s_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(cart, key = { it.skuRef.id.value }) { item ->
                        val unitMinor = remember(item.unitPrice) { extractEgpMinorFromLocalText(item.unitPrice) }
                        val extendedLineMinor = remember(item.quantity, item.unitPrice) {
                            computeExtendedLineMinorFromUnitPrice(item.quantity, item.unitPrice)
                        }
                        val unitCalcText = remember(item.quantity, unitMinor, extendedLineMinor, language) {
                            if (unitMinor != null && extendedLineMinor != null) {
                                formatUnitCalculationForLocale(item.quantity, unitMinor, language)
                            } else {
                                null
                            }
                        }
                        val extendedLineText = remember(extendedLineMinor, item.unitPrice, language) {
                            when {
                                extendedLineMinor != null -> formatMoneyGrouped(Money(Currency.EGP, extendedLineMinor), language)
                                item.unitPrice != null -> {
                                    val raw = language.text(item.unitPrice).ifBlank { item.unitPrice.english }.trim()
                                    formatAmountForLocale(raw, language)
                                }
                                else -> null
                            }
                        }
                        val qtyFieldDisplay = remember(item.quantity, language) {
                            if (language == AppLanguage.ARABIC) {
                                language.digits(item.quantity.replace('.', '٫'))
                            } else {
                                item.quantity
                            }
                        }
                        Surface(
                            color = SurfaceSubtle,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Outline),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            language.text(item.title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (unitCalcText != null) {
                                            Text(
                                                unitCalcText,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                color = Muted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (!extendedLineText.isNullOrBlank()) {
                                        Text(
                                            extendedLineText,
                                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryEmerald,
                                            textAlign = TextAlign.End,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        color = SurfaceWhite,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Outline),
                                    ) {
                                        val itemName = language.text(item.title)
                                        val decreaseDesc = posText(Res.string.pos_register_decrease_qty_for_en, Res.string.pos_register_decrease_qty_for_ar, itemName)
                                        val quantityDesc = posText(Res.string.pos_register_quantity_for_en, Res.string.pos_register_quantity_for_ar, itemName)
                                        val increaseDesc = posText(Res.string.pos_register_increase_qty_for_en, Res.string.pos_register_increase_qty_for_ar, itemName)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TextButton(
                                                onClick = { onStepQty(item.skuRef.id, -1) },
                                                enabled = !busy,
                                                shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
                                                colors = ButtonDefaults.textButtonColors(contentColor = TextPrimary),
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .visibleKeyboardFocus()
                                                    .semantics { contentDescription = decreaseDesc },
                                            ) { Text("−", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                                            Box(Modifier.width(1.dp).height(24.dp).background(Outline))
                                            BasicTextField(
                                                value = qtyFieldDisplay,
                                                onValueChange = { onEditQty(item.skuRef.id, it) },
                                                enabled = !busy,
                                                singleLine = true,
                                                modifier = Modifier.semantics { contentDescription = quantityDesc },
                                                textStyle = MaterialTheme.typography.titleSmall.copy(
                                                    color = TextPrimary,
                                                    textDirection = TextDirection.Ltr,
                                                    textAlign = TextAlign.Center,
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                cursorBrush = SolidColor(PrimaryEmerald),
                                                decorationBox = { innerTextField ->
                                                    Box(
                                                        modifier = Modifier.widthIn(min = 42.dp, max = 64.dp).height(48.dp).padding(horizontal = 4.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        innerTextField()
                                                    }
                                                },
                                            )
                                            Box(Modifier.width(1.dp).height(24.dp).background(Outline))
                                            TextButton(
                                                onClick = { onStepQty(item.skuRef.id, +1) },
                                                enabled = !busy,
                                                shape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp),
                                                colors = ButtonDefaults.textButtonColors(contentColor = PrimaryEmerald),
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .visibleKeyboardFocus()
                                                    .semantics { contentDescription = increaseDesc },
                                            ) { Text("+", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(
                                        onClick = { onRemove(item.skuRef.id) },
                                        enabled = !busy,
                                        colors = ButtonDefaults.textButtonColors(contentColor = Muted),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.touchTarget(),
                                    ) { Text(posText(Res.string.pos_register_remove_en, Res.string.pos_register_remove_ar), style = MaterialTheme.typography.labelMedium) }
                                }
                            }
                        }
                    }
                }
            }
            val provisionalSubtotalMinor = remember(cart) { computeProvisionalBasketMinor(cart) }
            HorizontalDivider(color = Outline)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (provisionalSubtotalMinor != null) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            posText(Res.string.pos_register_estimated_subtotal_en, Res.string.pos_register_estimated_subtotal_ar),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            formatMoneyGrouped(Money(Currency.EGP, provisionalSubtotalMinor), language),
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    posText(Res.string.pos_register_final_total_tax_confirmed_at_review_en, Res.string.pos_register_final_total_tax_confirmed_at_review_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val payEnabled = cart.isNotEmpty() && !busy && canSell
            Button(
                onClick = onPayCash,
                enabled = payEnabled,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PrimaryEmerald,
                    contentColor = UkkeraLightTokens.brand.actionOn,
                    disabledContainerColor = DisabledSurface,
                    disabledContentColor = DisabledText,
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).touchTarget().testTag(PosTestTags.REGISTER_PAY_CASH_BUTTON),
            ) {
                PosIcon(
                    Glyph.WALLET,
                    tint = if (payEnabled) UkkeraLightTokens.brand.actionOn else DisabledText,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    posText(Res.string.pos_register_pay_cash_en, Res.string.pos_register_pay_cash_ar),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            OutlinedButton(
                onClick = onPayCard,
                enabled = payEnabled,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (payEnabled) PrimaryEmerald else Outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = SurfaceWhite,
                    contentColor = PrimaryEmerald,
                    disabledContainerColor = DisabledSurface,
                    disabledContentColor = DisabledText,
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).touchTarget().testTag(PosTestTags.REGISTER_PAY_CARD_BUTTON),
            ) {
                Text(
                    posText(Res.string.pos_register_pay_card_external_en, Res.string.pos_register_pay_card_external_ar),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/** Inline marked-reprint action for completed paid sales in Orders or Advanced Checkout. */
@Composable
internal fun SaleReprintActionRow(
    record: LocalRecord,
    branchName: String?,
    actorName: String?,
    peripherals: com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway,
) {
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var reprintCount by remember(record.reference.id) { mutableIntStateOf(0) }
    var busy by remember(record.reference.id) { mutableStateOf(false) }
    var status by remember(record.reference.id) { mutableStateOf<LocalReceiptDispatchStatus?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                if (busy) return@OutlinedButton
                busy = true
                val nextSeq = reprintCount + 1
                scope.launch {
                    try {
                        val summary = LocalSaleReceiptPrinter.buildReceiptSummaryFromRecord(
                            record = record,
                            branchName = branchName,
                            cashierName = actorName,
                        )
                        val dispatched = withContext(Dispatchers.Default) {
                            LocalSaleReceiptPrinter.dispatchSaleReceipt(
                                gateway = peripherals,
                                summary = summary,
                                isReprint = true,
                                reprintSequence = nextSeq,
                            )
                        }
                        status = dispatched
                        if (dispatched is LocalReceiptDispatchStatus.Dispatched) {
                            reprintCount = nextSeq
                        }
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.touchTarget(),
        ) {
            Text(
                language.text(
                    if (reprintCount == 0) posLocalText(Res.string.pos_register_reprint_receipt_en, Res.string.pos_register_reprint_receipt_ar)
                    else posLocalText(Res.string.pos_register_reprint_receipt_b0a370_en, Res.string.pos_register_reprint_receipt_b0a370_ar, reprintCount + 1),
                ),
            )
        }
        status?.let { feedback ->
            val noticeText = when (feedback) {
                is LocalReceiptDispatchStatus.Dispatched -> language.text(
                    posLocalText(Res.string.pos_register_receipt_printed_en, Res.string.pos_register_receipt_printed_ar),
                )
                is LocalReceiptDispatchStatus.NotConfigured,
                is LocalReceiptDispatchStatus.HardwareFault,
                -> language.text(feedback.message)
            }
            Notice(noticeText, caution = feedback.caution)
        }
    }
}

internal const val CASHIER_HEADER_WIDE_BREAKPOINT_DP: Float = 640f

internal fun cashierRegisterUsesWideHeader(availableWidthDp: Float, fontScale: Float): Boolean =
    availableWidthDp / fontScale.coerceAtLeast(1f) >= CASHIER_HEADER_WIDE_BREAKPOINT_DP

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CashierRegisterHeader(
    wideHeader: Boolean,
    busy: Boolean,
    onRefresh: () -> Unit = {},
    onOpenAdvanced: () -> Unit = {},
    saleCompleted: Boolean = false,
    hasPendingRecovery: Boolean = false,
) {
    val title = posText(Res.string.pos_register_cashier_register_en, Res.string.pos_register_cashier_register_ar)
    val subtitle = if (saleCompleted) {
        posText(Res.string.pos_register_sale_recorded_ready_for_next_custome_en, Res.string.pos_register_sale_recorded_ready_for_next_custome_ar)
    } else {
        posText(Res.string.pos_register_tap_items_or_scan_a_barcode_en, Res.string.pos_register_tap_items_or_scan_a_barcode_ar)
    }
    val syncLabel = if (busy) {
        posText(Res.string.pos_register_syncing_en, Res.string.pos_register_syncing_ar)
    } else {
        posText(Res.string.pos_register_live_sync_en, Res.string.pos_register_live_sync_ar)
    }
    if (wideHeader) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusPill(text = syncLabel, info = busy)
            PosTopBarIconButton(
                glyph = Glyph.REFRESH,
                contentDescription = posText(Res.string.pos_register_refresh_catalog_en, Res.string.pos_register_refresh_catalog_ar),
                onClick = onRefresh,
                enabled = !busy,
            )
            if (hasPendingRecovery) {
                PosTopBarPillButton(
                    text = posText(Res.string.pos_register_resolve_now_en, Res.string.pos_register_resolve_now_ar),
                    glyph = Glyph.WARNING,
                    onClick = onOpenAdvanced,
                    enabled = !busy,
                )
            } else {
                PosTopBarPillButton(
                    text = posText(Res.string.pos_register_split_multi_stage_en, Res.string.pos_register_split_multi_stage_ar),
                    onClick = onOpenAdvanced,
                    enabled = !busy,
                )
            }
        }
    } else {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(text = syncLabel, info = busy)
                PosTopBarIconButton(
                    glyph = Glyph.REFRESH,
                    contentDescription = posText(Res.string.pos_register_refresh_catalog_en, Res.string.pos_register_refresh_catalog_ar),
                    onClick = onRefresh,
                    enabled = !busy,
                )
                if (hasPendingRecovery) {
                    PosTopBarPillButton(
                        text = posText(Res.string.pos_register_resolve_now_en, Res.string.pos_register_resolve_now_ar),
                        glyph = Glyph.WARNING,
                        onClick = onOpenAdvanced,
                        enabled = !busy,
                    )
                } else {
                    PosTopBarPillButton(
                        text = posText(Res.string.pos_register_split_multi_stage_en, Res.string.pos_register_split_multi_stage_ar),
                        onClick = onOpenAdvanced,
                        enabled = !busy,
                    )
                }
            }
        }
    }
}
