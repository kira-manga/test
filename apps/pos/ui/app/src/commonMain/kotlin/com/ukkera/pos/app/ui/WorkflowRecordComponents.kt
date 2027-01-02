package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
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
import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.normalizeLocalDigits
import com.ukkera.pos.app.normalizeLocalNumber
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.Currency

internal fun recordKindGlyph(kind: LocalRecordKind): Glyph = when (kind) {
    LocalRecordKind.ORDER, LocalRecordKind.ORDER_LINE -> Glyph.ORDER
    LocalRecordKind.SALE, LocalRecordKind.COLLECTION, LocalRecordKind.PAYMENT,
    LocalRecordKind.CASH_SESSION, LocalRecordKind.DRAWER, LocalRecordKind.CUSTODIAN,
    LocalRecordKind.SAFE, LocalRecordKind.TENDER -> Glyph.WALLET
    LocalRecordKind.PRODUCT, LocalRecordKind.VARIANT, LocalRecordKind.SKU,
    LocalRecordKind.CATALOG_VERSION, LocalRecordKind.PRICE_RULE,
    LocalRecordKind.PRICE_HISTORY, LocalRecordKind.PRICE_EVENT -> Glyph.BAG
    LocalRecordKind.WAREHOUSE, LocalRecordKind.LOT, LocalRecordKind.STOCK_CUT,
    LocalRecordKind.COUNT, LocalRecordKind.COUNT_SURPLUS_BASIS -> Glyph.BOX
    LocalRecordKind.RECEIPT, LocalRecordKind.INSPECTION, LocalRecordKind.SUPPLIER,
    LocalRecordKind.PURCHASE, LocalRecordKind.RECEIVING_BASIS,
    LocalRecordKind.RECEIVING_ALLOCATION, LocalRecordKind.RECEIPT_LINE -> Glyph.TRUCK
    LocalRecordKind.RETURN -> Glyph.REFRESH
    else -> Glyph.ORDER
}

private val MONEY_SCALAR_FIELDS: Set<LocalField> = setOf(
    LocalField.AMOUNT,
    LocalField.UNIT_PRICE,
    LocalField.OPENING_FLOAT,
    LocalField.COUNTED_CASH,
    LocalField.RETAINED_FLOAT,
    LocalField.TENDERED_AMOUNT,
    LocalField.NET_AMOUNT,
    LocalField.TAX_AMOUNT,
    LocalField.ORIGINAL_OWNED_VALUE,
    LocalField.SURPLUS_VALUE,
    LocalField.MAXIMUM_OWNED_VALUE,
    LocalField.WASTE_COST,
    LocalField.EXPECTED_REMAINING_DUE,
    LocalField.EXPECTED_ALLOCATED_PAYMENT,
    LocalField.EXPECTED_RESERVED_CASH,
    LocalField.EXPECTED_AVAILABLE_TO_ALLOCATE,
    LocalField.EXPECTED_UNAPPLIED_ADVANCE,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PricePreviewControls(
    draft: LocalPricePreviewDraft,
    enabled: Boolean,
    changeQuantity: (String) -> Unit,
    changeChannel: (String) -> Unit,
    preview: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val previewReferenceEntries = listOf(
        PosTechnicalDetailEntry(
            label = posText(Res.string.pos_workflow_sku_en, Res.string.pos_workflow_sku_ar),
            value = draft.controls.skuId.value,
            monospace = true,
        ),
        PosTechnicalDetailEntry(
            label = posText(Res.string.pos_workflow_base_unit_quantity_scale_en, Res.string.pos_workflow_base_unit_quantity_scale_ar),
            value = "${draft.controls.unitId.value} · ${draft.controls.quantityScale}",
            monospace = true,
        ),
    )
    PosCard(padding = PaddingValues(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            CardHeading(
                posText(Res.string.pos_workflow_read_only_price_preview_en, Res.string.pos_workflow_read_only_price_preview_ar),
                posText(Res.string.pos_workflow_choose_a_channel_and_exact_quantity_en, Res.string.pos_workflow_choose_a_channel_and_exact_quantity_ar),
                modifier = Modifier.weight(1f),
            )
            PosInfoDetailsButton(
                title = posText(Res.string.pos_w18_details_title_en, Res.string.pos_w18_details_title_ar),
                entries = previewReferenceEntries,
                closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
            )
        }
        val quantityError = if (draft.issue == LocalField.QUANTITY) copy(Copy.INPUT_INVALID) else null
        OutlinedTextField(
            value = draft.quantity,
            onValueChange = { if (it.length <= 32) changeQuantity(normalizeLocalNumber(it)) },
            enabled = enabled,
            singleLine = true,
            isError = quantityError != null,
            label = { Text(posText(Res.string.pos_workflow_exact_quantity_en, Res.string.pos_workflow_exact_quantity_ar)) },
            supportingText = { quantityError?.let { Text(it) } },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { preview() }),
            shape = RoundedCornerShape(LocalUkkeraTokens.current.radius.xl),
            modifier = Modifier.fillMaxWidth().semantics { quantityError?.let { error(it) } },
        )
        Text(posText(Res.string.pos_workflow_channel_en, Res.string.pos_workflow_channel_ar), style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "COUNTER" to posText(Res.string.pos_food_counter_en, Res.string.pos_food_counter_ar),
                "DINE_IN" to posText(Res.string.pos_workflow_dine_in_en, Res.string.pos_workflow_dine_in_ar),
                "TAKEAWAY" to posText(Res.string.pos_food_takeaway_en, Res.string.pos_food_takeaway_ar),
                "DELIVERY" to posText(Res.string.pos_food_delivery_en, Res.string.pos_food_delivery_ar),
            ).forEach { (code, label) ->
                PosChip(
                    selected = draft.channel == code,
                    enabled = enabled,
                    onClick = { changeChannel(code) },
                    label = label,
                )
            }
        }
        if (draft.issue == LocalField.CHANNEL) {
            Text(
                copy(Copy.INPUT_INVALID),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        PosPrimaryButton(
            text = posText(Res.string.pos_workflow_preview_current_price_en, Res.string.pos_workflow_preview_current_price_ar),
            onClick = preview,
            enabled = enabled,
            glyph = Glyph.SEARCH,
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
    val tokens = LocalUkkeraTokens.current
    val canConfirmRecorded = operation.phase == LocalPendingPhase.RECORDED_UNACKNOWLEDGED &&
        operation.recordedDecision != null &&
        confirmRecorded != null
    val (techSummary, primarySummary) = remember(operation.listSummary()) {
        operation.listSummary().partition { isTechnicalRecordValue(it) }
    }
    val rawOpLabel = language.text(operation.label)
    val visibleOpLabel = sanitizeDisplayTitle(
        raw = rawOpLabel,
        fallback = posText(Res.string.pos_w18_details_record_fallback_en, Res.string.pos_w18_details_record_fallback_ar),
    )
    val opIdLabel = copy(Copy.OPERATION_ID)
    val originalTitleLabel = posText(Res.string.pos_w18_details_original_title_en, Res.string.pos_w18_details_original_title_ar)
    val supportEntries = remember(operation.operationId, techSummary, rawOpLabel, language, opIdLabel, originalTitleLabel) {
        buildList {
            add(PosTechnicalDetailEntry(label = opIdLabel, value = operation.operationId.value, monospace = true))
            if (containsRawTechnicalId(rawOpLabel)) {
                add(PosTechnicalDetailEntry(label = originalTitleLabel, value = rawOpLabel, monospace = true))
            }
            techSummary.forEach { entry ->
                val valueText = language.text(entry.value).trim()
                if (valueText.isNotEmpty()) {
                    add(
                        PosTechnicalDetailEntry(
                            label = language.text(entry.label),
                            value = valueText,
                            monospace = entry.value.english == entry.value.arabic || containsRawTechnicalId(valueText),
                        ),
                    )
                }
            }
        }
    }
    PosCard(padding = PaddingValues(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = tokens.surface.sunken, shape = RoundedCornerShape(10.dp)) {
                PosIcon(Glyph.PENDING, tint = tokens.brand.action, modifier = Modifier.padding(8.dp).size(18.dp))
            }
            Text(
                visibleOpLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.text.primary,
                modifier = Modifier.weight(1f),
            )
            operation.recordedDecision?.let { decision ->
                StatusPill(
                    text = recordedStatus(decision),
                    error = decision == LocalRecordedDecision.REJECTED,
                    caution = decision == LocalRecordedDecision.RECORDED_ONLY,
                )
            }
            PosInfoDetailsButton(
                title = posText(Res.string.pos_w18_details_support_title_en, Res.string.pos_w18_details_support_title_ar),
                entries = supportEntries,
                closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
            )
        }
        Notice(
            copy(
                when (operation.phase) {
                    LocalPendingPhase.STAGED -> Copy.SAVED_NOT_SUBMITTED
                    LocalPendingPhase.DISPATCH_UNRESOLVED -> Copy.OPERATION_UNKNOWN
                    LocalPendingPhase.RECORDED_UNACKNOWLEDGED -> Copy.RESULT_AWAITING_ACK
                },
            ),
            caution = operation.phase == LocalPendingPhase.DISPATCH_UNRESOLVED,
            code = "POS-OPS-045",
            screen = "workflow.record.components",
        )
        if (primarySummary.isNotEmpty()) RecordValues(primarySummary)
        if (!canReview && operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
            Text(copy(Copy.SAVED_REVIEW_UNAVAILABLE), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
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
            if (operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                PosPrimaryButton(
                    text = copy(Copy.SAVED_SUBMIT),
                    onClick = submit,
                    enabled = canWork && canReview,
                    glyph = Glyph.CHECK,
                )
            }
            PosSecondaryButton(
                text = copy(Copy.CHECK_OUTCOME),
                onClick = lookup,
                enabled = canWork,
                glyph = Glyph.REFRESH,
            )
            if (operation.actionApproval != null && operation.phase != LocalPendingPhase.RECORDED_UNACKNOWLEDGED) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_workflow_review_original_approval_en, Res.string.pos_workflow_review_original_approval_ar),
                    onClick = approve,
                    enabled = canWork && operation.summary.isNotEmpty(),
                    glyph = Glyph.SHIELD,
                )
            }
        }
    }
}

@Composable
internal fun IdentifierText(label: String, identifier: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalUkkeraTokens.current.text.secondary)
        SelectionContainer {
            Text(
                identifier,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    textDirection = TextDirection.Ltr,
                ),
                color = LocalUkkeraTokens.current.text.primary,
            )
        }
    }
}

private val PRIMARY_METRIC_LABEL_KEYWORDS = listOf(
    "exact payable",
    "payable",
    "total",
    "balance",
    "remaining",
    "on-hand",
    "on hand",
    "available",
    "amount",
    "expected cash",
    "counted cash",
    "price",
    "net",
    "quantity",
)

private fun extractPrimaryMetric(values: List<LocalRecordValue>): LocalRecordValue? {
    for (keyword in PRIMARY_METRIC_LABEL_KEYWORDS) {
        val match = values.firstOrNull { entry ->
            val lbl = entry.label.english.lowercase()
            val v = entry.value.english.trim()
            (lbl == keyword || lbl.contains(keyword)) &&
                v.isNotEmpty() &&
                !exactUuidPattern.matches(v) &&
                v.any { it.isDigit() }
        }
        if (match != null) return match
    }
    return null
}

internal data class PreparedRecordPresentation(
    val polishedTitle: String,
    val status: HumanizedStatus?,
    val trailingMetric: String?,
    val trailingSubMetric: String?,
    val bodyValues: List<LocalRecordValue>,
    val detailEntries: List<PosTechnicalDetailEntry>,
)

@Composable
internal fun rememberPreparedRecordPresentation(
    record: LocalRecord,
    collapseTechnicalIds: Boolean = true,
): PreparedRecordPresentation {
    val language = LocalAppLanguage.current
    val rawTitle = language.text(record.title)
    val recordFallback = posText(Res.string.pos_w18_details_record_fallback_en, Res.string.pos_w18_details_record_fallback_ar)
    val sanitizedTitle = sanitizeDisplayTitle(rawTitle, recordFallback)
    val polishedTitle = if (language == AppLanguage.ARABIC) {
        sanitizedTitle
            .replace("المطالبة بمرتجع", "طلب إرجاع")
            .replace("مطالبة مرتجع", "طلب إرجاع")
    } else {
        sanitizedTitle
    }

    val (technicalValues, rawPrimaryValues) = remember(record.values, collapseTechnicalIds) {
        if (collapseTechnicalIds) record.values.partition { isTechnicalRecordValue(it) }
        else emptyList<LocalRecordValue>() to record.values
    }
    val (primaryValues, strippedValueEntries) = remember(rawPrimaryValues, language) {
        val cleaned = mutableListOf<LocalRecordValue>()
        val stripped = mutableListOf<PosTechnicalDetailEntry>()
        rawPrimaryValues.forEach { entry ->
            val rawLocalized = language.text(entry.value)
            if (containsRawTechnicalId(entry.value.english) || containsRawTechnicalId(entry.value.arabic)) {
                stripped += PosTechnicalDetailEntry(
                    label = language.text(entry.label),
                    value = rawLocalized.trim(),
                    monospace = true,
                )
                val cleanEn = sanitizeDisplayTitle(entry.value.english, "")
                val cleanAr = sanitizeDisplayTitle(entry.value.arabic, "")
                val cleanLocalized = if (language == AppLanguage.ARABIC) cleanAr.ifBlank { cleanEn } else cleanEn
                if (cleanLocalized.isNotBlank()) {
                    cleaned += entry.copy(value = LocalText(cleanEn.ifBlank { cleanLocalized }, cleanAr.ifBlank { cleanLocalized }))
                }
            } else {
                cleaned += entry
            }
        }
        cleaned to stripped
    }
    val highlightedMetric = remember(primaryValues) { extractPrimaryMetric(primaryValues) }
    val bodyValues = remember(primaryValues, highlightedMetric) {
        if (highlightedMetric != null && primaryValues.size > 1) {
            primaryValues.filterNot { it === highlightedMetric }
        } else {
            primaryValues
        }
    }

    val originalTitleLabel = posText(Res.string.pos_w18_details_original_title_en, Res.string.pos_w18_details_original_title_ar)
    val recordIdLabel = posText(Res.string.pos_w18_details_record_id_en, Res.string.pos_w18_details_record_id_ar)
    val revisionLabel = posText(Res.string.pos_w18_details_revision_en, Res.string.pos_w18_details_revision_ar)
    val detailEntries = remember(
        record.reference,
        rawTitle,
        technicalValues,
        strippedValueEntries,
        language,
        originalTitleLabel,
        recordIdLabel,
        revisionLabel,
    ) {
        buildList {
            if (containsRawTechnicalId(rawTitle)) {
                add(PosTechnicalDetailEntry(label = originalTitleLabel, value = rawTitle, monospace = true))
            }
            add(PosTechnicalDetailEntry(label = recordIdLabel, value = record.reference.id.value, monospace = true))
            record.reference.revision?.let { rev ->
                add(PosTechnicalDetailEntry(label = revisionLabel, value = rev.value.toString(), monospace = true))
            }
            addAll(strippedValueEntries)
            technicalValues.forEach { entry ->
                val valueText = language.text(entry.value).trim()
                if (valueText.isNotEmpty()) {
                    add(
                        PosTechnicalDetailEntry(
                            label = language.text(entry.label),
                            value = valueText,
                            monospace = entry.value.english == entry.value.arabic || containsRawTechnicalId(valueText),
                        ),
                    )
                }
            }
        }
    }

    val statusData = record.status?.let { status ->
        val humanized = humanizeRecordStatus(status.english, language)
        val rawPillLabel = if (language == AppLanguage.ARABIC &&
            humanized.label.equals(status.english.trim(), ignoreCase = true) &&
            status.arabic.isNotBlank()
        ) {
            status.arabic
        } else {
            humanized.label
        }
        val cleanPillLabel = sanitizeDisplayTitle(rawPillLabel, "")
        if (cleanPillLabel.isBlank()) null else humanized.copy(label = cleanPillLabel)
    }

    val formattedMetric = highlightedMetric?.let { formatRecordValueDisplay(it, language) }
    val metricLabel = highlightedMetric?.let { language.text(it.label) }

    return PreparedRecordPresentation(
        polishedTitle = polishedTitle,
        status = statusData,
        trailingMetric = formattedMetric,
        trailingSubMetric = metricLabel,
        bodyValues = bodyValues,
        detailEntries = if (collapseTechnicalIds) detailEntries else emptyList(),
    )
}

@Composable
internal fun RecordContents(
    record: LocalRecord,
    selected: Boolean = false,
    actionHint: String? = null,
    collapseTechnicalIds: Boolean = true,
    showChevron: Boolean = actionHint != null,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val prepared = rememberPreparedRecordPresentation(record, collapseTechnicalIds = collapseTechnicalIds)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = if (selected) tokens.brand.container else tokens.surface.sunken,
                shape = RoundedCornerShape(10.dp),
            ) {
                PosIcon(
                    glyph = recordKindGlyph(record.reference.kind),
                    tint = if (selected) tokens.brand.action else tokens.text.secondary,
                    modifier = Modifier.padding(8.dp).size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    isolateIdentifiersInRtl(prepared.polishedTitle, language),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                prepared.status?.let { humanized ->
                    StatusPill(
                        text = humanized.label,
                        caution = humanized.caution,
                        error = humanized.error,
                        info = humanized.info,
                        maxLines = if (humanized.label.length > 22) 2 else 1,
                    )
                }
            }
            prepared.trailingMetric?.let { formattedMetric ->
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = formattedMetric,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = tokens.brand.action,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    prepared.trailingSubMetric?.let { metricLabel ->
                        Text(
                            text = metricLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.text.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (prepared.detailEntries.isNotEmpty()) {
                PosInfoDetailsButton(
                    title = posText(Res.string.pos_w18_details_title_en, Res.string.pos_w18_details_title_ar),
                    entries = prepared.detailEntries,
                    closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                    copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                    copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
                )
            }
            if (selected) {
                PosIcon(Glyph.CHECK, tint = tokens.brand.action, modifier = Modifier.size(18.dp))
            } else if (showChevron) {
                PosIcon(Glyph.CHEVRON_RIGHT, tint = tokens.text.muted, modifier = Modifier.size(18.dp))
            }
        }
        if (prepared.bodyValues.isNotEmpty()) {
            RecordValues(prepared.bodyValues)
        }
    }
}

private val signedNumericPattern = Regex("""(?<![A-Za-z0-9_\u2066\u2067\u2068])[+\-\u2212]\s*[\d\u0660-\u0669\u06F0-\u06F9][0-9\u0660-\u0669\u06F0-\u06F9.,\u066B\u066C]*(?![\u2069])""")

private val decimalDotBetweenDigitsPattern = Regex("""(\d)\.(\d)""")

private val isoDateOrUuidPattern = Regex("""\d{4}-\d{2}-\d{2}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-""")

private val exactUuidPattern = Regex("""^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$""")

private val embeddedUuidPattern = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")

internal fun isTechnicalRecordValue(entry: LocalRecordValue): Boolean {
    val raw = entry.value.english.trim()
    if (exactUuidPattern.matches(raw) || embeddedUuidPattern.containsMatchIn(raw) || containsRawTechnicalId(raw)) return true
    val label = entry.label.english.lowercase()
    return "storage revision" in label ||
        "domain revision" in label ||
        "branch revision" in label ||
        "expected revision" in label ||
        "catalog revision" in label ||
        "quantity precision" in label ||
        "quantity scale" in label ||
        "digest" in label ||
        label.endsWith(" id") ||
        label == "id" ||
        label == "sku id" ||
        label == "revision"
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
        if (maxWidth >= 360.dp && values.size >= 2) {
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

private val STRICT_ISO_DATE_VALUE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

private val EMBEDDED_ISO_INSTANT_REGEX = Regex(
    """\d{4}-\d{2}-\d{2}[Tt ]\d{2}:\d{2}(?::\d{2}(?:\.\d{1,9})?)?(?:[Zz]|[+-]\d{2}:?\d{2}| UTC| utc)""",
)

private val EMBEDDED_ISO_DATE_REGEX = Regex("""(?<![A-Za-z0-9_-])\d{4}-\d{2}-\d{2}(?![A-Za-z0-9_T:-])""")

private fun normalizeIsoInstantCandidate(raw: String): String {
    val clean = raw.trim().removePrefix("\u2066").removeSuffix("\u2069").trim()
    return if (clean.endsWith(" UTC", ignoreCase = true)) {
        clean.dropLast(4).trimEnd() + "Z"
    } else {
        clean
    }
}

internal fun formatIsoTimestampsInText(
    raw: String,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String {
    val normalizedWhole = normalizeIsoInstantCandidate(raw)
    if (STRICT_ISO_DATE_VALUE_REGEX.matches(normalizedWhole) && isoDateToEpochMillis(normalizedWhole) != null) {
        return formatStoreDate(normalizedWhole, language, utcOffsetMinutes)
    }
    parseIsoInstantMillis(normalizedWhole)?.let { millis ->
        return formatStoreDateTime(millis, language, utcOffsetMinutes)
    }
    var result = EMBEDDED_ISO_INSTANT_REGEX.replace(raw) { match ->
        val candidate = normalizeIsoInstantCandidate(match.value)
        val millis = parseIsoInstantMillis(candidate)
        if (millis != null) formatStoreDateTime(millis, language, utcOffsetMinutes) else match.value
    }
    result = EMBEDDED_ISO_DATE_REGEX.replace(result) { match ->
        if (isoDateToEpochMillis(match.value) != null) {
            formatStoreDate(match.value, language, utcOffsetMinutes)
        } else {
            match.value
        }
    }
    return result
}

internal fun formatRecordValueDisplay(
    entry: LocalRecordValue,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String {
    val literal = entry.value.english == entry.value.arabic
    val rawValue = language.text(entry.value)
    val polishedValue = if (!literal && language == AppLanguage.ARABIC) {
        rawValue
            .replace("المطالبة بمرتجع", "طلب إرجاع")
            .replace("مطالبة مرتجع", "طلب إرجاع")
    } else {
        rawValue
    }
    val dateFormatted = formatIsoTimestampsInText(polishedValue, language, utcOffsetMinutes)
    if (dateFormatted != polishedValue) {
        return dateFormatted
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
    return when {
        isFormattedMoney -> formatted
        literal -> BilingualRtlFormatting.isolateCode(rawValue)
        language == AppLanguage.ARABIC && startsSignedNumeric -> BilingualRtlFormatting.isolateCode(localizedFormatted)
        language == AppLanguage.ARABIC && signedNumericPattern.containsMatchIn(localizedFormatted) ->
            signedNumericPattern.replace(localizedFormatted) { match -> BilingualRtlFormatting.isolateCode(match.value) }
        else -> localizedFormatted
    }
}

@Composable
private fun RecordValueCell(entry: LocalRecordValue, language: AppLanguage, modifier: Modifier) {
    val tokens = LocalUkkeraTokens.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val displayLabel = if (entry.label.english.equals("Refund ceiling", ignoreCase = true)) {
            posText(Res.string.pos_workflow_maximum_refund_en, Res.string.pos_workflow_maximum_refund_ar)
        } else {
            language.text(entry.label)
        }
        Text(displayLabel, style = MaterialTheme.typography.labelSmall, color = tokens.text.secondary)
        val rawLocalized = language.text(entry.value)
        val literal = entry.value.english == entry.value.arabic
        val displayValue = formatRecordValueDisplay(entry, language)
        val isFormattedMoney = isFormattedGroupedMoney(displayValue)
        val keepLtrLiteral = literal && !isFormattedMoney && displayValue == BilingualRtlFormatting.isolateCode(rawLocalized)
        // Display isolation only. Exact identifiers and serial codes are never normalized.
        Text(
            displayValue,
            color = tokens.text.primary,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFeatureSettings = if (isFormattedMoney) "tnum" else null,
            ).let { if (keepLtrLiteral) it.copy(textDirection = TextDirection.Ltr) else it },
        )
    }
}

@Composable
internal fun ConfirmRow(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    ConfirmRow(label, checked, enabled, validationError = null, change)
}

@Composable
internal fun ConfirmRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    validationError: String?,
    change: (Boolean) -> Unit,
) {
    PosCheckboxRow(
        label = label,
        checked = checked,
        onCheckedChange = change,
        enabled = enabled,
        modifier = Modifier.semantics { validationError?.let { error(it) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScalarEditor(
    field: LocalFormField.Scalar,
    input: LocalDraftValue,
    enabled: Boolean,
    isError: Boolean,
    chooseReference: () -> Unit,
    change: (LocalDraftValue) -> Unit,
    currency: Currency = Currency.EGP,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    val focusManager = LocalFocusManager.current
    val focus = remember(field.field) { FocusRequester() }
    val editable = enabled && !field.readOnly
    var choosing by remember(field.field) { mutableStateOf(false) }
    LaunchedEffect(enabled, field.readOnly) { if (!editable) choosing = false }
    val label = language.text(field.label)
    val requiredLabel = label + if (field.required) " *" else ""
    val validationError = if (isError) copy(Copy.INPUT_INVALID) else null
    when (field.kind) {
        LocalInputKind.CHECKBOX -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ConfirmRow(label, (input.selected as? LocalScalarValue.Flag)?.value ?: false, editable, validationError) {
                change(LocalDraftValue(selected = LocalScalarValue.Flag(it)))
            }
            validationError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = tokens.status.danger.text) }
            field.help?.let { Text(language.text(it), style = MaterialTheme.typography.bodySmall, color = tokens.text.secondary) }
        }
        LocalInputKind.DATE -> {
            val supporting = field.help?.let { language.text(it) } ?: if (!field.required) copy(Copy.OPTIONAL) else null
            PosDatePickerField(
                valueIso = input.text.ifBlank { null },
                onValueChange = { iso -> change(LocalDraftValue(iso.orEmpty())) },
                label = requiredLabel,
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
                        label = requiredLabel,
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
                } else if (inlineChips) {
                    Text(requiredLabel, style = MaterialTheme.typography.labelLarge, color = tokens.text.primary)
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
                    validationError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = tokens.status.danger.text) }
                    field.help?.let { Text(language.text(it), style = MaterialTheme.typography.bodySmall, color = tokens.text.secondary) }
                } else {
                    // Clean PosSearchablePickerField-styled clickable read-only picker field
                    val selectedFallback = posText(Res.string.pos_w18_details_selected_item_en, Res.string.pos_w18_details_selected_item_ar)
                    val chosen = selectedLabels(field, input).map { sanitizeDisplayTitle(language.text(it), selectedFallback) }
                    val displaySummary = chosen.joinToString(" · ")
                    val selectedReferenceDetails = remember(input.selected, label) {
                        when (val sel = input.selected) {
                            is LocalScalarValue.Reference -> listOf(
                                PosTechnicalDetailEntry(label = label, value = sel.value.id.value, monospace = true),
                            )
                            is LocalScalarValue.References -> sel.values.mapIndexed { idx, ref ->
                                PosTechnicalDetailEntry(label = "$label #${idx + 1}", value = ref.id.value, monospace = true)
                            }
                            else -> emptyList()
                        }
                    }
                    val openPicker = { if (field.referenceSource != null) chooseReference() else choosing = true }
                    val currentOpenPicker by rememberUpdatedState(openPicker)
                    val interactionSource = remember { MutableInteractionSource() }
                    LaunchedEffect(interactionSource, editable) {
                        if (!editable) return@LaunchedEffect
                        interactionSource.interactions.collect { interaction ->
                            if (interaction is PressInteraction.Release) {
                                currentOpenPicker()
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = displaySummary,
                            onValueChange = {},
                            readOnly = true,
                            enabled = editable,
                            singleLine = true,
                            label = { Text(requiredLabel) },
                            placeholder = {
                                Text(
                                    posText(Res.string.pos_w17_records_select_picker_placeholder_en, Res.string.pos_w17_records_select_picker_placeholder_ar),
                                    color = tokens.text.muted,
                                )
                            },
                            supportingText = when {
                                validationError != null -> { { Text(validationError, color = tokens.status.danger.text) } }
                                field.help != null -> { { Text(language.text(field.help!!), color = tokens.text.secondary) } }
                                !field.required -> { { Text(copy(Copy.OPTIONAL), color = tokens.text.secondary) } }
                                else -> null
                            },
                            isError = isError,
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!field.required && input.selected != null && editable) {
                                        IconButton(
                                            onClick = { change(LocalDraftValue()) },
                                            modifier = Modifier.touchTarget(),
                                        ) {
                                            PosIcon(
                                                glyph = Glyph.CLOSE,
                                                description = posText(Res.string.pos_workflow_clear_selection_en, Res.string.pos_workflow_clear_selection_ar),
                                                tint = tokens.text.secondary,
                                                size = 18.dp,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { if (editable) openPicker() },
                                        enabled = editable,
                                        modifier = Modifier.touchTarget(),
                                    ) {
                                        PosIcon(
                                            glyph = Glyph.SEARCH,
                                            description = copy(Copy.CHOOSE_VALUE),
                                            tint = if (editable) tokens.brand.action else tokens.text.disabled,
                                            size = 19.dp,
                                        )
                                    }
                                }
                            },
                            interactionSource = interactionSource,
                            shape = RoundedCornerShape(tokens.radius.xl),
                            modifier = Modifier.weight(1f).semantics {
                                contentDescription = label
                                validationError?.let { error(it) }
                            },
                        )
                        if (selectedReferenceDetails.isNotEmpty()) {
                            PosInfoDetailsButton(
                                title = posText(Res.string.pos_w18_details_title_en, Res.string.pos_w18_details_title_ar),
                                entries = selectedReferenceDetails,
                                closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
                                copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
                                copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
                            )
                        }
                    }
                }
            }
            if (choosing) ScalarSelectionSheet(field, input, close = { choosing = false }, change = change)
        }
        else -> {
            val supporting = field.help?.let { language.text(it) } ?: if (!field.required) copy(Copy.OPTIONAL) else null
            if (field.field in INSTANT_TIMESTAMP_FIELDS && field.kind == LocalInputKind.TEXT) {
                PosDateTimePickerField(
                    valueIso = input.text.ifBlank { null },
                    onValueChange = { iso -> change(LocalDraftValue(iso.orEmpty())) },
                    label = requiredLabel,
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
                    label = requiredLabel,
                    placeholder = copy(Copy.CHOOSE_VALUE),
                    supportingText = supporting,
                    errorText = validationError,
                    enabled = editable,
                )
            } else if (field.kind == LocalInputKind.DECIMAL && field.field in MONEY_SCALAR_FIELDS) {
                PosMoneyField(
                    value = input.text,
                    onValueChange = { raw ->
                        if (raw.length <= field.maximumCharacters) {
                            change(LocalDraftValue(normalizeLocalNumber(raw)))
                        }
                    },
                    label = requiredLabel,
                    currency = currency,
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
                OutlinedTextField(
                    value = input.text,
                    onValueChange = { raw ->
                        if (raw.length <= field.maximumCharacters) {
                            val normalized = when {
                                field.kind in setOf(LocalInputKind.INTEGER, LocalInputKind.DECIMAL) -> normalizeLocalNumber(raw)
                                field.field == LocalField.BARCODE -> normalizeLocalDigits(raw)
                                else -> raw
                            }
                            change(LocalDraftValue(normalized))
                        }
                    },
                    enabled = enabled,
                    readOnly = field.readOnly,
                    shape = RoundedCornerShape(tokens.radius.xl),
                    label = { Text(requiredLabel) },
                    singleLine = field.kind != LocalInputKind.MULTILINE,
                    minLines = if (field.kind == LocalInputKind.MULTILINE) 3 else 1,
                    isError = isError,
                    supportingText = when {
                        validationError != null -> { { Text(validationError, color = tokens.status.danger.text) } }
                        supporting != null -> { { Text(supporting, color = tokens.text.secondary) } }
                        else -> null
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
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { validationError?.let { error(it) } },
                )
            }
        }
    }
}

private fun selectedLabels(field: LocalFormField.Scalar, input: LocalDraftValue) = when (val selected = input.selected) {
    is LocalScalarValue.Choice -> field.choices.filter { it.code == selected.code }.map { it.label }
    is LocalScalarValue.Reference -> field.references.filter { it.reference == selected.value }.map { it.label }.ifEmpty {
        val fallback = posLocalText(Res.string.pos_w18_details_selected_item_en, Res.string.pos_w18_details_selected_item_ar)
        val sanitized = input.referenceLabel?.let { lbl ->
            LocalText(
                english = sanitizeDisplayTitle(lbl.english, fallback.english),
                arabic = sanitizeDisplayTitle(lbl.arabic, fallback.arabic),
            )
        }
        listOf(sanitized ?: fallback)
    }
    is LocalScalarValue.Choices -> field.choices.filter { it.code in selected.codes }.map { it.label }
    is LocalScalarValue.References -> if (field.field == LocalField.ARRIVAL_ORIGINAL_DOCUMENTS)
        selected.values.mapNotNull { reference -> field.references.singleOrNull { it.reference == reference }?.label }
    else field.references.filter { it.reference in selected.values }.map { it.label }
    else -> emptyList()
}

private sealed interface ScalarPickerItem {
    data class ChoiceItem(val code: String) : ScalarPickerItem
    data class ReferenceItem(val reference: com.ukkera.pos.app.LocalRecordReference) : ScalarPickerItem
}

@Composable
private fun ScalarSelectionSheet(
    field: LocalFormField.Scalar,
    input: LocalDraftValue,
    close: () -> Unit,
    change: (LocalDraftValue) -> Unit,
) {
    val language = LocalAppLanguage.current
    val multiple = field.kind == LocalInputKind.MULTI_CHOICE || field.kind == LocalInputKind.MULTI_REFERENCE
    val itemFallback = posText(Res.string.pos_w18_details_item_fallback_en, Res.string.pos_w18_details_item_fallback_ar)

    val options = remember(field.choices, field.references, language, itemFallback) {
        buildList<PosPickerOption<ScalarPickerItem>> {
            field.choices.forEach { choice ->
                add(
                    PosPickerOption(
                        id = "choice:${choice.code}",
                        value = ScalarPickerItem.ChoiceItem(choice.code),
                        title = sanitizeDisplayTitle(language.text(choice.label), itemFallback),
                    ),
                )
            }
            field.references.forEach { refChoice ->
                val refKey = "ref:${refChoice.reference.kind}-${refChoice.reference.id.value}-${refChoice.reference.revision?.value}"
                add(
                    PosPickerOption(
                        id = refKey,
                        value = ScalarPickerItem.ReferenceItem(refChoice.reference),
                        title = sanitizeDisplayTitle(language.text(refChoice.label), itemFallback),
                    ),
                )
            }
        }
    }

    val selectedIds = remember(input.selected, field.references) {
        when (val value = input.selected) {
            is LocalScalarValue.Choice -> setOf("choice:${value.code}")
            is LocalScalarValue.Choices -> value.codes.map { "choice:$it" }.toSet()
            is LocalScalarValue.Reference -> setOf("ref:${value.value.kind}-${value.value.id.value}-${value.value.revision?.value}")
            is LocalScalarValue.References -> value.values.map { "ref:${it.kind}-${it.id.value}-${it.revision?.value}" }.toSet()
            else -> emptySet()
        }
    }

    PosSearchablePickerSheet(
        visible = true,
        title = language.text(field.label),
        options = options,
        selectedIds = selectedIds,
        multiSelect = multiple,
        searchPlaceholder = copy(Copy.SELECTION_SEARCH),
        onOptionClick = { picked ->
            when (val item = picked.value) {
                is ScalarPickerItem.ChoiceItem -> {
                    if (multiple) {
                        val before = (input.selected as? LocalScalarValue.Choices)?.codes.orEmpty()
                        val next = if (item.code in before) before - item.code else before + item.code
                        if (next.size <= 32) change(LocalDraftValue(selected = LocalScalarValue.Choices(next)))
                    } else {
                        change(LocalDraftValue(selected = LocalScalarValue.Choice(item.code)))
                    }
                }
                is ScalarPickerItem.ReferenceItem -> {
                    if (multiple) {
                        val before = (input.selected as? LocalScalarValue.References)?.values.orEmpty()
                        val next = if (item.reference in before) before - item.reference else before + item.reference
                        if (next.size <= 32) change(LocalDraftValue(selected = LocalScalarValue.References(next)))
                    } else {
                        change(LocalDraftValue(selected = LocalScalarValue.Reference(item.reference)))
                    }
                }
            }
        },
        onConfirmMultiSelect = close,
        onDismissRequest = close,
    )
}
