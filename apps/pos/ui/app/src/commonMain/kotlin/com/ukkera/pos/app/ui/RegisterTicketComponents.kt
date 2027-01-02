package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds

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
    compactScrollable: Boolean = false,
    onHoldTicket: (() -> Unit)? = null,
    manualDiscountMode: RegisterDiscountMode = RegisterDiscountMode.NONE,
    manualDiscountInput: String = "",
    promoCode: String = "",
    onManualDiscountModeChange: ((RegisterDiscountMode) -> Unit)? = null,
    onManualDiscountInputChange: ((String) -> Unit)? = null,
    onPromoCodeChange: ((String) -> Unit)? = null,
    onSerialIdChange: ((DomainId, String) -> Unit)? = null,
    onConversionSelect: ((DomainId, DomainId?) -> Unit)? = null,
    onAddAnotherSerialUnit: ((DomainId) -> Unit)? = null,
    basketCurrency: Currency = deriveBasketCurrency(cart),
    availableSerialChoices: Map<DomainId, List<LocalChoice>> = emptyMap(),
) {
    val language = LocalAppLanguage.current
    var confirmClearOpen by remember { mutableStateOf(false) }
    var discountDialogOpen by remember { mutableStateOf(false) }
    var serialPickerLineKey by remember { mutableStateOf<DomainId?>(null) }
    val serialCountsBySku = remember(cart) {
        cart.filter { it.serialTracked }.groupingBy { it.skuRef.id }.eachCount()
    }
    val serialOrdinalByLineKey = remember(cart) {
        val counters = LinkedHashMap<DomainId, Int>()
        buildMap {
            for (entry in cart) {
                if (entry.serialTracked) {
                    val next = (counters[entry.skuRef.id] ?: 0) + 1
                    counters[entry.skuRef.id] = next
                    put(entry.lineKey, next)
                }
            }
        }
    }
    val duplicateSerialIds = remember(cart) {
        val seen = mutableSetOf<DomainId>()
        val dupes = mutableSetOf<DomainId>()
        for (entry in cart) {
            if (!entry.serialTracked) continue
            val parsed = entry.serialId.trim().takeIf { it.isNotEmpty() }?.let { raw ->
                runCatching { DomainId(raw) }.getOrNull()
            } ?: continue
            if (!seen.add(parsed)) dupes += parsed
        }
        dupes
    }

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

    val ticketHeader: @Composable () -> Unit = {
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
    }

    val ticketChannels: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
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

    val ticketEmpty: @Composable (Modifier) -> Unit = { emptyModifier ->
        Column(
            emptyModifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 20.dp),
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
    }

    if (discountDialogOpen && onManualDiscountModeChange != null && onManualDiscountInputChange != null && onPromoCodeChange != null) {
        AlertDialog(
            onDismissRequest = { discountDialogOpen = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    posText(Res.string.pos_register_r2_discount_promo_section_en, Res.string.pos_register_r2_discount_promo_section_ar),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PosChip(
                            selected = manualDiscountMode == RegisterDiscountMode.NONE,
                            enabled = !busy,
                            onClick = { onManualDiscountModeChange(RegisterDiscountMode.NONE) },
                            label = posText(Res.string.pos_register_r2_discount_none_en, Res.string.pos_register_r2_discount_none_ar),
                            modifier = Modifier.testTag(PosTestTags.REGISTER_DISCOUNT_MODE_NONE),
                        )
                        val discountCurrencyLabel = language.currencyLabel(basketCurrency)
                        PosChip(
                            selected = manualDiscountMode == RegisterDiscountMode.FIXED,
                            enabled = !busy,
                            onClick = { onManualDiscountModeChange(RegisterDiscountMode.FIXED) },
                            label = posText(
                                Res.string.pos_register_r2_discount_fixed_currency_en,
                                Res.string.pos_register_r2_discount_fixed_currency_ar,
                                discountCurrencyLabel,
                            ),
                            modifier = Modifier.testTag(PosTestTags.REGISTER_DISCOUNT_MODE_FIXED),
                        )
                        PosChip(
                            selected = manualDiscountMode == RegisterDiscountMode.PERCENT,
                            enabled = !busy,
                            onClick = { onManualDiscountModeChange(RegisterDiscountMode.PERCENT) },
                            label = posText(Res.string.pos_register_r2_discount_percent_en, Res.string.pos_register_r2_discount_percent_ar),
                            modifier = Modifier.testTag(PosTestTags.REGISTER_DISCOUNT_MODE_PERCENT),
                        )
                    }
                    if (manualDiscountMode != RegisterDiscountMode.NONE) {
                        OutlinedTextField(
                            value = manualDiscountInput,
                            onValueChange = onManualDiscountInputChange,
                            enabled = !busy,
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceWhite,
                                unfocusedContainerColor = SurfaceWhite,
                                focusedBorderColor = PrimaryEmerald,
                                unfocusedBorderColor = Outline,
                            ),
                            label = {
                                Text(
                                    if (manualDiscountMode == RegisterDiscountMode.FIXED) {
                                        posText(
                                            Res.string.pos_register_r2_discount_value_fixed_currency_label_en,
                                            Res.string.pos_register_r2_discount_value_fixed_currency_label_ar,
                                            language.currencyLabel(basketCurrency),
                                        )
                                    } else {
                                        posText(Res.string.pos_register_r2_discount_value_percent_label_en, Res.string.pos_register_r2_discount_value_percent_label_ar)
                                    },
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                textDirection = TextDirection.Ltr,
                                fontFeatureSettings = "tnum",
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth().testTag(PosTestTags.REGISTER_DISCOUNT_VALUE_INPUT),
                        )
                        if (manualDiscountMode == RegisterDiscountMode.PERCENT) {
                            val currentBps = remember(manualDiscountInput) { percentToBasisPoints(manualDiscountInput) }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(5, 10, 15, 20).forEach { pct ->
                                    PosChip(
                                        selected = currentBps == pct * 100,
                                        enabled = !busy,
                                        onClick = { onManualDiscountInputChange(pct.toString()) },
                                        label = posText(
                                            Res.string.pos_w12_b2_percent_chip_en,
                                            Res.string.pos_w12_b2_percent_chip_ar,
                                            language.digits(pct.toString()),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = promoCode,
                        onValueChange = onPromoCodeChange,
                        enabled = !busy,
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SurfaceWhite,
                            unfocusedContainerColor = SurfaceWhite,
                            focusedBorderColor = PrimaryEmerald,
                            unfocusedBorderColor = Outline,
                        ),
                        label = {
                            Text(posText(Res.string.pos_register_r2_promo_code_label_en, Res.string.pos_register_r2_promo_code_label_ar))
                        },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        modifier = Modifier.fillMaxWidth().testTag(PosTestTags.REGISTER_PROMO_CODE_INPUT),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { discountDialogOpen = false },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryEmerald,
                        contentColor = LocalUkkeraTokens.current.brand.actionOn,
                    ),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_setup_done_en, Res.string.pos_setup_done_ar))
                }
            },
        )
    }

    val ticketDiscountTrigger: @Composable () -> Unit = {
        if (onManualDiscountModeChange != null && onManualDiscountInputChange != null && onPromoCodeChange != null) {
            val activeSummary = remember(manualDiscountMode, manualDiscountInput, basketCurrency, language, promoCode) {
                buildList {
                    val formattedDiscount = formatDiscountSummaryForLocale(
                        mode = manualDiscountMode,
                        rawInput = manualDiscountInput,
                        currency = basketCurrency,
                        language = language,
                    )
                    if (formattedDiscount.isNotEmpty()) add(formattedDiscount)
                    if (promoCode.isNotBlank()) add(BilingualRtlFormatting.isolateCode(promoCode.trim()))
                }.joinToString(" · ")
            }
            TextButton(
                onClick = { discountDialogOpen = true },
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                modifier = Modifier.fillMaxWidth().touchTarget().testTag(PosTestTags.REGISTER_DISCOUNT_TOGGLE),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        posText(Res.string.pos_register_r2_discount_promo_section_en, Res.string.pos_register_r2_discount_promo_section_ar),
                        style = MaterialTheme.typography.labelLarge,
                        color = PrimaryEmerald,
                    )
                    Text(
                        activeSummary.ifEmpty { "+" },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PrimaryEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    val ticketFooter: @Composable () -> Unit = {
        val provisionalSubtotalMinor = remember(cart, basketCurrency) {
            computeProvisionalBasketMinor(cart, basketCurrency)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HorizontalDivider(color = Outline)
            ticketDiscountTrigger()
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
                            formatMoneyGrouped(Money(basketCurrency, provisionalSubtotalMinor), language),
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
            val tokens = LocalUkkeraTokens.current
            Button(
                onClick = onPayCash,
                enabled = payEnabled,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.status.success.main,
                    contentColor = CheckoutInk,
                    disabledContainerColor = DisabledSurface,
                    disabledContentColor = DisabledText,
                ),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).touchTarget()
                    .spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_CASH)
                    .testTag(PosTestTags.REGISTER_PAY_CASH_BUTTON),
            ) {
                PosIcon(
                    Glyph.WALLET,
                    tint = if (payEnabled) CheckoutInk else DisabledText,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    posText(Res.string.pos_register_pay_cash_en, Res.string.pos_register_pay_cash_ar),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (onHoldTicket != null) {
                val holdEnabled = cart.isNotEmpty() && !busy
                val payCardLabel = posText(
                    Res.string.pos_register_pay_card_external_en,
                    Res.string.pos_register_pay_card_external_ar,
                )
                val holdParkLabel = posText(
                    Res.string.pos_register_r2_hold_park_en,
                    Res.string.pos_register_r2_hold_park_ar,
                )
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth < 360.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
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
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).touchTarget()
                        .spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_CARD)
                        .testTag(PosTestTags.REGISTER_PAY_CARD_BUTTON),
                            ) {
                                Text(
                                    payCardLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = onHoldTicket,
                                enabled = holdEnabled,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Outline),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = SurfaceSubtle,
                                    contentColor = TextPrimary,
                                    disabledContainerColor = DisabledSurface,
                                    disabledContentColor = DisabledText,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).touchTarget()
                                    .spotlightAnchor(TrainingAnchorIds.CASHIER_HOLD)
                                    .testTag(PosTestTags.REGISTER_HOLD_TICKET_BUTTON),
                            ) {
                                Text(
                                    holdParkLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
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
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1.3f).heightIn(min = 48.dp).touchTarget()
                                    .spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_CARD)
                                    .testTag(PosTestTags.REGISTER_PAY_CARD_BUTTON),
                            ) {
                                Text(
                                    payCardLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = onHoldTicket,
                                enabled = holdEnabled,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Outline),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = SurfaceSubtle,
                                    contentColor = TextPrimary,
                                    disabledContainerColor = DisabledSurface,
                                    disabledContentColor = DisabledText,
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).touchTarget()
                                    .spotlightAnchor(TrainingAnchorIds.CASHIER_HOLD)
                                    .testTag(PosTestTags.REGISTER_HOLD_TICKET_BUTTON),
                            ) {
                                Text(
                                    holdParkLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else {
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
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).touchTarget()
                        .spotlightAnchor(TrainingAnchorIds.CASHIER_PAY_CARD)
                        .testTag(PosTestTags.REGISTER_PAY_CARD_BUTTON),
                ) {
                    Text(
                        posText(Res.string.pos_register_pay_card_external_en, Res.string.pos_register_pay_card_external_ar),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }

    Surface(
        modifier = modifier,
        color = SurfaceWhite,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 2.dp,
    ) {
        if (compactScrollable) {
            // Single cohesive scrollable list on compact phones so error banners and channel chips
            // never compress line-item steppers or crush the Pay Cash / Pay Card CTAs (#866).
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "ticket-header", contentType = "ticket-header") { ticketHeader() }
                if (channels.size > 1) {
                    item(key = "ticket-channels", contentType = "ticket-channels") { ticketChannels() }
                }
                item(key = "ticket-top-divider", contentType = "ticket-divider") { HorizontalDivider(color = Outline) }
                if (cart.isEmpty()) {
                    item(key = "ticket-empty", contentType = "ticket-empty") { ticketEmpty(Modifier) }
                } else {
                    items(cart, key = { it.lineKey.value }, contentType = { "ticket-line" }) { item ->
                        val parsedSerial = if (item.serialTracked) {
                            item.serialId.trim().takeIf { it.isNotEmpty() }?.let { runCatching { DomainId(it) }.getOrNull() }
                        } else null
                        RegisterTicketItemRow(
                            item = item,
                            basketCurrency = basketCurrency,
                            busy = busy,
                            multiSerialCount = serialCountsBySku[item.skuRef.id] ?: 1,
                            serialOrdinal = serialOrdinalByLineKey[item.lineKey] ?: 1,
                            isDuplicateSerial = parsedSerial != null && parsedSerial in duplicateSerialIds,
                            hasSerialChoices = availableSerialChoices[item.skuRef.id].orEmpty().isNotEmpty(),
                            onStepQty = onStepQty,
                            onEditQty = onEditQty,
                            onRemove = onRemove,
                            onSerialIdChange = onSerialIdChange,
                            onConversionSelect = onConversionSelect,
                            onAddAnotherSerialUnit = onAddAnotherSerialUnit,
                            onOpenSerialPicker = { serialPickerLineKey = item.lineKey },
                        )
                    }
                }
                item(key = "ticket-footer", contentType = "ticket-footer") { ticketFooter() }
            }
        } else {
            // Keep header pinned at top and compact totals/pay/discount trigger pinned at bottom;
            // Discount / Promo edits open in a clean modal dialog so active cart lines and empty
            // state never clip or slice on 1440x900 / 1366x768 desktop displays (#871).
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ticketHeader()
                HorizontalDivider(color = Outline)
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (channels.size > 1) {
                        item(key = "ticket-channels", contentType = "ticket-channels") { ticketChannels() }
                    }
                    if (cart.isEmpty()) {
                        item(key = "ticket-empty", contentType = "ticket-empty") {
                            ticketEmpty(Modifier.fillMaxWidth().padding(vertical = 20.dp))
                        }
                    } else {
                        items(cart, key = { it.lineKey.value }, contentType = { "ticket-line" }) { item ->
                            val parsedSerial = if (item.serialTracked) {
                                item.serialId.trim().takeIf { it.isNotEmpty() }?.let { runCatching { DomainId(it) }.getOrNull() }
                            } else null
                            RegisterTicketItemRow(
                                item = item,
                                basketCurrency = basketCurrency,
                                busy = busy,
                                multiSerialCount = serialCountsBySku[item.skuRef.id] ?: 1,
                                serialOrdinal = serialOrdinalByLineKey[item.lineKey] ?: 1,
                                isDuplicateSerial = parsedSerial != null && parsedSerial in duplicateSerialIds,
                                hasSerialChoices = availableSerialChoices[item.skuRef.id].orEmpty().isNotEmpty(),
                                onStepQty = onStepQty,
                                onEditQty = onEditQty,
                                onRemove = onRemove,
                                onSerialIdChange = onSerialIdChange,
                                onConversionSelect = onConversionSelect,
                                onAddAnotherSerialUnit = onAddAnotherSerialUnit,
                                onOpenSerialPicker = { serialPickerLineKey = item.lineKey },
                            )
                        }
                    }
                }
                ticketFooter()
            }
        }
    }

    val activeSerialItem = serialPickerLineKey?.let { key -> cart.firstOrNull { it.lineKey == key } }
    if (activeSerialItem != null && onSerialIdChange != null) {
        val serialOptions = remember(activeSerialItem, availableSerialChoices, language) {
            availableSerialChoices[activeSerialItem.skuRef.id].orEmpty().map { choice ->
                PosPickerOption(
                    id = choice.code,
                    value = choice.code,
                    title = language.text(choice.label),
                    subtitle = choice.code,
                )
            }
        }
        PosSearchablePickerSheet(
            visible = true,
            title = posText(Res.string.pos_w12_b2_choose_serial_title_en, Res.string.pos_w12_b2_choose_serial_title_ar),
            subtitle = language.text(activeSerialItem.title),
            options = serialOptions,
            selectedIds = activeSerialItem.serialId.trim().takeIf { it.isNotEmpty() }?.let(::setOf) ?: emptySet(),
            onOptionClick = { opt ->
                onSerialIdChange(activeSerialItem.lineKey, opt.value)
                serialPickerLineKey = null
            },
            onDismissRequest = { serialPickerLineKey = null },
        )
    }
}

/** Standalone ticket line item row to minimize recompositions when other cart rows change. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegisterTicketItemRow(
    item: RegisterCartItem,
    basketCurrency: Currency,
    busy: Boolean,
    multiSerialCount: Int,
    serialOrdinal: Int,
    isDuplicateSerial: Boolean,
    hasSerialChoices: Boolean,
    onStepQty: (DomainId, Int) -> Unit,
    onEditQty: (DomainId, String) -> Unit,
    onRemove: (DomainId) -> Unit,
    onSerialIdChange: ((DomainId, String) -> Unit)?,
    onConversionSelect: ((DomainId, DomainId?) -> Unit)?,
    onAddAnotherSerialUnit: ((DomainId) -> Unit)?,
    onOpenSerialPicker: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val focusManager = LocalFocusManager.current
    val itemCurrency = remember(item.unitPrice, basketCurrency) {
        if (hasExplicitCurrencyToken(item.unitPrice)) extractCurrencyFromLocalText(item.unitPrice) else basketCurrency
    }
    val unitMinor = remember(item.unitPrice, itemCurrency) {
        extractEgpMinorFromLocalText(item.unitPrice, itemCurrency)
    }
    val extendedLineMinor = remember(item.quantity, item.unitPrice, itemCurrency) {
        computeExtendedLineMinorFromUnitPrice(item.quantity, item.unitPrice, itemCurrency)
    }
    val unitCalcText = remember(item.quantity, unitMinor, extendedLineMinor, itemCurrency, language) {
        if (unitMinor != null && extendedLineMinor != null) {
            formatUnitCalculationForLocale(item.quantity, unitMinor, language, itemCurrency)
        } else {
            null
        }
    }
    val extendedLineText = remember(extendedLineMinor, itemCurrency, item.unitPrice, language) {
        when {
            extendedLineMinor != null -> formatMoneyGrouped(Money(itemCurrency, extendedLineMinor), language)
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
    Column {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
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
                        color = TextPrimary,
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
                    color = SurfaceSubtle,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Outline),
                ) {
                    val itemName = language.text(item.title)
                    val decreaseDesc = posText(Res.string.pos_register_decrease_qty_for_en, Res.string.pos_register_decrease_qty_for_ar, itemName)
                    val quantityDesc = posText(Res.string.pos_register_quantity_for_en, Res.string.pos_register_quantity_for_ar, itemName)
                    val increaseDesc = posText(Res.string.pos_register_increase_qty_for_en, Res.string.pos_register_increase_qty_for_ar, itemName)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { onStepQty(item.lineKey, -1) },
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
                            onValueChange = { onEditQty(item.lineKey, it) },
                            enabled = !busy,
                            readOnly = item.serialTracked,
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
                            onClick = { onStepQty(item.lineKey, +1) },
                            enabled = !busy && !item.serialTracked,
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
                if (item.serialTracked && onAddAnotherSerialUnit != null) {
                    OutlinedButton(
                        onClick = { onAddAnotherSerialUnit(item.lineKey) },
                        enabled = !busy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, PrimaryEmerald),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = SurfaceWhite,
                            contentColor = PrimaryEmerald,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.touchTarget(),
                    ) {
                        Text(
                            posText(
                                Res.string.pos_register_r2_add_serial_unit_en,
                                Res.string.pos_register_r2_add_serial_unit_ar,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { onRemove(item.lineKey) },
                    enabled = !busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = Muted),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_register_remove_en, Res.string.pos_register_remove_ar), style = MaterialTheme.typography.labelMedium) }
            }
            if (item.serialTracked && onSerialIdChange != null) {
                val trimmedSerial = item.serialId.trim()
                val parsedSerial = remember(trimmedSerial) {
                    if (trimmedSerial.isNotEmpty()) {
                        runCatching { DomainId(trimmedSerial) }.getOrNull()
                    } else {
                        null
                    }
                }
                val isBlankSerial = trimmedSerial.isEmpty()
                val isInvalidSerial = trimmedSerial.isNotEmpty() && parsedSerial == null
                val serialHasError = isBlankSerial || isInvalidSerial || isDuplicateSerial
                val badgeLabel = if (multiSerialCount > 1) {
                    posText(
                        Res.string.pos_register_r2_serial_badge_numbered_en,
                        Res.string.pos_register_r2_serial_badge_numbered_ar,
                        language.digits(serialOrdinal.toString()),
                    )
                } else {
                    posText(
                        Res.string.pos_register_r2_serial_badge_en,
                        Res.string.pos_register_r2_serial_badge_ar,
                    )
                }
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(
                            text = badgeLabel,
                            info = !serialHasError,
                            caution = serialHasError,
                        )
                        OutlinedTextField(
                            value = item.serialId,
                            onValueChange = { raw ->
                                val cleaned = raw.replace("\r", "").replace("\n", "").trim()
                                onSerialIdChange(item.lineKey, cleaned)
                            },
                            enabled = !busy,
                            singleLine = true,
                            isError = serialHasError,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceWhite,
                                unfocusedContainerColor = SurfaceWhite,
                                focusedBorderColor = PrimaryEmerald,
                                unfocusedBorderColor = Outline,
                            ),
                            label = {
                                Text(
                                    posText(
                                        Res.string.pos_w12_b2_serial_scan_or_pick_en,
                                        Res.string.pos_w12_b2_serial_scan_or_pick_ar,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            placeholder = {
                                Text(
                                    posText(
                                        Res.string.pos_w12_b2_serial_placeholder_en,
                                        Res.string.pos_w12_b2_serial_placeholder_ar,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted, size = 18.dp) },
                            trailingIcon = if (item.serialId.isNotEmpty() && !busy) {
                                {
                                    IconButton(
                                        onClick = { onSerialIdChange(item.lineKey, "") },
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        PosIcon(
                                            glyph = Glyph.CLOSE,
                                            description = posText(Res.string.pos_w12_b2_clear_input_en, Res.string.pos_w12_b2_clear_input_ar),
                                            tint = Muted,
                                            size = 16.dp,
                                        )
                                    }
                                }
                            } else null,
                            supportingText = when {
                                isBlankSerial -> ({
                                    Text(
                                        posText(
                                            Res.string.pos_register_r2_serial_hint_required_en,
                                            Res.string.pos_register_r2_serial_hint_required_ar,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ErrorText,
                                    )
                                })
                                isInvalidSerial -> ({
                                    Text(
                                        posText(
                                            Res.string.pos_register_r2_serial_hint_invalid_en,
                                            Res.string.pos_register_r2_serial_hint_invalid_ar,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ErrorText,
                                    )
                                })
                                isDuplicateSerial -> ({
                                    Text(
                                        posText(
                                            Res.string.pos_register_r2_serial_hint_duplicate_en,
                                            Res.string.pos_register_r2_serial_hint_duplicate_ar,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ErrorText,
                                    )
                                })
                                else -> null
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            textStyle = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (hasSerialChoices) {
                        OutlinedButton(
                            onClick = onOpenSerialPicker,
                            enabled = !busy,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.touchTarget(),
                        ) {
                            PosIcon(Glyph.SEARCH, tint = PrimaryEmerald, size = 16.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                posText(Res.string.pos_w12_b2_choose_serial_en, Res.string.pos_w12_b2_choose_serial_ar),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
            if (item.availableConversions.isNotEmpty() && onConversionSelect != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PosChip(
                        selected = item.selectedConversionId == null,
                        enabled = !busy,
                        onClick = { onConversionSelect(item.lineKey, null) },
                        label = posText(Res.string.pos_register_r2_unit_base_en, Res.string.pos_register_r2_unit_base_ar),
                    )
                    item.availableConversions.forEach { conv ->
                        PosChip(
                            selected = item.selectedConversionId == conv.conversionId,
                            enabled = !busy,
                            onClick = { onConversionSelect(item.lineKey, conv.conversionId) },
                            label = posText(
                                Res.string.pos_register_r2_unit_pack_en,
                                Res.string.pos_register_r2_unit_pack_ar,
                                conv.rateDisplay,
                            ),
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = Outline)
    }
}

private val saleReprintDispatchScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** Inline marked-reprint action for completed paid sales in Orders or Advanced Checkout. */
@Composable
internal fun SaleReprintActionRow(
    record: LocalRecord,
    branchName: String?,
    actorName: String?,
    peripherals: com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway,
    action: @Composable (String, Boolean, () -> Unit) -> Unit = { label, enabled, print ->
        OutlinedButton(onClick = print, enabled = enabled, modifier = Modifier.touchTarget()) { Text(label) }
    },
) {
    val language = LocalAppLanguage.current
    var reprintCount by remember(record.reference.id) { mutableIntStateOf(0) }
    var busy by remember(record.reference.id) { mutableStateOf(false) }
    var status by remember(record.reference.id) { mutableStateOf<LocalReceiptDispatchStatus?>(null) }
    val mounted = remember(record.reference.id) { mutableStateOf(true) }
    DisposableEffect(record.reference.id) {
        mounted.value = true
        onDispose { mounted.value = false }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val label = if (reprintCount == 0) {
            posText(Res.string.pos_register_reprint_receipt_en, Res.string.pos_register_reprint_receipt_ar)
        } else {
            posText(
                Res.string.pos_register_reprint_receipt_b0a370_en,
                Res.string.pos_register_reprint_receipt_b0a370_ar,
                language.digits((reprintCount + 1).toString()),
            )
        }
        action(label, !busy) {
            if (!busy) {
                busy = true
                val nextSeq = reprintCount + 1
                saleReprintDispatchScope.launch {
                    val dispatched = try {
                        val summary = LocalSaleReceiptPrinter.buildReceiptSummaryFromRecord(
                            record = record,
                            branchName = branchName,
                            cashierName = actorName,
                        )
                        LocalSaleReceiptPrinter.dispatchSaleReceipt(
                            gateway = peripherals,
                            summary = summary,
                            isReprint = true,
                            reprintSequence = nextSeq,
                        )
                    } catch (_: Exception) {
                        null
                    }
                    val applyResult = {
                        if (mounted.value) {
                            if (dispatched != null) {
                                status = dispatched
                                if (dispatched is LocalReceiptDispatchStatus.Dispatched) {
                                    reprintCount = nextSeq
                                }
                            }
                            busy = false
                        }
                    }
                    try {
                        withContext(Dispatchers.Main.immediate) { applyResult() }
                    } catch (_: IllegalStateException) {
                        applyResult()
                    }
                }
            }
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
            Notice(noticeText, caution = feedback.caution, code = "POS-REG-006", screen = "register.ticket.components")
        }
    }
}

internal const val CASHIER_HEADER_WIDE_BREAKPOINT_DP: Float = 640f

internal fun cashierRegisterUsesWideHeader(availableWidthDp: Float, fontScale: Float): Boolean =
    availableWidthDp / fontScale.coerceAtLeast(1f) >= CASHIER_HEADER_WIDE_BREAKPOINT_DP

@Composable
internal fun CashierRegisterHeader(
    wideHeader: Boolean,
    busy: Boolean,
    onRefresh: () -> Unit = {},
    onOpenAdvanced: () -> Unit = {},
    saleCompleted: Boolean = false,
    hasPendingRecovery: Boolean = false,
    readProblem: LocalServiceProblem? = null,
    sessionProblem: LocalServiceProblem? = null,
    parkedCount: Int = 0,
    onOpenParked: (() -> Unit)? = null,
    onResolvePending: (() -> Unit)? = null,
) {
    val language = LocalAppLanguage.current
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
    val parkedCountArg = language.digits(parkedCount.toString())
    val headerActions: @Composable () -> Unit = {
        if (onOpenParked != null && parkedCount > 0) {
            PosTopBarPillButton(
                text = posText(Res.string.pos_register_r2_parked_count_en, Res.string.pos_register_r2_parked_count_ar, parkedCountArg),
                onClick = onOpenParked,
                enabled = !busy,
                modifier = Modifier
                    .spotlightAnchor(TrainingAnchorIds.CASHIER_PARKED)
                    .testTag(PosTestTags.REGISTER_PARKED_TICKETS_BUTTON),
            )
        }
        LiveSyncStatusPill(
            readProblem = readProblem,
            sessionProblem = sessionProblem,
            working = busy,
            onlineText = syncLabel,
            onlineInfo = busy,
        )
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
                onClick = onResolvePending ?: onOpenAdvanced,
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
            headerActions()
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
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                headerActions()
            }
        }
    }
}
