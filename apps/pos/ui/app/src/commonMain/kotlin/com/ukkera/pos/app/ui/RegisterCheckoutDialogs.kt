package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.app.peripherals.LocalReceiptDispatchStatus
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.app.resources.*

private const val TERMINAL_PRESET_NONE = "__NONE__"
private const val TERMINAL_PRESET_MAIN = "Main Terminal"
private const val TERMINAL_PRESET_COUNTER_2 = "Counter 2 Terminal"
private const val TERMINAL_PRESET_MOBILE = "Mobile Card Reader"
private const val TERMINAL_PRESET_CUSTOM = "__CUSTOM__"
private const val PAYMENT_MODE_SPLIT = "SPLIT"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegisterPaymentConfirmationDialog(
    confirm: RegisterPhase.ConfirmPayment,
    errorBanner: RegisterErrorBanner? = null,
    onOpenAdvanced: ((splitCashMinor: Long?) -> Unit)? = null,
    onDismiss: () -> Unit,
    onCommit: (methodCode: String, tenderedMinor: Long, tenderId: String?, terminal: String, extRef: String) -> Unit,
) {
    val language = LocalAppLanguage.current
    val currency = confirm.currency

    val scalars = remember(confirm.atomicForm) {
        confirm.atomicForm.fields.filterIsInstance<LocalFormField.Scalar>()
    }
    val methods = remember(scalars) {
        scalars.firstOrNull { it.field == LocalField.PAYMENT_METHOD }?.choices
            ?: listOf(LocalChoice("CASH", posLocalText(Res.string.pos_register_cash_en, Res.string.pos_register_cash_ar)))
    }
    val externalTenders = remember(scalars) {
        scalars.firstOrNull { it.field == LocalField.TENDER_ID }?.choices.orEmpty()
    }
    val terminalField = remember(scalars) { scalars.firstOrNull { it.field == LocalField.PAYMENT_TERMINAL } }
    val referenceField = remember(scalars) { scalars.firstOrNull { it.field == LocalField.EXTERNAL_REFERENCE } }
    var method by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf(confirm.initialMethod) }
    var tenderedText by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod, currency, language) {
        mutableStateOf(formatTenderInputForLocale(confirm.payableMinor, language, currency))
    }
    var splitCashText by remember(confirm.orderId, confirm.payableMinor, currency, language) {
        val defaultCashHalf = (confirm.payableMinor / 2L).coerceAtLeast(0L)
        mutableStateOf(formatTenderInputForLocale(defaultCashHalf, language, currency))
    }
    var selectedTenderId by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf(externalTenders.firstOrNull()?.code) }
    val selectedTenderChoice = externalTenders.firstOrNull { it.code == selectedTenderId }
    val requiresTerminal = (selectedTenderChoice?.requiresTerminal == true) || (terminalField?.required == true)
    val requiresReference = (selectedTenderChoice?.requiresReference == true) || (referenceField?.required == true)

    var selectedTerminalPreset by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod, requiresTerminal) {
        mutableStateOf(if (requiresTerminal) TERMINAL_PRESET_MAIN else TERMINAL_PRESET_NONE)
    }
    var customTerminal by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf("") }
    var externalRef by remember(confirm.orderId, confirm.payableMinor, confirm.initialMethod) { mutableStateOf("") }

    val effectiveTerminal = when (selectedTerminalPreset) {
        TERMINAL_PRESET_NONE -> ""
        TERMINAL_PRESET_CUSTOM -> customTerminal.trim()
        else -> selectedTerminalPreset
    }
    val terminalValid = !requiresTerminal || effectiveTerminal.isNotBlank()
    val referenceValid = !requiresReference || externalRef.isNotBlank()

    val tenderedMinor = parseMoneyMinor(tenderedText, currency)
    val splitCashMinor = parseMoneyMinor(splitCashText, currency)
    val splitCashValid = splitCashMinor != null && splitCashMinor in 0L..confirm.payableMinor
    val splitRemainingMinor = if (splitCashValid) {
        (confirm.payableMinor - splitCashMinor).coerceAtLeast(0L)
    } else {
        confirm.payableMinor
    }
    val isSplitMode = confirm.requiresPayment && method == PAYMENT_MODE_SPLIT && onOpenAdvanced != null
    val cashSufficient = !confirm.requiresPayment || method != "CASH" || (tenderedMinor != null && tenderedMinor >= confirm.payableMinor)
    val externalReady = !confirm.requiresPayment || method != "EXTERNAL" ||
        (!selectedTenderId.isNullOrBlank() && terminalValid && referenceValid)
    val changeMinor = if (confirm.requiresPayment && method == "CASH" && tenderedMinor != null && tenderedMinor > confirm.payableMinor) {
        tenderedMinor - confirm.payableMinor
    } else 0L

    val terminalNoneLabel = posText(Res.string.pos_w12_b2_terminal_none_en, Res.string.pos_w12_b2_terminal_none_ar)
    val terminalMainLabel = posText(Res.string.pos_w12_b2_terminal_main_en, Res.string.pos_w12_b2_terminal_main_ar)
    val terminalCounter2Label = posText(Res.string.pos_w12_b2_terminal_counter_2_en, Res.string.pos_w12_b2_terminal_counter_2_ar)
    val terminalMobileLabel = posText(Res.string.pos_w12_b2_terminal_mobile_en, Res.string.pos_w12_b2_terminal_mobile_ar)
    val terminalCustomLabel = posText(Res.string.pos_w12_b2_terminal_custom_en, Res.string.pos_w12_b2_terminal_custom_ar)
    val terminalOptions = remember(
        requiresTerminal,
        terminalNoneLabel,
        terminalMainLabel,
        terminalCounter2Label,
        terminalMobileLabel,
        terminalCustomLabel,
    ) {
        buildList {
            if (!requiresTerminal) {
                add(PosDropdownOption(value = TERMINAL_PRESET_NONE, label = terminalNoneLabel))
            }
            add(PosDropdownOption(value = TERMINAL_PRESET_MAIN, label = terminalMainLabel))
            add(PosDropdownOption(value = TERMINAL_PRESET_COUNTER_2, label = terminalCounter2Label))
            add(PosDropdownOption(value = TERMINAL_PRESET_MOBILE, label = terminalMobileLabel))
            add(PosDropdownOption(value = TERMINAL_PRESET_CUSTOM, label = terminalCustomLabel))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                posText(Res.string.pos_register_confirm_payment_en, Res.string.pos_register_confirm_payment_ar),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (errorBanner != null) {
                    RegisterErrorNotice(errorBanner, language)
                }
                val beforeDiscountVal = remember(confirm.orderRecord) {
                    confirm.orderRecord?.values?.firstOrNull {
                        it.label.english.contains("before discount", ignoreCase = true)
                    }?.value
                }
                val advertisedDiscountVal = remember(confirm.orderRecord) {
                    confirm.orderRecord?.values?.firstOrNull {
                        val en = it.label.english.lowercase()
                        en.contains("advertised discount") || en == "discount"
                    }?.value
                }
                val discountMinor = remember(advertisedDiscountVal, currency) {
                    extractEgpMinorFromLocalText(advertisedDiscountVal, currency) ?: 0L
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SuccessSurface,
                    border = BorderStroke(1.dp, SuccessBorder),
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (discountMinor > 0L && beforeDiscountVal != null && advertisedDiscountVal != null) {
                            TotalRow(
                                posResolvedText(language, Res.string.pos_register_r2_before_discount_en, Res.string.pos_register_r2_before_discount_ar),
                                formatAmountForLocale(language.text(beforeDiscountVal).ifBlank { beforeDiscountVal.english }, language),
                            )
                            TotalRow(
                                posResolvedText(language, Res.string.pos_register_r2_discount_applied_en, Res.string.pos_register_r2_discount_applied_ar),
                                "−${formatAmountForLocale(language.text(advertisedDiscountVal).ifBlank { advertisedDiscountVal.english }, language)}",
                            )
                            HorizontalDivider(color = SuccessBorder)
                            Text(
                                posText(Res.string.pos_register_r2_exact_payable_en, Res.string.pos_register_r2_exact_payable_ar),
                                style = MaterialTheme.typography.labelMedium,
                                color = CheckoutEmeraldText,
                            )
                        } else {
                            Text(posText(Res.string.pos_register_total_due_en, Res.string.pos_register_total_due_ar), style = MaterialTheme.typography.labelMedium, color = CheckoutEmeraldText)
                        }
                        Text(
                            formatMoneyGrouped(Money(currency, confirm.payableMinor), language),
                            style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                            color = CheckoutEmeraldText,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (!confirm.requiresPayment) {
                    Notice(
                        posText(Res.string.pos_register_no_payment_due_confirm_to_finalize_t_en, Res.string.pos_register_no_payment_due_confirm_to_finalize_t_ar, formatMoneyGrouped(Money(currency, 0L), language)),
                    )
                } else {
                    if (methods.size > 1 || onOpenAdvanced != null) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            methods.forEach { choice ->
                                PosChip(
                                    selected = method == choice.code,
                                    onClick = { method = choice.code },
                                    label = language.text(choice.label),
                                )
                            }
                            if (onOpenAdvanced != null) {
                                PosChip(
                                    selected = method == PAYMENT_MODE_SPLIT,
                                    onClick = { method = PAYMENT_MODE_SPLIT },
                                    label = posText(Res.string.pos_w12_b2_split_mode_en, Res.string.pos_w12_b2_split_mode_ar),
                                )
                            }
                        }
                    }
                    if (isSplitMode) {
                        PosMoneyField(
                            value = splitCashText,
                            onValueChange = { splitCashText = it.take(16) },
                            label = posText(Res.string.pos_w12_b2_split_cash_part_en, Res.string.pos_w12_b2_split_cash_part_ar),
                            currency = currency,
                            errorText = if (!splitCashValid) {
                                posText(
                                    Res.string.pos_register_enter_at_least_en,
                                    Res.string.pos_register_enter_at_least_ar,
                                    formatMoneyGrouped(Money(currency, 0L), language),
                                )
                            } else null,
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceSubtle,
                            border = BorderStroke(1.dp, Outline),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    posText(Res.string.pos_w12_b2_split_card_remaining_en, Res.string.pos_w12_b2_split_card_remaining_ar),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    formatMoneyGrouped(Money(currency, splitRemainingMinor), language),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = PrimaryEmerald,
                                )
                            }
                        }
                        Notice(
                            posText(Res.string.pos_w12_b2_split_guidance_en, Res.string.pos_w12_b2_split_guidance_ar),
                            info = true,
                        )
                    } else if (method == "CASH") {
                        val cashSupportingText: (@Composable () -> Unit)? = if (!cashSufficient) {
                            @Composable {
                                Text(
                                    posText(Res.string.pos_register_enter_at_least_en, Res.string.pos_register_enter_at_least_ar, formatMoneyGrouped(Money(currency, confirm.payableMinor), language)),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = ErrorText,
                                )
                            }
                        } else if (language == AppLanguage.ARABIC && tenderedMinor != null) {
                            @Composable {
                                Text(
                                    posText(
                                        Res.string.pos_register_cash_received_summary_en,
                                        Res.string.pos_register_cash_received_summary_ar,
                                        formatMoneyGrouped(Money(currency, tenderedMinor), language),
                                    ),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = Muted,
                                )
                            }
                        } else {
                            null
                        }
                        OutlinedTextField(
                            value = tenderedText,
                            onValueChange = { raw ->
                                tenderedText = raw.filter { ch ->
                                    ch in '0'..'9' || ch in '\u0660'..'\u0669' || ch in '\u06F0'..'\u06F9' || ch == '.' || ch == '٫'
                                }.take(16)
                            },
                            singleLine = true,
                            isError = !cashSufficient,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceWhite,
                                unfocusedContainerColor = SurfaceWhite,
                                focusedBorderColor = PrimaryEmerald,
                                unfocusedBorderColor = Outline,
                            ),
                            label = {
                                Text(
                                    posText(
                                        Res.string.pos_register_cash_received_currency_en,
                                        Res.string.pos_register_cash_received_currency_ar,
                                        language.currencyLabel(currency),
                                    ),
                                )
                            },
                            supportingText = cashSupportingText,
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                textDirection = TextDirection.Ltr,
                                fontFeatureSettings = "tnum",
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { tenderedText = formatTenderInputForLocale(confirm.payableMinor, language, currency) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Outline),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceSubtle, contentColor = TextPrimary),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(
                                    posText(Res.string.pos_register_exact_en, Res.string.pos_register_exact_ar),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                            val majorUnitMinor = pow10(currency.fractionDigits)
                            listOf(
                                (10L * majorUnitMinor) to "+${language.digits("10")}",
                                (20L * majorUnitMinor) to "+${language.digits("20")}",
                                (50L * majorUnitMinor) to "+${language.digits("50")}",
                                (100L * majorUnitMinor) to "+${language.digits("100")}",
                                (200L * majorUnitMinor) to "+${language.digits("200")}",
                            ).forEach { (addMinor, label) ->
                                OutlinedButton(
                                    onClick = {
                                        val base = tenderedMinor ?: confirm.payableMinor
                                        val next = (base + addMinor).coerceAtMost(Long.MAX_VALUE / 2L)
                                        tenderedText = formatTenderInputForLocale(next, language, currency)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Outline),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = PrimaryEmerald),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    // Explicit LTR direction prevents RTL reordering (+50 -> 50+) while keeping exact "+50" text semantics.
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            textDirection = TextDirection.Ltr,
                                            fontFeatureSettings = "tnum",
                                        ),
                                    )
                                }
                            }
                        }
                        if (cashSufficient && changeMinor > 0L) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CheckoutEmeraldSoft,
                                border = BorderStroke(1.5.dp, CheckoutEmerald),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        posText(Res.string.pos_register_change_due_en, Res.string.pos_register_change_due_ar),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = CheckoutEmeraldText,
                                    )
                                    Text(
                                        formatMoneyGrouped(Money(currency, changeMinor), language),
                                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = CheckoutEmeraldText,
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            posText(Res.string.pos_register_select_card_external_tender_en, Res.string.pos_register_select_card_external_tender_ar),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            externalTenders.forEach { choice ->
                                PosChip(
                                    selected = selectedTenderId == choice.code,
                                    onClick = { selectedTenderId = choice.code },
                                    label = language.text(choice.label),
                                )
                            }
                        }
                        PosDropdownField(
                            selected = selectedTerminalPreset,
                            options = terminalOptions,
                            onSelect = { selectedTerminalPreset = it },
                            label = if (requiresTerminal) {
                                posText(Res.string.pos_register_terminal_id_required_en, Res.string.pos_register_terminal_id_required_ar)
                            } else {
                                posText(Res.string.pos_w12_b2_terminal_select_en, Res.string.pos_w12_b2_terminal_select_ar)
                            },
                            errorText = if (requiresTerminal && effectiveTerminal.isBlank()) {
                                posText(Res.string.pos_register_field_required_en, Res.string.pos_register_field_required_ar)
                            } else null,
                        )
                        if (selectedTerminalPreset == TERMINAL_PRESET_CUSTOM) {
                            OutlinedTextField(
                                value = customTerminal,
                                onValueChange = { customTerminal = it.take(128) },
                                singleLine = true,
                                isError = requiresTerminal && customTerminal.isBlank(),
                                shape = RoundedCornerShape(12.dp),
                                label = {
                                    Text(
                                        if (requiresTerminal) posText(Res.string.pos_register_terminal_id_required_en, Res.string.pos_register_terminal_id_required_ar)
                                        else posText(Res.string.pos_register_terminal_id_optional_en, Res.string.pos_register_terminal_id_optional_ar),
                                    )
                                },
                                placeholder = {
                                    Text(posText(Res.string.pos_w12_b2_terminal_custom_placeholder_en, Res.string.pos_w12_b2_terminal_custom_placeholder_ar))
                                },
                                supportingText = if (requiresTerminal && customTerminal.isBlank()) ({
                                    Text(posText(Res.string.pos_register_field_required_en, Res.string.pos_register_field_required_ar), color = ErrorText)
                                }) else null,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        OutlinedTextField(
                            value = externalRef,
                            onValueChange = { externalRef = it.take(128) },
                            singleLine = true,
                            isError = requiresReference && externalRef.isBlank(),
                            shape = RoundedCornerShape(12.dp),
                            label = {
                                Text(
                                    if (requiresReference) posText(Res.string.pos_register_approval_reference_required_en, Res.string.pos_register_approval_reference_required_ar)
                                    else posText(Res.string.pos_register_approval_reference_optional_en, Res.string.pos_register_approval_reference_optional_ar),
                                )
                            },
                            supportingText = if (requiresReference && externalRef.isBlank()) ({
                                Text(posText(Res.string.pos_register_field_required_en, Res.string.pos_register_field_required_ar), color = ErrorText)
                            }) else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isSplitMode) {
                PosSuccessButton(
                    text = posText(Res.string.pos_w12_b2_continue_split_payment_en, Res.string.pos_w12_b2_continue_split_payment_ar),
                    onClick = { onOpenAdvanced.invoke(splitCashMinor) },
                    enabled = splitCashValid,
                    glyph = Glyph.CHECK,
                    modifier = Modifier.heightIn(min = 52.dp).testTag(PosTestTags.REGISTER_CONFIRM_PAYMENT_BUTTON),
                )
            } else {
                PosSuccessButton(
                    text = posText(Res.string.pos_register_complete_sale_en, Res.string.pos_register_complete_sale_ar),
                    onClick = {
                        val commitMethod = if (!confirm.requiresPayment) "NONE" else method
                        val paidMinor = if (commitMethod == "CASH") (tenderedMinor ?: confirm.payableMinor) else confirm.payableMinor
                        onCommit(commitMethod, paidMinor, selectedTenderId, effectiveTerminal, externalRef)
                    },
                    enabled = cashSufficient && externalReady,
                    glyph = Glyph.CHECK,
                    modifier = Modifier.heightIn(min = 52.dp).testTag(PosTestTags.REGISTER_CONFIRM_PAYMENT_BUTTON),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.touchTarget()) {
                Text(copy(Copy.CLOSE), color = Muted)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegisterCompletedReceiptCard(
    completed: RegisterPhase.Completed,
    onReprint: () -> Unit,
    onNewSale: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    val receipt = completed.receipt

    Surface(
        modifier = modifier,
        color = SurfaceWhite,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(color = CheckoutEmeraldSoft, shape = CircleShape) {
                        PosIcon(Glyph.CHECK, tint = CheckoutEmeraldDark, modifier = Modifier.padding(14.dp).size(28.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StatusPill(posText(Res.string.pos_register_sale_completed_en, Res.string.pos_register_sale_completed_ar))
                        CardHeading(
                            posText(Res.string.pos_register_receipt_en, Res.string.pos_register_receipt_ar, receipt.receiptNumber, BilingualRtlFormatting.isolateCode(receipt.receiptNumber)),
                            "${receipt.branchNameEn} · ${receipt.cashierName}",
                        )
                    }
                }
                Surface(
                    color = SuccessSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, SuccessBorder),
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(posText(Res.string.pos_register_total_en, Res.string.pos_register_total_ar), style = MaterialTheme.typography.titleMedium, color = CheckoutEmeraldText)
                            Text(
                                formatAmountForLocale(receipt.totalText, language),
                                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = CheckoutEmeraldText,
                            )
                        }
                        receipt.paidText?.let { TotalRow(posResolvedText(language, Res.string.pos_register_paid_en, Res.string.pos_register_paid_ar), formatAmountForLocale(it, language)) }
                        receipt.changeText?.let { TotalRow(posResolvedText(language, Res.string.pos_register_change_en, Res.string.pos_register_change_ar), formatAmountForLocale(it, language), prominent = true) }
                    }
                }
                if (receipt.lines.isNotEmpty()) {
                    val showLineAmounts = receipt.lines.all { line ->
                        val trimmed = line.amountText.trim()
                        trimmed.isNotEmpty() && trimmed != "—" && trimmed != "-"
                    }
                    Surface(
                        color = SurfaceSubtle,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Outline),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            receipt.lines.forEachIndexed { idx, line ->
                                val displayName = if (language == AppLanguage.ARABIC && !line.nameAr.isNullOrBlank()) line.nameAr else line.nameEn
                                val qtyDisplay = if (language == AppLanguage.ARABIC) {
                                    BilingualRtlFormatting.isolateCode(language.digits(line.quantityText.replace('.', '٫')))
                                } else {
                                    line.quantityText
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "$qtyDisplay × $displayName",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (showLineAmounts) {
                                        Text(
                                            formatAmountForLocale(line.amountText, language),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Medium,
                                            color = TextPrimary,
                                        )
                                    }
                                }
                                if (idx < receipt.lines.lastIndex) {
                                    HorizontalDivider(color = Outline)
                                }
                            }
                        }
                    }
                }
                PosFixedProgressSlot(visible = completed.hardwareBusy)
                if (completed.hardwareBusy) {
                    Text(
                        posText(Res.string.pos_register_sending_receipt_to_thermal_printer_en, Res.string.pos_register_sending_receipt_to_thermal_printer_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
                completed.hardwareStatus?.let { hw ->
                    val noticeText = when (hw) {
                        is LocalReceiptDispatchStatus.Dispatched -> when {
                            completed.reprintCount > 0 -> posResolvedText(language, Res.string.pos_register_receipt_copy_printed_en, Res.string.pos_register_receipt_copy_printed_ar, completed.reprintCount, language.digits(completed.reprintCount.toString()))
                            hw.drawerKicked -> posResolvedText(language, Res.string.pos_register_receipt_printed_cash_drawer_opened_en, Res.string.pos_register_receipt_printed_cash_drawer_opened_ar)
                            else -> posResolvedText(language, Res.string.pos_register_receipt_printed_en, Res.string.pos_register_receipt_printed_ar)
                        }
                        is LocalReceiptDispatchStatus.NotConfigured,
                        is LocalReceiptDispatchStatus.HardwareFault,
                        -> language.text(hw.message)
                    }
                    Notice(noticeText, caution = hw.caution, code = "POS-REG-004", screen = "register.checkout.dialogs")
                }
            }
            HorizontalDivider(color = Outline)
            Surface(color = SurfaceWhite) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_register_new_sale_en, Res.string.pos_register_new_sale_ar),
                        onClick = onNewSale,
                        glyph = Glyph.PLUS,
                        modifier = Modifier.heightIn(min = 52.dp).testTag(PosTestTags.REGISTER_NEW_SALE_BUTTON),
                    )
                    OutlinedButton(
                        onClick = onReprint,
                        enabled = !completed.hardwareBusy,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Outline),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceWhite, contentColor = TextPrimary),
                        modifier = Modifier.heightIn(min = 52.dp).touchTarget().testTag(PosTestTags.REGISTER_REPRINT_RECEIPT_BUTTON),
                    ) {
                        PosIcon(Glyph.PRINTER, tint = Muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (completed.reprintCount == 0) posText(Res.string.pos_register_reprint_receipt_en, Res.string.pos_register_reprint_receipt_ar)
                            else posText(Res.string.pos_register_reprint_receipt_b0a370_en, Res.string.pos_register_reprint_receipt_b0a370_ar, completed.reprintCount + 1),
                        )
                    }
                }
            }
        }
    }
}

internal fun parkedTicketLineCountLabel(count: Int, language: AppLanguage): String =
    when {
        count == 1 -> posResolvedText(
            language,
            Res.string.pos_register_r2_parked_single_line_en,
            Res.string.pos_register_r2_parked_single_line_ar,
        )
        count == 2 -> posResolvedText(
            language,
            Res.string.pos_register_r2_parked_lines_two_en,
            Res.string.pos_register_r2_parked_lines_two_ar,
            language.digits(count.toString()),
        )
        count % 100 in 3..10 -> posResolvedText(
            language,
            Res.string.pos_register_r2_parked_lines_count_en,
            Res.string.pos_register_r2_parked_lines_count_ar,
            language.digits(count.toString()),
        )
        else -> posResolvedText(
            language,
            Res.string.pos_register_r2_parked_lines_many_en,
            Res.string.pos_register_r2_parked_lines_many_ar,
            language.digits(count.toString()),
        )
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ParkedTicketsDialog(
    parkedTickets: List<ParkedRegisterTicket>,
    busy: Boolean,
    onResume: (DomainId) -> Unit,
    onDiscard: (DomainId) -> Unit,
    onDismiss: () -> Unit,
    defaultCurrency: Currency = Currency.EGP,
) {
    val language = LocalAppLanguage.current
    var pendingDiscardTicket by remember { mutableStateOf<Pair<DomainId, String>?>(null) }

    pendingDiscardTicket?.let { (ticketId, ticketDisplayLabel) ->
        AlertDialog(
            onDismissRequest = { pendingDiscardTicket = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    posText(Res.string.pos_w12_b2_discard_ticket_title_en, Res.string.pos_w12_b2_discard_ticket_title_ar),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
            },
            text = {
                Text(
                    posText(
                        Res.string.pos_w12_b2_discard_ticket_body_en,
                        Res.string.pos_w12_b2_discard_ticket_body_ar,
                        ticketDisplayLabel,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDiscardTicket = null
                        onDiscard(ticketId)
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ErrorText,
                        contentColor = SurfaceWhite,
                    ),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_w12_b2_confirm_discard_en, Res.string.pos_w12_b2_confirm_discard_ar))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDiscardTicket = null }, modifier = Modifier.touchTarget()) {
                    Text(copy(Copy.CLOSE), color = Muted)
                }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag(PosTestTags.REGISTER_PARKED_DIALOG),
        title = {
            Text(
                posText(Res.string.pos_register_r2_parked_tickets_title_en, Res.string.pos_register_r2_parked_tickets_title_ar),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        },
        text = {
            if (parkedTickets.isEmpty()) {
                Text(
                    posText(Res.string.pos_register_r2_parked_tickets_empty_en, Res.string.pos_register_r2_parked_tickets_empty_ar),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted,
                )
            } else {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    parkedTickets.forEach { ticket ->
                        key(ticket.id) {
                        val ticketCurrency = remember(ticket.cart, defaultCurrency) {
                            deriveBasketCurrency(ticket.cart, defaultCurrency)
                        }
                        val subtotalMinor = remember(ticket.cart, ticketCurrency) {
                            computeProvisionalBasketMinor(ticket.cart, ticketCurrency)
                        }
                        val lineCountText = parkedTicketLineCountLabel(ticket.cart.size, language)
                        val parkedAtDisplay = remember(ticket.parkedAtEpochMillis, language) {
                            formatDisplayDateTime(ticket.parkedAtEpochMillis, language)
                        }
                        val itemPreview = remember(ticket.cart, language) {
                            val firstTwo = when {
                                ticket.cart.isEmpty() -> ""
                                ticket.cart.size == 1 -> language.text(ticket.cart[0].title)
                                else -> posResolvedText(
                                    language,
                                    Res.string.pos_w12_b2_two_item_preview_en,
                                    Res.string.pos_w12_b2_two_item_preview_ar,
                                    language.text(ticket.cart[0].title),
                                    language.text(ticket.cart[1].title),
                                )
                            }
                            val extra = ticket.cart.size - 2
                            if (extra > 0) {
                                val moreLabel = posResolvedText(
                                    language,
                                    Res.string.pos_w12_b2_parked_more_items_en,
                                    Res.string.pos_w12_b2_parked_more_items_ar,
                                    language.digits(extra.toString()),
                                )
                                "$firstTwo $moreLabel"
                            } else {
                                firstTwo
                            }
                        }
                        val displayLabel = ticket.defaultSequenceNumber?.let { seq ->
                            posText(
                                Res.string.pos_register_r2_default_ticket_label_en,
                                Res.string.pos_register_r2_default_ticket_label_ar,
                                language.digits(seq.toString()),
                            )
                        } ?: ticket.label
                        Surface(
                            color = SurfaceSubtle,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Outline),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val channelLabel = when (ticket.channel.uppercase()) {
                                        "COUNTER" -> posText(Res.string.pos_register_r2_channel_counter_en, Res.string.pos_register_r2_channel_counter_ar)
                                        "TAKEAWAY" -> posText(Res.string.pos_register_r2_channel_takeaway_en, Res.string.pos_register_r2_channel_takeaway_ar)
                                        "DINE_IN" -> posText(Res.string.pos_register_r2_channel_dine_in_en, Res.string.pos_register_r2_channel_dine_in_ar)
                                        "DELIVERY" -> posText(Res.string.pos_register_r2_channel_delivery_en, Res.string.pos_register_r2_channel_delivery_ar)
                                        else -> ticket.channel
                                    }
                                    Text(
                                        displayLabel,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    StatusPill(text = channelLabel, info = true)
                                }
                                Text(
                                    posText(Res.string.pos_w12_b2_parked_at_en, Res.string.pos_w12_b2_parked_at_ar, parkedAtDisplay),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (itemPreview.isNotBlank()) {
                                    Text(
                                        itemPreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        lineCountText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                    if (subtotalMinor != null) {
                                        Text(
                                            formatMoneyGrouped(Money(ticketCurrency, subtotalMinor), language),
                                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            color = PrimaryEmerald,
                                        )
                                    }
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Button(
                                        onClick = { onResume(ticket.id) },
                                        enabled = !busy,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = PrimaryEmerald,
                                            contentColor = LocalUkkeraTokens.current.brand.actionOn,
                                        ),
                                        modifier = Modifier.weight(1f).touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_register_r2_resume_en, Res.string.pos_register_r2_resume_ar))
                                    }
                                    TextButton(
                                        onClick = { pendingDiscardTicket = ticket.id to displayLabel },
                                        enabled = !busy,
                                        colors = ButtonDefaults.textButtonColors(contentColor = ErrorText),
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        Text(posText(Res.string.pos_register_r2_discard_en, Res.string.pos_register_r2_discard_ar))
                                    }
                                }
                            }
                        }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.touchTarget()) {
                Text(copy(Copy.CLOSE), color = Muted)
            }
        },
    )
}

// --- Pure exact-decimal & receipt formatting helpers (ZERO floating-point math) ---
