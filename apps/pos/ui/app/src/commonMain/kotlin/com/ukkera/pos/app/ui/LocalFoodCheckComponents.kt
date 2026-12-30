package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.UtcInstant
import com.ukkera.pos.app.resources.*

internal fun formatFoodObservedTime(observedAt: UtcInstant): String {
    val iso = observedAt.canonicalString()
    val short = if (iso.length >= 16 && iso[10] == 'T') iso.substring(11, 16) else iso
    return BilingualRtlFormatting.isolateCode(short)
}

@Composable
internal fun FoodPanel(content: @Composable ColumnScope.() -> Unit) {
    PosCard(padding = PaddingValues(18.dp), content = content)
}

@Composable
internal fun FoodDeliveryDetails(details: LocalFoodUiDeliveryDetails) {
    val language = LocalAppLanguage.current
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(posResolvedText(language, Res.string.pos_food_delivery_recipient_en, Res.string.pos_food_delivery_recipient_ar), style = MaterialTheme.typography.labelLarge)
            Text(details.recipient, style = MaterialTheme.typography.bodyLarge)
            Text(posResolvedText(language, Res.string.pos_food_contact_en, Res.string.pos_food_contact_ar), style = MaterialTheme.typography.labelLarge)
            Text(details.contact, style = MaterialTheme.typography.bodyLarge)
            Text(posResolvedText(language, Res.string.pos_food_delivery_address_en, Res.string.pos_food_delivery_address_ar), style = MaterialTheme.typography.labelLarge)
            Text(details.address, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun formatFoodItemCount(count: Int, language: AppLanguage): String =
    when {
        count <= 0 -> posResolvedText(language, Res.string.pos_food_s_0_items_en, Res.string.pos_food_s_0_items_ar)
        count == 1 -> posResolvedText(language, Res.string.pos_register_s_1_item_en, Res.string.pos_register_s_1_item_ar)
        count == 2 -> posResolvedText(language, Res.string.pos_register_items_en, Res.string.pos_register_items_ar, language.digits(count.toString()))
        count % 100 in 3..10 -> posResolvedText(language, Res.string.pos_register_items_d64fd9_en, Res.string.pos_register_items_d64fd9_ar, language.digits(count.toString()))
        else -> posResolvedText(language, Res.string.pos_register_items_b8998e_en, Res.string.pos_register_items_b8998e_ar, language.digits(count.toString()))
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoodCheckHeader(
    check: LocalFoodUiCheck,
    compact: Boolean = false,
    showReferenceDetails: Boolean = false,
) {
    val language = LocalAppLanguage.current
    val itemsCountLabel = formatFoodItemCount(check.portionCount, language)
    val checkStatusText = when {
        check.workClosed -> posResolvedText(language, Res.string.pos_w12_b5_check_status_closed_en, Res.string.pos_w12_b5_check_status_closed_ar)
        check.handoffId != null -> posResolvedText(language, Res.string.pos_w12_b5_check_status_handoff_en, Res.string.pos_w12_b5_check_status_handoff_ar)
        check.collectionId != null -> posResolvedText(language, Res.string.pos_w12_b5_check_status_collection_en, Res.string.pos_w12_b5_check_status_collection_ar)
        else -> posResolvedText(language, Res.string.pos_w12_b5_check_status_open_en, Res.string.pos_w12_b5_check_status_open_ar)
    }
    if (compact) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                isolateIdentifiersInRtl(check.service.reference, language),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(language.text(foodChannelText(check.service.channel)), info = true)
                StatusPill(itemsCountLabel)
                StatusPill(
                    text = checkStatusText,
                    caution = check.handoffId != null,
                    info = check.collectionId != null && !check.workClosed,
                )
            }
        }
    } else {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                isolateIdentifiersInRtl(check.service.reference, language),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                modifier = Modifier.weight(1f, fill = false),
            )
            StatusPill(language.text(foodChannelText(check.service.channel)), info = true)
            StatusPill(itemsCountLabel)
            StatusPill(
                text = checkStatusText,
                caution = check.handoffId != null,
                info = check.collectionId != null && !check.workClosed,
            )
        }
    }
    if (check.service.seatNote.isNotEmpty()) {
        val seatNoteDisplay = isolateIdentifiersInRtl(check.service.seatNote, language)
        Text(
            if (compact) seatNoteDisplay else "${foodCopy(FoodCopy.SEAT_NOTE)}: $seatNoteDisplay",
            style = MaterialTheme.typography.bodyMedium,
            color = if (compact) Muted else TextPrimary,
        )
    }
    if (!compact && showReferenceDetails) {
        FoodDisclosure {
            Text(foodCopy(FoodCopy.TABLE_REFERENCE), style = MaterialTheme.typography.bodySmall, color = Muted)
            FoodCheckReferenceIds(check)
        }
    }
}

@Composable
internal fun FoodCheckReferenceIds(check: LocalFoodUiCheck) {
    val language = LocalAppLanguage.current
    FoodIdentifier(foodCopy(FoodCopy.ORDER_ID), check.orderId.value)
    FoodIdentifier(foodCopy(FoodCopy.OWNER_ID), check.ownerId.value)
    check.handoffId?.let { FoodIdentifier(foodCopy(FoodCopy.HANDOFF_ID), it.value) }
    check.recipientId?.let { FoodIdentifier(foodCopy(FoodCopy.RECIPIENT_ID), it.value) }
    check.collectionId?.let { FoodIdentifier(foodCopy(FoodCopy.COLLECTION_ID), it.value) }
    Text("${foodCopy(FoodCopy.ORDER_STORAGE)}: ${language.digits(check.orderStorageRevision.value.toString())}", style = MaterialTheme.typography.bodySmall, color = Muted)
}

@Composable
internal fun FoodCurrentUnpaid(amount: Money?, showDisclaimer: Boolean = true) {
    val value = amount?.let { LocalAppLanguage.current.foodMoney(it) } ?: foodCopy(FoodCopy.CURRENT_UNPAID_UNKNOWN)
    Text("${foodCopy(FoodCopy.CURRENT_UNPAID)}: $value", style = MaterialTheme.typography.titleMedium)
    if (showDisclaimer && amount != null) Text(foodCopy(FoodCopy.CURRENT_UNPAID_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
}

@Composable
internal fun FoodQuote(total: Money, chargeDecision: Boolean, showDisclaimer: Boolean = true) {
    Text("${foodCopy(FoodCopy.QUOTE)}: ${LocalAppLanguage.current.foodMoney(total)}", style = MaterialTheme.typography.titleMedium)
    if (showDisclaimer) Text(foodCopy(FoodCopy.QUOTE_WARNING), style = MaterialTheme.typography.bodySmall, color = Muted)
    if (chargeDecision) Notice(foodCopy(FoodCopy.CHARGE_REQUIRED), caution = true, code = "POS-FOD-003", screen = "food.check.components")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoodFinancialResponsibility(value: LocalFoodUiFinancial, showDisclosure: Boolean = true) {
    val language = LocalAppLanguage.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        StatusPill(language.text(foodCollectionStatusText(value.status)), info = true, caution = value.paymentUnresolved)
        Text("${foodCopy(FoodCopy.COLLECTED)}: ${language.foodMoney(value.collected)}", style = MaterialTheme.typography.bodyMedium)
        Text("${foodCopy(FoodCopy.REMAINING)}: ${language.foodMoney(value.remaining)}", style = MaterialTheme.typography.bodyMedium)
        value.refundDue?.let { Text("${foodCopy(FoodCopy.REFUND_DUE)}: ${language.foodMoney(it)}", style = MaterialTheme.typography.bodyMedium) }
        if (value.pendingClaimCount > 0) StatusPill("${foodCopy(FoodCopy.CLAIM_COUNT)}: ${language.digits(value.pendingClaimCount.toString())}", caution = true)
    }
    if (value.paymentUnresolved) Notice(language.text(foodUnavailableText(LocalFoodUnavailable.PAYMENT_UNRESOLVED)), caution = true, code = "POS-FOD-002", screen = "food.check.components")
    if (showDisclosure) {
        FoodDisclosure {
            FoodIdentifier(foodCopy(FoodCopy.COLLECTION_ID), value.collectionId.value)
            Text("${foodCopy(FoodCopy.COLLECTION_REVISION)}: ${language.digits(value.collectionDomainRevision.value.toString())}")
        }
    }
}

@Composable
internal fun foodCourseText(course: Int?): String {
    val language = LocalAppLanguage.current
    return when (course) {
        null -> posResolvedText(language, Res.string.pos_r2_food_course_default_en, Res.string.pos_r2_food_course_default_ar)
        1 -> posResolvedText(language, Res.string.pos_r2_food_course_1_en, Res.string.pos_r2_food_course_1_ar)
        2 -> posResolvedText(language, Res.string.pos_r2_food_course_2_en, Res.string.pos_r2_food_course_2_ar)
        3 -> posResolvedText(language, Res.string.pos_r2_food_course_3_en, Res.string.pos_r2_food_course_3_ar)
        4 -> posResolvedText(language, Res.string.pos_r2_food_course_4_en, Res.string.pos_r2_food_course_4_ar)
        else -> posResolvedText(language, Res.string.pos_r2_food_course_other_en, Res.string.pos_r2_food_course_other_ar, course.toString(), language.digits(course.toString()))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoodPortion(portion: LocalFoodUiPortion, showTitle: Boolean = true, showDisclosure: Boolean = true) {
    val language = LocalAppLanguage.current
    if (showTitle) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(portion.description, style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f))
            FoodQuantity(portion.quantity)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StatusPill(
            text = language.text(foodPreparationText(portion.preparation)),
            info = portion.preparation in setOf(LocalFoodPreparation.QUEUED, LocalFoodPreparation.PREPARING),
            caution = portion.preparation == LocalFoodPreparation.CANCEL_PENDING,
            error = portion.preparation in setOf(LocalFoodPreparation.CANCELLED_BEFORE_START, LocalFoodPreparation.WASTE_AFTER_START),
        )
        if (portion.fulfillment != LocalFoodFulfillment.NOT_HANDED_OVER) {
            StatusPill(language.text(foodFulfillmentText(portion.fulfillment)))
        }
        portion.course?.let { StatusPill(foodCourseText(it), info = true) }
        if (portion.held && portion.preparation == LocalFoodPreparation.NOT_SENT) {
            StatusPill(posResolvedText(language, Res.string.pos_r2_food_held_badge_en, Res.string.pos_r2_food_held_badge_ar), caution = true)
        }
        if (portion.cancellationRequested) {
            StatusPill(foodCopy(FoodCopy.CANCEL_REQUESTED), caution = true)
        }
    }
    if (portion.started && portion.preparation !in setOf(LocalFoodPreparation.PREPARING, LocalFoodPreparation.READY)) {
        Text(foodCopy(FoodCopy.STARTED), style = MaterialTheme.typography.bodySmall, color = Muted)
    }
    if (portion.itemNote.isNotEmpty()) Text("${foodCopy(FoodCopy.ITEM_NOTE)}: ${portion.itemNote}", style = MaterialTheme.typography.bodySmall, color = Muted)
    if (portion.seatNote.isNotEmpty()) Text("${posText(Res.string.pos_food_line_seat_note_en, Res.string.pos_food_line_seat_note_ar)}: ${isolateIdentifiersInRtl(portion.seatNote, language)}", style = MaterialTheme.typography.bodySmall, color = Muted)
    if (showDisclosure) {
        FoodDisclosure {
            FoodPortionReferenceIds(portion)
        }
    }
}

@Composable
internal fun FoodPortionReferenceIds(portion: LocalFoodUiPortion) {
    val language = LocalAppLanguage.current
    FoodIdentifier(posText(Res.string.pos_food_original_commercial_line_id_en, Res.string.pos_food_original_commercial_line_id_ar), portion.commercialLineId.value)
    FoodIdentifier(foodCopy(FoodCopy.PORTION_ID), portion.portionId.value)
    FoodIdentifier(foodCopy(FoodCopy.UNIT_ID), portion.quantity.unitId.value)
    Text("${foodCopy(FoodCopy.PORTION_DOMAIN)}: ${language.digits(portion.preparationDomainRevision.value.toString())}", style = MaterialTheme.typography.bodySmall, color = Muted)
}

@Composable
internal fun FoodQuantity(quantity: Quantity) {
    val language = LocalAppLanguage.current
    Text(
        BilingualRtlFormatting.isolateCode("${language.foodQuantity(quantity)} ×"),
        style = MaterialTheme.typography.titleMedium,
        color = TextPrimary,
    )
}

@Composable
internal fun FoodIdentifier(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace,
            textDirection = TextDirection.Ltr)) }
    }
}

@Composable
internal fun FoodDisclosure(content: @Composable ColumnScope.() -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val stateLabel = foodCopy(if (expanded) FoodCopy.EXPANDED else FoodCopy.COLLAPSED)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = SurfaceSubtle,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .touchTarget()
                    .semantics { stateDescription = stateLabel }
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    foodCopy(if (expanded) FoodCopy.HIDE_DETAILS else FoodCopy.DETAILS),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                PosIcon(if (expanded) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT, tint = Muted)
            }
            if (expanded) {
                HorizontalDivider(color = Outline)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content,
                )
            }
        }
    }
}

/** Read-only captured metadata is inspectable, not manually editable/replaced with a live name. */
@Composable
internal fun FoodDraftDetails(fields: List<LocalFormField.Scalar>, values: Map<LocalField, LocalDraftValue>, servingId: DomainId? = null) {
    val language = LocalAppLanguage.current
    val readOnlyFields = remember(fields) { fields.filter { it.readOnly } }
    FoodDisclosure {
        servingId?.let { FoodIdentifier(foodCopy(FoodCopy.PORTION_ID), it.value) }
        readOnlyFields.forEach { field ->
            val draft = values[field.field] ?: LocalDraftValue()
            if (field.kind == LocalInputKind.IDENTIFIER || field.field == LocalField.MODIFIER_IDS)
                FoodIdentifier(language.text(field.label), draft.text.ifEmpty { "—" })
            else Text("${language.text(field.label)}: ${draft.text.ifEmpty { "—" }}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun FoodDraftSelectionHeader(line: LocalDraftLine) {
    val language = LocalAppLanguage.current
    val english = line.values[LocalField.NAME_ENGLISH]?.text.orEmpty()
    val arabic = line.values[LocalField.NAME_ARABIC]?.text.orEmpty()
    Text(language.text(LocalText(english, arabic)).ifBlank { if (language == AppLanguage.ARABIC) english else arabic },
        style = MaterialTheme.typography.titleMedium)
    Text(posText(Res.string.pos_food_configured_quantity_per_serving_en, Res.string.pos_food_configured_quantity_per_serving_ar, line.values[LocalField.QUANTITY]?.text.orEmpty(), language.digits(line.values[LocalField.QUANTITY]?.text.orEmpty())))
    Text(posText(Res.string.pos_food_configured_serving_count_en, Res.string.pos_food_configured_serving_count_ar, line.values[LocalField.FOOD_SERVING_COUNT]?.text.orEmpty(), language.digits(line.values[LocalField.FOOD_SERVING_COUNT]?.text.orEmpty())))
}

@Composable
internal fun FoodRecordedDetails(details: LocalFoodOperationDetails) {
    val language = LocalAppLanguage.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoodIdentifier(foodCopy(FoodCopy.RESULT_CODE), details.code)
        details.orderId?.let { FoodIdentifier(foodCopy(FoodCopy.ORDER_ID), it.value) }
        details.orderStorageRevision?.let { Text("${foodCopy(FoodCopy.ORDER_STORAGE)}: ${language.digits(it.value.toString())}") }
        details.portions.forEach { portion ->
            FoodIdentifier(foodCopy(FoodCopy.PORTION_ID), portion.portionId.value)
            Text(language.text(foodPreparationText(portion.preparation)))
            Text("${foodCopy(FoodCopy.PORTION_DOMAIN)}: ${language.digits(portion.preparationDomainRevision.value.toString())}")
            portion.originalIssueId?.let { FoodIdentifier(foodCopy(FoodCopy.ISSUE_ID), it.value) }
        }
    }
}

@Composable
internal fun FoodUnavailableTraining() {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeading(foodCopy(FoodCopy.TITLE))
        Notice(foodCopy(FoodCopy.TRAINING_UNAVAILABLE), caution = true, code = "POS-FOD-001", screen = "food.check.components")
    }
}
