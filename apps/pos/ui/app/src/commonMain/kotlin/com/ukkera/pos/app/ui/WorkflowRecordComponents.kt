package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalDraftValue
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalInputKind
import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalPricePreviewDraft
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.normalizeLocalDigits
import com.ukkera.pos.app.normalizeLocalNumber
import com.ukkera.pos.app.resources.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PricePreviewControls(draft: LocalPricePreviewDraft, enabled: Boolean, changeQuantity: (String) -> Unit,
                                 changeChannel: (String) -> Unit, preview: () -> Unit) {
    val language = LocalAppLanguage.current
    PosCard(padding = PaddingValues(18.dp)) {
        CardHeading(
            posText(Res.string.pos_workflow_read_only_price_preview_en, Res.string.pos_workflow_read_only_price_preview_ar),
            posText(Res.string.pos_workflow_choose_a_channel_and_exact_quantity_en, Res.string.pos_workflow_choose_a_channel_and_exact_quantity_ar),
        )
        IdentifierText(posText(Res.string.pos_workflow_sku_en, Res.string.pos_workflow_sku_ar), draft.controls.skuId.value)
        IdentifierText(posText(Res.string.pos_workflow_base_unit_quantity_scale_en, Res.string.pos_workflow_base_unit_quantity_scale_ar),
            "${draft.controls.unitId.value} · ${draft.controls.quantityScale}")
        val quantityError = if (draft.issue == LocalField.QUANTITY) copy(Copy.INPUT_INVALID) else null
        OutlinedTextField(value = draft.quantity, onValueChange = { if (it.length <= 32) changeQuantity(normalizeLocalNumber(it)) },
            enabled = enabled, singleLine = true, isError = quantityError != null,
            label = { Text(posText(Res.string.pos_workflow_exact_quantity_en, Res.string.pos_workflow_exact_quantity_ar)) },
            supportingText = { quantityError?.let { Text(it) } },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { preview() }),
            modifier = Modifier.fillMaxWidth().semantics { quantityError?.let { error(it) } })
        Text(posText(Res.string.pos_workflow_channel_en, Res.string.pos_workflow_channel_ar), style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("COUNTER" to posLocalText(Res.string.pos_food_counter_en, Res.string.pos_food_counter_ar), "DINE_IN" to posLocalText(Res.string.pos_workflow_dine_in_en, Res.string.pos_workflow_dine_in_ar),
                "TAKEAWAY" to posLocalText(Res.string.pos_food_takeaway_en, Res.string.pos_food_takeaway_ar), "DELIVERY" to posLocalText(Res.string.pos_food_delivery_en, Res.string.pos_food_delivery_ar)).forEach { (code, label) ->
                PosChip(
                    selected = draft.channel == code,
                    enabled = enabled,
                    onClick = { changeChannel(code) },
                    label = language.text(label),
                )
            }
        }
        if (draft.issue == LocalField.CHANNEL) Text(copy(Copy.INPUT_INVALID), color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        PosPrimaryButton(
            text = posText(Res.string.pos_workflow_preview_current_price_en, Res.string.pos_workflow_preview_current_price_ar),
            onClick = preview,
            enabled = enabled,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavedOperationCard(
    operation: LocalPendingOperation,
    canWork: Boolean,
    canReview: Boolean,
    lookup: () -> Unit,
    submit: () -> Unit,
    approve: () -> Unit,
    confirmRecorded: (() -> Unit)? = null,
) {
    val language = LocalAppLanguage.current
    val canConfirmRecorded = operation.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED &&
        operation.recordedDecision != null &&
        confirmRecorded != null
    PosCard(padding = PaddingValues(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(language.text(operation.label), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
            operation.recordedDecision?.let { decision ->
                StatusPill(
                    text = recordedStatus(decision),
                    error = decision == LocalRecordedDecision.REJECTED,
                    caution = decision == LocalRecordedDecision.RECORDED_ONLY,
                )
            }
        }
        Notice(copy(when (operation.phase) {
            LocalPendingPhase.STAGED -> Copy.SAVED_NOT_SUBMITTED
            LocalPendingPhase.DISPATCH_UNRESOLVED -> Copy.OPERATION_UNKNOWN
            LocalPendingPhase.RECORDED_UNACKNOWLEDGED -> Copy.RESULT_AWAITING_ACK
        }), caution = operation.phase == LocalPendingPhase.DISPATCH_UNRESOLVED, code = "POS-OPS-045", screen = "workflow.record.components")
        RecordValues(operation.listSummary())
        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b2_support_details_en, Res.string.pos_w12_b2_support_details_ar),
            initiallyExpanded = false,
        ) {
            IdentifierText(copy(Copy.OPERATION_ID), operation.operationId.value)
        }
        if (!canReview && operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED)
            Text(copy(Copy.SAVED_REVIEW_UNAVAILABLE), style = MaterialTheme.typography.bodySmall, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canConfirmRecorded) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_workflow_confirm_and_clear_en, Res.string.pos_workflow_confirm_and_clear_ar),
                    onClick = confirmRecorded,
                    enabled = canWork,
                    glyph = Glyph.CHECK,
                    modifier = Modifier.testTag(PosTestTags.SAVED_OP_CONFIRM_CLEAR_BUTTON),
                )
            }
            OutlinedButton(onClick = lookup, enabled = canWork, shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) { Text(copy(Copy.CHECK_OUTCOME)) }
            if (operation.actionApproval != null && operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED)
                OutlinedButton(onClick = approve, enabled = canWork && operation.summary.isNotEmpty(), shape = RoundedCornerShape(10.dp), modifier = Modifier.touchTarget()) {
                    Text(posText(Res.string.pos_workflow_review_original_approval_en, Res.string.pos_workflow_review_original_approval_ar))
                }
            if (operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED)
                PosPrimaryButton(text = copy(Copy.SAVED_SUBMIT), onClick = submit, enabled = canWork && canReview)
        }
    }
}

@Composable
internal fun IdentifierText(label: String, identifier: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        SelectionContainer {
            Text(
                identifier,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    textDirection = TextDirection.Ltr,
                ),
            )
        }
    }
}

@Composable
internal fun RecordContents(
    record: LocalRecord,
    selected: Boolean = false,
    actionHint: String? = null,
    collapseTechnicalIds: Boolean = false,
) {
    val language = LocalAppLanguage.current
    val rawTitle = language.text(record.title)
    val shortId = "#" + record.reference.id.value.take(8).uppercase()
    val humanizedBaseTitle = when {
        record.reference.kind == LocalRecordKind.ORDER &&
            (record.title.english.trim().equals("Local order", ignoreCase = true) ||
                record.title.arabic.trim() == "طلب محلي") -> {
            val payable = record.values.firstOrNull {
                it.label.english.equals("Exact payable", ignoreCase = true) ||
                    it.label.english.equals("Total", ignoreCase = true) ||
                    it.label.arabic == "المستحق الدقيق"
            }?.value?.let { formatLocalizedMoneyText(language.text(it), language) }
            val channel = record.values.firstOrNull {
                it.label.english.equals("Channel", ignoreCase = true) ||
                    it.label.arabic == "القناة"
            }?.value?.let { language.text(it) }
            val baseOrder = posText(
                Res.string.pos_w12_b4_order_card_title_en,
                Res.string.pos_w12_b4_order_card_title_ar,
                shortId,
            )
            val summary = payable ?: channel
            if (!summary.isNullOrBlank()) "$baseOrder · $summary" else baseOrder
        }
        collapseTechnicalIds &&
            (record.title.english.trim().equals("Stock item", ignoreCase = true) ||
                record.title.arabic.trim() == "صنف مخزون") -> "$rawTitle · $shortId"
        else -> rawTitle
    }
    val polishedTitle = if (language == AppLanguage.ARABIC) {
        humanizedBaseTitle
            .replace("المطالبة بمرتجع", "طلب إرجاع")
            .replace("مطالبة مرتجع", "طلب إرجاع")
    } else {
        humanizedBaseTitle
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val statusPillData = record.status?.let { status ->
            val humanized = humanizeRecordStatus(status.english, language)
            val pillLabel = if (language == AppLanguage.ARABIC &&
                humanized.label.equals(status.english.trim(), ignoreCase = true) &&
                status.arabic.isNotBlank()
            ) {
                status.arabic
            } else {
                humanized.label
            }
            Pair(pillLabel, humanized)
        }
        val stackHeader = statusPillData != null && statusPillData.first.length > 22
        if (stackHeader) {
            Text(
                isolateIdentifiersInRtl(polishedTitle, language),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.fillMaxWidth(),
            )
            val (pillLabel, humanized) = statusPillData
            StatusPill(
                text = pillLabel,
                caution = humanized.caution,
                error = humanized.error,
                info = humanized.info,
                maxLines = Int.MAX_VALUE,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    isolateIdentifiersInRtl(polishedTitle, language),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                statusPillData?.let { (pillLabel, humanized) ->
                    StatusPill(
                        text = pillLabel,
                        caution = humanized.caution,
                        error = humanized.error,
                        info = humanized.info,
                    )
                }
            }
        }
        if (collapseTechnicalIds) {
            val (technicalValues, primaryValues) = remember(record.values) {
                record.values.partition { isTechnicalRecordValue(it) }
            }
            if (primaryValues.isNotEmpty()) RecordValues(primaryValues)
            if (technicalValues.isNotEmpty()) {
                ExpandableDetailsSection(
                    title = posText(Res.string.pos_w12_b4_technical_ids_en, Res.string.pos_w12_b4_technical_ids_ar),
                    initiallyExpanded = false,
                ) {
                    RecordValues(technicalValues)
                }
            }
        } else {
            RecordValues(record.values)
        }
        if (selected || actionHint != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosIcon(Glyph.CHECK, tint = PrimaryEmerald, modifier = Modifier.size(16.dp))
                        Text(
                            posText(Res.string.pos_workflow_selected_en, Res.string.pos_workflow_selected_ar),
                            style = MaterialTheme.typography.labelMedium,
                            color = OnMint,
                        )
                    }
                } else if (actionHint != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            actionHint,
                            style = MaterialTheme.typography.labelLarge,
                            color = PrimaryEmerald,
                        )
                        PosIcon(Glyph.CHEVRON_RIGHT, tint = PrimaryEmerald, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

private val signedNumericPattern = Regex("""(?<![A-Za-z0-9_\u2066\u2067\u2068])[+\-\u2212]\s*[\d\u0660-\u0669\u06F0-\u06F9][0-9\u0660-\u0669\u06F0-\u06F9.,\u066B\u066C]*(?![\u2069])""")

private val decimalDotBetweenDigitsPattern = Regex("""(\d)\.(\d)""")

private val isoDateOrUuidPattern = Regex("""\d{4}-\d{2}-\d{2}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-""")

private val exactUuidPattern = Regex("""^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$""")

private fun isTechnicalRecordValue(entry: LocalRecordValue): Boolean {
    val raw = entry.value.english.trim()
    if (exactUuidPattern.matches(raw)) return true
    val label = entry.label.english.lowercase()
    return "storage revision" in label ||
        "quantity precision" in label ||
        "quantity scale" in label ||
        label == "sku id" ||
        label == "unit" ||
        label == "base unit"
}

private val INSTANT_TIMESTAMP_FIELDS: Set<LocalField> = setOf(
    LocalField.VALID_FROM,
    LocalField.VALID_UNTIL,
    LocalField.EXPIRY_AT,
    LocalField.OCCURRED_AT,
    LocalField.DELIVERY_OCCURRED_AT,
    LocalField.CUSTOMER_RECEIVED_AT,
    LocalField.CLAIMED_AT,
    LocalField.ASSERTED_RECEIVED_AT,
    LocalField.ORDINARY_INSPECTION_OCCURRED_AT,
)

@Composable
private fun standardTimezoneOptions(currentValue: String): List<PosDropdownOption<String>> {
    val presets = listOf(
        "Africa/Cairo" to posText(Res.string.pos_w12_b4_tz_cairo_en, Res.string.pos_w12_b4_tz_cairo_ar),
        "Asia/Riyadh" to posText(Res.string.pos_w12_b4_tz_riyadh_en, Res.string.pos_w12_b4_tz_riyadh_ar),
        "Asia/Dubai" to posText(Res.string.pos_w12_b4_tz_dubai_en, Res.string.pos_w12_b4_tz_dubai_ar),
        "Asia/Kuwait" to posText(Res.string.pos_w12_b4_tz_kuwait_en, Res.string.pos_w12_b4_tz_kuwait_ar),
        "Asia/Qatar" to posText(Res.string.pos_w12_b4_tz_qatar_en, Res.string.pos_w12_b4_tz_qatar_ar),
        "Asia/Bahrain" to posText(Res.string.pos_w12_b4_tz_bahrain_en, Res.string.pos_w12_b4_tz_bahrain_ar),
        "Asia/Amman" to posText(Res.string.pos_w12_b4_tz_amman_en, Res.string.pos_w12_b4_tz_amman_ar),
        "Asia/Beirut" to posText(Res.string.pos_w12_b4_tz_beirut_en, Res.string.pos_w12_b4_tz_beirut_ar),
        "Africa/Casablanca" to posText(Res.string.pos_w12_b4_tz_casablanca_en, Res.string.pos_w12_b4_tz_casablanca_ar),
        "Africa/Tunis" to posText(Res.string.pos_w12_b4_tz_tunis_en, Res.string.pos_w12_b4_tz_tunis_ar),
        "Europe/Istanbul" to posText(Res.string.pos_w12_b4_tz_istanbul_en, Res.string.pos_w12_b4_tz_istanbul_ar),
        "Europe/London" to posText(Res.string.pos_w12_b4_tz_london_en, Res.string.pos_w12_b4_tz_london_ar),
        "America/New_York" to posText(Res.string.pos_w12_b4_tz_new_york_en, Res.string.pos_w12_b4_tz_new_york_ar),
        "UTC" to posText(Res.string.pos_w12_b4_tz_utc_en, Res.string.pos_w12_b4_tz_utc_ar),
    )
    val base = presets.map { (zone, display) -> PosDropdownOption(value = zone, label = display) }
    val trimmed = currentValue.trim()
    return if (trimmed.isNotEmpty() && presets.none { it.first == trimmed }) {
        listOf(PosDropdownOption(value = trimmed, label = trimmed)) + base
    } else base
}

@Composable
internal fun RecordValues(values: List<LocalRecordValue>) {
    if (values.isEmpty()) return
    val language = LocalAppLanguage.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 520.dp && values.size >= 2) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                values.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        pair.forEach { entry ->
                            RecordValueCell(entry, language, Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                values.forEach { entry ->
                    RecordValueCell(entry, language, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun RecordValueCell(entry: LocalRecordValue, language: AppLanguage, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val displayLabel = if (entry.label.english.equals("Refund ceiling", ignoreCase = true)) {
            posText(Res.string.pos_workflow_maximum_refund_en, Res.string.pos_workflow_maximum_refund_ar)
        } else {
            language.text(entry.label)
        }
        Text(displayLabel, style = MaterialTheme.typography.labelMedium, color = Muted)
        val literal = entry.value.english == entry.value.arabic
        val rawValue = language.text(entry.value)
        val polishedValue = if (!literal && language == AppLanguage.ARABIC) {
            rawValue
                .replace("المطالبة بمرتجع", "طلب إرجاع")
                .replace("مطالبة مرتجع", "طلب إرجاع")
        } else {
            rawValue
        }
        val formatted = formatLocalizedMoneyText(polishedValue, language)
        val isFormattedMoney = isFormattedGroupedMoney(formatted)
        val localizedFormatted = if (!literal &&
            !isFormattedMoney &&
            language == AppLanguage.ARABIC &&
            formatted.any { it in '\u0600'..'\u06FF' } &&
            '#' !in formatted &&
            ':' !in formatted &&
            !formatted.any { it in 'A'..'Z' || it in 'a'..'z' } &&
            !isoDateOrUuidPattern.containsMatchIn(formatted) &&
            formatted.any { it in '0'..'9' }
        ) {
            language.digits(decimalDotBetweenDigitsPattern.replace(formatted, "$1\u066B$2"))
        } else {
            formatted
        }
        val trimmedValue = localizedFormatted.trimStart()
        val startsSignedNumeric = trimmedValue.isNotEmpty() &&
            (trimmedValue[0] == '-' || trimmedValue[0] == '+' || trimmedValue[0] == '\u2212') &&
            trimmedValue.any { it.isDigit() || it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' }
        val displayValue = when {
            isFormattedMoney -> formatted
            literal -> BilingualRtlFormatting.isolateCode(rawValue)
            language == AppLanguage.ARABIC && startsSignedNumeric -> BilingualRtlFormatting.isolateCode(localizedFormatted)
            language == AppLanguage.ARABIC && signedNumericPattern.containsMatchIn(localizedFormatted) ->
                signedNumericPattern.replace(localizedFormatted) { match -> BilingualRtlFormatting.isolateCode(match.value) }
            else -> localizedFormatted
        }
        // Display isolation only. Exact identifiers and serial codes are never normalized.
        Text(
            displayValue,
            color = TextPrimary,
            style = MaterialTheme.typography.bodyMedium.let { if (literal && !isFormattedMoney) it.copy(textDirection = TextDirection.Ltr) else it },
        )
    }
}

@Composable
internal fun ConfirmRow(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    ConfirmRow(label, checked, enabled, validationError = null, change)
}

@Composable
internal fun ConfirmRow(label: String, checked: Boolean, enabled: Boolean, validationError: String?,
    change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).touchTarget().semantics { validationError?.let { error(it) } }
        .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScalarEditor(field: LocalFormField.Scalar, input: LocalDraftValue, enabled: Boolean, isError: Boolean,
    chooseReference: () -> Unit, change: (LocalDraftValue) -> Unit) {
    val language = LocalAppLanguage.current
    val focusManager = LocalFocusManager.current
    val focus = remember(field.field) { FocusRequester() }
    val editable = enabled && !field.readOnly
    var choosing by remember(field.field) { mutableStateOf(false) }
    LaunchedEffect(enabled, field.readOnly) { if (!editable) choosing = false }
    val label = language.text(field.label)
    val validationError = if (isError) copy(Copy.INPUT_INVALID) else null
    when (field.kind) {
        LocalInputKind.CHECKBOX -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ConfirmRow(label, (input.selected as? LocalScalarValue.Flag)?.value ?: false, editable, validationError) {
                change(LocalDraftValue(selected = LocalScalarValue.Flag(it)))
            }
            validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            field.help?.let { Text(language.text(it), style = MaterialTheme.typography.bodySmall, color = Muted) }
        }
        LocalInputKind.DATE -> {
            val supporting = field.help?.let { language.text(it) } ?: if (!field.required) copy(Copy.OPTIONAL) else null
            PosDatePickerField(
                valueIso = input.text.ifBlank { null },
                onValueChange = { iso -> change(LocalDraftValue(iso.orEmpty())) },
                label = label + if (field.required) " *" else "",
                supportingText = supporting,
                errorText = validationError,
                enabled = editable,
                clearable = !field.required,
            )
        }
        LocalInputKind.CHOICE, LocalInputKind.REFERENCE, LocalInputKind.MULTI_CHOICE, LocalInputKind.MULTI_REFERENCE -> {
            val useDropdownChoice = field.referenceSource == null &&
                field.kind == LocalInputKind.CHOICE &&
                field.choices.size > 6
            val inlineChips = field.referenceSource == null &&
                ((field.kind == LocalInputKind.CHOICE && field.choices.size in 1..6) ||
                    (field.kind == LocalInputKind.MULTI_CHOICE && field.choices.size in 1..8))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (useDropdownChoice) {
                    val selectedCode = (input.selected as? LocalScalarValue.Choice)?.code
                    val dropdownOptions = remember(field.choices, language) {
                        field.choices.map { PosDropdownOption(value = it.code, label = language.text(it.label)) }
                    }
                    PosDropdownField(
                        selected = selectedCode,
                        options = dropdownOptions,
                        onSelect = { code -> change(LocalDraftValue(selected = LocalScalarValue.Choice(code))) },
                        label = label + if (field.required) " *" else "",
                        placeholder = copy(Copy.CHOOSE_VALUE),
                        supportingText = field.help?.let { language.text(it) },
                        errorText = validationError,
                        enabled = editable,
                    )
                    if (!field.required && selectedCode != null) {
                        TextButton(onClick = { change(LocalDraftValue()) }, enabled = editable, modifier = Modifier.touchTarget()) {
                            Text(posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar))
                        }
                    }
                } else {
                    Text(label + if (field.required) " *" else "", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    if (inlineChips) {
                        val multiple = field.kind == LocalInputKind.MULTI_CHOICE
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().semantics {
                                contentDescription = label
                                validationError?.let { error(it) }
                            },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            field.choices.forEach { choice ->
                                val isSelected = when (val value = input.selected) {
                                    is LocalScalarValue.Choice -> value.code == choice.code
                                    is LocalScalarValue.Choices -> choice.code in value.codes
                                    else -> false
                                }
                                PosChip(
                                    selected = isSelected,
                                    enabled = editable,
                                    onClick = {
                                        if (multiple) {
                                            val before = (input.selected as? LocalScalarValue.Choices)?.codes.orEmpty()
                                            val next = if (isSelected) before - choice.code else before + choice.code
                                            if (next.size <= 32) change(LocalDraftValue(selected = LocalScalarValue.Choices(next)))
                                        } else {
                                            if (isSelected && !field.required) change(LocalDraftValue())
                                            else change(LocalDraftValue(selected = LocalScalarValue.Choice(choice.code)))
                                        }
                                    },
                                    label = language.text(choice.label),
                                )
                            }
                        }
                    } else {
                        OutlinedButton(onClick = { if (field.referenceSource != null) chooseReference() else choosing = true }, enabled = editable,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().touchTarget().semantics {
                                contentDescription = label
                                validationError?.let { error(it) }
                            }) {
                            val chosen = selectedLabels(field, input).map(language::text)
                            Text(if (chosen.isEmpty()) copy(Copy.CHOOSE_VALUE) else chosen.joinToString(" · "))
                        }
                    }
                    validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    field.help?.let { Text(language.text(it), style = MaterialTheme.typography.bodySmall, color = Muted) }
                    if (field.referenceSource != null && !field.required && input.selected != null)
                        TextButton(onClick = { change(LocalDraftValue()) }, enabled = editable, modifier = Modifier.touchTarget()) {
                            Text(posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar))
                        }
                }
            }
            if (choosing) ScalarSelectionDialog(field, input, close = { choosing = false }, change = change)
        }
        else -> {
            val supporting = field.help?.let { language.text(it) } ?: if (!field.required) copy(Copy.OPTIONAL) else null
            if (field.field in INSTANT_TIMESTAMP_FIELDS && field.kind == LocalInputKind.TEXT) {
                PosDateTimePickerField(
                    valueIso = input.text.ifBlank { null },
                    onValueChange = { iso -> change(LocalDraftValue(iso.orEmpty())) },
                    label = label + if (field.required) " *" else "",
                    supportingText = supporting,
                    errorText = validationError,
                    enabled = editable,
                    allowNoExpiry = !field.required,
                    showNowChip = true,
                )
            } else if (field.field == LocalField.CLAIM_TIME_ZONE && field.kind == LocalInputKind.TEXT) {
                val tzOptions = standardTimezoneOptions(input.text)
                PosDropdownField(
                    selected = input.text.ifBlank { null },
                    options = tzOptions,
                    onSelect = { zone -> change(LocalDraftValue(zone)) },
                    label = label + if (field.required) " *" else "",
                    placeholder = copy(Copy.CHOOSE_VALUE),
                    supportingText = supporting,
                    errorText = validationError,
                    enabled = editable,
                )
            } else {
                LaunchedEffect(isError) { if (isError && editable) focus.requestFocus() }
                val numeric = field.kind in setOf(LocalInputKind.INTEGER, LocalInputKind.DECIMAL, LocalInputKind.IDENTIFIER)
                val machineCode = numeric || field.field in setOf(
                    LocalField.SERIAL_CODE,
                    LocalField.REASON,
                    LocalField.VARIANCE_REASON,
                    LocalField.SKU_CODE,
                    LocalField.BARCODE,
                    LocalField.CHARGE_CODE,
                    LocalField.TAX_CATEGORY,
                )
                OutlinedTextField(value = input.text, onValueChange = { raw ->
                    if (raw.length <= field.maximumCharacters) {
                        val normalized = when {
                            field.kind in setOf(LocalInputKind.INTEGER, LocalInputKind.DECIMAL) -> normalizeLocalNumber(raw)
                            field.field == LocalField.BARCODE -> normalizeLocalDigits(raw)
                            else -> raw
                        }
                        change(LocalDraftValue(normalized))
                    }
                },
                    enabled = enabled, readOnly = field.readOnly, shape = RoundedCornerShape(12.dp),
                    label = { Text(label + if (field.required) " *" else "") },
                    singleLine = field.kind != LocalInputKind.MULTILINE, minLines = if (field.kind == LocalInputKind.MULTILINE) 3 else 1,
                    isError = isError, supportingText = {
                        if (validationError != null) Text(validationError)
                        else field.help?.let { Text(language.text(it)) } ?: if (!field.required) Text(copy(Copy.OPTIONAL)) else Unit
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.let { if (machineCode) it.copy(textDirection = TextDirection.Ltr) else it },
                    keyboardOptions = KeyboardOptions(
                        capitalization = if (machineCode) KeyboardCapitalization.None else KeyboardCapitalization.Unspecified,
                        autoCorrectEnabled = if (machineCode) false else null,
                        keyboardType = when (field.kind) {
                            LocalInputKind.DECIMAL -> KeyboardType.Decimal
                            LocalInputKind.INTEGER -> KeyboardType.Number
                            else -> KeyboardType.Text
                        },
                        imeAction = if (field.kind == LocalInputKind.MULTILINE) ImeAction.Default else ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { validationError?.let { error(it) } })
            }
        }
    }
}

private fun selectedLabels(field: LocalFormField.Scalar, input: LocalDraftValue) = when (val selected = input.selected) {
    is LocalScalarValue.Choice -> field.choices.filter { it.code == selected.code }.map { it.label }
    is LocalScalarValue.Reference -> field.references.filter { it.reference == selected.value }.map { it.label }.ifEmpty {
        listOf(input.referenceLabel ?: posLocalText(Res.string.pos_workflow_s_en, Res.string.pos_workflow_s_ar, selected.value.id.value))
    }
    is LocalScalarValue.Choices -> field.choices.filter { it.code in selected.codes }.map { it.label }
    is LocalScalarValue.References -> if (field.field == LocalField.ARRIVAL_ORIGINAL_DOCUMENTS)
        selected.values.mapNotNull { reference -> field.references.singleOrNull { it.reference == reference }?.label }
    else field.references.filter { it.reference in selected.values }.map { it.label }
    else -> emptyList()
}

@Composable
private fun ScalarSelectionDialog(field: LocalFormField.Scalar, input: LocalDraftValue, close: () -> Unit, change: (LocalDraftValue) -> Unit) {
    val language = LocalAppLanguage.current
    var search by remember(field.field) { mutableStateOf("") }
    val multiple = field.kind == LocalInputKind.MULTI_CHOICE || field.kind == LocalInputKind.MULTI_REFERENCE
    val filteredChoices = remember(field.choices, search, language) {
        field.choices.filter { language.text(it.label).contains(search, ignoreCase = true) }
    }
    val filteredReferences = remember(field.references, search, language) {
        field.references.filter { language.text(it.label).contains(search, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = close,
        shape = RoundedCornerShape(20.dp),
        containerColor = SurfaceWhite,
        title = { Text(language.text(field.label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = search, onValueChange = { if (it.length <= 256) search = it }, singleLine = true,
                    label = { Text(copy(Copy.SELECTION_SEARCH)) }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(
                        filteredChoices,
                        key = { "choice-${it.code}" },
                        contentType = { "choice-chip" },
                    ) { choice ->
                        val selected = when (val value = input.selected) {
                            is LocalScalarValue.Choice -> value.code == choice.code
                            is LocalScalarValue.Choices -> choice.code in value.codes
                            else -> false
                        }
                        FilterChip(
                            selected = selected,
                            shape = RoundedCornerShape(10.dp),
                            colors = posFilterChipColors(),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = Outline,
                                selectedBorderColor = PrimaryEmerald,
                                borderWidth = 1.dp,
                                selectedBorderWidth = 1.5.dp,
                            ),
                            modifier = Modifier.fillMaxWidth().touchTarget(),
                            label = { Text(language.text(choice.label)) },
                            onClick = {
                                if (multiple) {
                                    val before = (input.selected as? LocalScalarValue.Choices)?.codes.orEmpty()
                                    val next = if (selected) before - choice.code else before + choice.code
                                    if (next.size <= 32) change(LocalDraftValue(selected = LocalScalarValue.Choices(next)))
                                } else { change(LocalDraftValue(selected = LocalScalarValue.Choice(choice.code))); close() }
                            },
                        )
                    }
                    items(
                        filteredReferences,
                        key = { "reference-${it.reference.kind}-${it.reference.id.value}-${it.reference.revision?.value}" },
                        contentType = { "reference-chip" },
                    ) { choice ->
                        val selected = when (val value = input.selected) {
                            is LocalScalarValue.Reference -> value.value == choice.reference
                            is LocalScalarValue.References -> choice.reference in value.values
                            else -> false
                        }
                        FilterChip(
                            selected = selected,
                            shape = RoundedCornerShape(10.dp),
                            colors = posFilterChipColors(),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = Outline,
                                selectedBorderColor = PrimaryEmerald,
                                borderWidth = 1.dp,
                                selectedBorderWidth = 1.5.dp,
                            ),
                            modifier = Modifier.fillMaxWidth().touchTarget(),
                            label = { Text(language.text(choice.label)) },
                            onClick = {
                                if (multiple) {
                                    val before = (input.selected as? LocalScalarValue.References)?.values.orEmpty()
                                    val next = if (selected) before - choice.reference else before + choice.reference
                                    if (next.size <= 32) change(LocalDraftValue(selected = LocalScalarValue.References(next)))
                                } else { change(LocalDraftValue(selected = LocalScalarValue.Reference(choice.reference))); close() }
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close, modifier = Modifier.touchTarget()) { Text(copy(Copy.DONE_SELECTION)) } },
        dismissButton = { if (!field.required) TextButton(onClick = { change(LocalDraftValue()); close() },
            modifier = Modifier.touchTarget()) { Text(copy(Copy.CLEAR_SELECTION)) } },
    )
}
