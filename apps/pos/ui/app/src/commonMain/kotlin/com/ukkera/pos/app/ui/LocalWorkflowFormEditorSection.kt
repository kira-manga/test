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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalDraftValue
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFormDraft
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalInputKind
import com.ukkera.pos.app.LocalOpeningAllocationPage
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalWorkBusy
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.foodDraftFields
import com.ukkera.pos.app.foodSelectionActions
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.supportsRoutineAutoComplete
import com.ukkera.pos.types.Currency

private val STEPPER_QUANTITY_FIELDS: Set<LocalField> = setOf(
    LocalField.QUANTITY,
    LocalField.COUNTED_QUANTITY,
    LocalField.FOOD_SERVING_COUNT,
)

private fun LocalFormField.Scalar.isTechnicalPlumbingField(): Boolean =
    readOnly && (
        kind == LocalInputKind.IDENTIFIER ||
            field == LocalField.NEW_ITEM ||
            (field.name.startsWith("EXPECTED_") && field.name.endsWith("_REVISION"))
        )

private fun LocalFormField.Scalar.prefersFullWidthRow(): Boolean = when (kind) {
    LocalInputKind.MULTILINE,
    LocalInputKind.CHECKBOX,
    LocalInputKind.MULTI_CHOICE,
    LocalInputKind.MULTI_REFERENCE,
    -> true
    LocalInputKind.CHOICE -> referenceSource == null && choices.size in 1..6
    else -> false
}

private fun workflowGlyph(workflow: LocalWorkflow): Glyph = when (workflow) {
    LocalWorkflow.CHECKOUT, LocalWorkflow.CASH -> Glyph.WALLET
    LocalWorkflow.ORDERS, LocalWorkflow.RETURNS, LocalWorkflow.FULFILLMENT,
    LocalWorkflow.FOOD, LocalWorkflow.KITCHEN -> Glyph.ORDER
    LocalWorkflow.CATALOG -> Glyph.BAG
    LocalWorkflow.INVENTORY -> Glyph.BOX
    LocalWorkflow.RECEIVING, LocalWorkflow.PURCHASING -> Glyph.TRUCK
    LocalWorkflow.REPORTS -> Glyph.CHART
    LocalWorkflow.PEOPLE -> Glyph.PERSON
    LocalWorkflow.DEVICES -> Glyph.DEVICES
    LocalWorkflow.EXCEPTIONS -> Glyph.WARNING
    LocalWorkflow.SETUP -> Glyph.SETTINGS
}

private fun resolveDraftCurrency(values: Map<LocalField, LocalDraftValue>): Currency {
    val raw = when (val sel = values[LocalField.CURRENCY]?.selected) {
        is LocalScalarValue.Choice -> sel.code
        else -> values[LocalField.CURRENCY]?.text
    }?.trim()?.uppercase()
    return Currency.entries.firstOrNull { it.name == raw } ?: Currency.EGP
}

@Composable
private fun TechnicalPlumbingInfoButton(
    fields: List<LocalFormField.Scalar>,
    values: Map<LocalField, LocalDraftValue>,
    title: String,
    subtitle: String? = null,
) {
    if (fields.isEmpty()) return
    val language = LocalAppLanguage.current
    val yesLabel = posText(Res.string.pos_w12_b4_yes_en, Res.string.pos_w12_b4_yes_ar)
    val noLabel = posText(Res.string.pos_w12_b4_no_en, Res.string.pos_w12_b4_no_ar)
    val entries = fields.map { field ->
        val draft = values[field.field] ?: LocalDraftValue()
        val display = when (val sel = draft.selected) {
            is LocalScalarValue.Flag -> if (sel.value) yesLabel else noLabel
            else -> draft.text.ifEmpty { "—" }
        }
        PosTechnicalDetailEntry(
            label = language.text(field.label),
            value = display,
            monospace = field.kind == LocalInputKind.IDENTIFIER,
        )
    }
    PosInfoDetailsButton(
        title = title,
        subtitle = subtitle,
        entries = entries,
        closeLabel = posText(Res.string.pos_w18_details_close_en, Res.string.pos_w18_details_close_ar),
        copyLabel = posText(Res.string.pos_w18_details_copy_en, Res.string.pos_w18_details_copy_ar),
        copiedLabel = posText(Res.string.pos_w18_details_copied_en, Res.string.pos_w18_details_copied_ar),
    )
}

/**
 * Renders scalar form fields in a responsive 2-column grid on wide viewports (`>= 640.dp`)
 * and single-column on compact viewports, while keeping multiline/chip/checkbox fields full-width.
 */
@Composable
private fun ResponsiveScalarFieldGrid(
    fields: List<LocalFormField.Scalar>,
    values: Map<LocalField, LocalDraftValue>,
    enabled: Boolean,
    currency: Currency,
    isFieldError: (LocalField) -> Boolean,
    chooseReference: (LocalField) -> Unit,
    onChange: (LocalField, LocalDraftValue) -> Unit,
    useQuantityStepper: Boolean = false,
) {
    val language = LocalAppLanguage.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val twoColumn = maxWidth >= 640.dp
        val rows = remember(fields, twoColumn) {
            buildList<List<LocalFormField.Scalar>> {
                if (!twoColumn) {
                    fields.forEach { add(listOf(it)) }
                } else {
                    val pendingPair = mutableListOf<LocalFormField.Scalar>()
                    fields.forEach { field ->
                        if (field.prefersFullWidthRow()) {
                            if (pendingPair.isNotEmpty()) {
                                add(pendingPair.toList())
                                pendingPair.clear()
                            }
                            add(listOf(field))
                        } else {
                            pendingPair.add(field)
                            if (pendingPair.size == 2) {
                                add(pendingPair.toList())
                                pendingPair.clear()
                            }
                        }
                    }
                    if (pendingPair.isNotEmpty()) add(pendingPair.toList())
                }
            }
        }
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { rowFields ->
                if (rowFields.size == 1) {
                    val field = rowFields.single()
                    key(field.field) {
                        RenderFormFieldControl(
                            field = field,
                            input = values[field.field] ?: LocalDraftValue(),
                            enabled = enabled,
                            currency = currency,
                            isError = isFieldError(field.field),
                            chooseReference = { chooseReference(field.field) },
                            change = { onChange(field.field, it) },
                            useQuantityStepper = useQuantityStepper,
                            language = language,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        rowFields.forEach { field ->
                            Column(modifier = Modifier.weight(1f)) {
                                key(field.field) {
                                    RenderFormFieldControl(
                                        field = field,
                                        input = values[field.field] ?: LocalDraftValue(),
                                        enabled = enabled,
                                        currency = currency,
                                        isError = isFieldError(field.field),
                                        chooseReference = { chooseReference(field.field) },
                                        change = { onChange(field.field, it) },
                                        useQuantityStepper = useQuantityStepper,
                                        language = language,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenderFormFieldControl(
    field: LocalFormField.Scalar,
    input: LocalDraftValue,
    enabled: Boolean,
    currency: Currency,
    isError: Boolean,
    chooseReference: () -> Unit,
    change: (LocalDraftValue) -> Unit,
    useQuantityStepper: Boolean,
    language: AppLanguage,
) {
    val useStepper = useQuantityStepper &&
        !field.readOnly &&
        field.kind == LocalInputKind.INTEGER &&
        field.field in STEPPER_QUANTITY_FIELDS
    if (useStepper) {
        val currentInt = input.text.trim().toIntOrNull()?.coerceAtLeast(0) ?: 1
        PosQuantityStepper(
            value = currentInt,
            onValueChange = { next -> change(LocalDraftValue(next.toString())) },
            label = language.text(field.label) + if (field.required) " *" else "",
            min = if (field.field == LocalField.FOOD_SERVING_COUNT) 1 else 0,
            max = if (field.field == LocalField.FOOD_SERVING_COUNT) 8 else 99_999,
            enabled = enabled,
        )
    } else {
        ScalarEditor(
            field = field,
            input = input,
            enabled = enabled,
            isError = isError,
            chooseReference = chooseReference,
            change = change,
            currency = currency,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.workflowFormEditorItems(
    form: LocalFormDraft,
    state: LocalWorkspaceState,
    controller: LocalWorkflowController,
    token: NavigationToken,
    localBusy: Boolean,
    onRequestDiscardForm: () -> Unit,
    remoteMasterClient: Boolean = false,
) {
    val foodForm = form.descriptor.action.workflow == LocalWorkflow.FOOD
    val routineAutoComplete = form.supportsRoutineAutoComplete()
    val scalars = form.foodDraftFields()
    val technicalScalars = if (foodForm) emptyList() else scalars.filter {
        it.isTechnicalPlumbingField() && state.issue?.let { issue -> issue.field == it.field && issue.lineId == null } != true
    }
    val visibleScalars = if (foodForm) scalars.filterNot { it.readOnly } else scalars.filterNot { it in technicalScalars }
    val group = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull()
    val openingSource = form.descriptor.openingAllocations
    val openingCounts = state.openingCounts
    val draftCurrency = resolveDraftCurrency(form.values)

    item(key = "form-header-card") {
        val language = LocalAppLanguage.current
        val tokens = LocalUkkeraTokens.current
        PosCard(padding = PaddingValues(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = tokens.brand.container, shape = RoundedCornerShape(12.dp)) {
                    PosIcon(
                        glyph = workflowGlyph(form.descriptor.action.workflow),
                        tint = tokens.brand.action,
                        modifier = Modifier.padding(10.dp).size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CardHeading(
                        title = language.text(form.descriptor.title),
                        subtitle = form.descriptor.explanation?.let { language.text(it) },
                    )
                }
                if (technicalScalars.isNotEmpty()) {
                    TechnicalPlumbingInfoButton(
                        fields = technicalScalars,
                        values = form.values,
                        title = posText(Res.string.pos_w18_details_technical_title_en, Res.string.pos_w18_details_technical_title_ar),
                        subtitle = posText(Res.string.pos_w12_b4_technical_references_sub_en, Res.string.pos_w12_b4_technical_references_sub_ar),
                    )
                }
            }
            Notice(
                when {
                    !state.formFrozen && routineAutoComplete -> posText(Res.string.pos_w12_b4_form_save_help_en, Res.string.pos_w12_b4_form_save_help_ar)
                    !state.formFrozen -> posText(Res.string.pos_w17_form_review_help_en, Res.string.pos_w17_form_review_help_ar)
                    state.busy == LocalWorkBusy.STAGING -> copy(Copy.STAGING_OPERATION)
                    state.busy == LocalWorkBusy.SUBMITTING -> copy(Copy.SUBMITTING_OPERATION)
                    state.busy == LocalWorkBusy.ACKNOWLEDGING -> copy(Copy.ACKNOWLEDGING_RESULT)
                    state.operation is LocalOperationResult.Pending -> copy(Copy.SAVED_NOT_SUBMITTED)
                    else -> copy(Copy.OPERATION_UNKNOWN)
                },
                info = !state.formFrozen,
            )
        }
    }
    if (foodForm) item(key = "food-draft-details") { FoodDraftDetails(scalars, form.values) }
    if (visibleScalars.isNotEmpty()) {
        item(key = "form-scalar-grid") {
            PosCard(padding = PaddingValues(18.dp)) {
                CardHeading(posText(Res.string.pos_w17_form_details_heading_en, Res.string.pos_w17_form_details_heading_ar))
                ResponsiveScalarFieldGrid(
                    fields = visibleScalars,
                    values = form.values,
                    enabled = !localBusy && !state.formFrozen,
                    currency = draftCurrency,
                    isFieldError = { f -> state.issue?.let { it.field == f && it.lineId == null } == true },
                    chooseReference = { f -> controller.openReferencePicker(f, token) },
                    onChange = { f, next -> controller.edit(f, next, token) },
                )
            }
        }
    }
    if (openingSource != null) {
        item(key = "opening-allocations-header") {
            val language = LocalAppLanguage.current
            val tokens = LocalUkkeraTokens.current
            PosCard(padding = PaddingValues(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(color = tokens.brand.container, shape = RoundedCornerShape(10.dp)) {
                        PosIcon(Glyph.BOX, tint = tokens.brand.action, modifier = Modifier.padding(9.dp).size(18.dp))
                    }
                    CardHeading(
                        title = posText(Res.string.pos_w17_opening_heading_en, Res.string.pos_w17_opening_heading_ar),
                        subtitle = posText(Res.string.pos_w17_opening_subtitle_en, Res.string.pos_w17_opening_subtitle_ar),
                        modifier = Modifier.weight(1f),
                    )
                }
                state.openingCountProgress?.let { progress ->
                    val reviewedCount = language.digits((progress.totalAllocations - progress.unfinishedAllocations).toString())
                    val totalCount = language.digits(progress.totalAllocations.toString())
                    val zeroCount = language.digits(progress.zeroAllocations.toString())
                    val positiveCount = language.digits(progress.positiveSlices.toString())
                    StatusPill(
                        text = posResolvedText(
                            language,
                            Res.string.pos_w17_opening_progress_en,
                            Res.string.pos_w17_opening_progress_ar,
                            reviewedCount,
                            totalCount,
                            zeroCount,
                            positiveCount,
                        ),
                        info = progress.unfinishedAllocations > 0,
                        caution = progress.positiveSlices > LocalOpeningAllocationPage.MAX_POSITIVE_LINES,
                        maxLines = 2,
                    )
                    if (progress.positiveSlices > LocalOpeningAllocationPage.MAX_POSITIVE_LINES) {
                        Notice(
                            posResolvedText(language, Res.string.pos_w17_opening_limit_notice_en, Res.string.pos_w17_opening_limit_notice_ar),
                            caution = true,
                            code = "POS-OPS-029",
                            screen = "workflow.form.editor.section",
                        )
                    } else if (progress.unfinishedAllocations > 0) {
                        Text(
                            posResolvedText(
                                language,
                                Res.string.pos_w17_opening_remaining_en,
                                Res.string.pos_w17_opening_remaining_ar,
                                language.digits(progress.unfinishedAllocations.toString()),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.text.secondary,
                        )
                    } else if (progress.positiveSlices == 0) {
                        Notice(
                            posResolvedText(language, Res.string.pos_w17_opening_all_zero_en, Res.string.pos_w17_opening_all_zero_ar),
                            info = true,
                        )
                    }
                }
                openingCounts?.sourceProblem?.let { problem ->
                    Notice(localReadProblem(problem, remoteMasterClient), caution = true, code = "POS-OPS-027", screen = "workflow.form.editor.section")
                    Text(
                        posResolvedText(language, Res.string.pos_w17_opening_kept_hint_en, Res.string.pos_w17_opening_kept_hint_ar),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.text.secondary,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_opening_reload_list_en, Res.string.pos_w17_opening_reload_list_ar),
                        onClick = { controller.readOpeningAllocations(token) },
                        enabled = !localBusy && !state.formFrozen,
                        glyph = Glyph.REFRESH,
                    )
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_opening_next_page_en, Res.string.pos_w17_opening_next_page_ar),
                        onClick = { controller.readOpeningAllocations(token, nextPage = true) },
                        enabled = !localBusy && !state.formFrozen && openingSource.nextCursor != null,
                        glyph = Glyph.ARROW_FORWARD,
                    )
                }
            }
        }
        val sliceAllocationIds = form.lines.mapNotNull { it.values[LocalField.ALLOCATION_ID]?.text }.toSet()
        if (openingSource.rows.isNotEmpty()) {
            item(key = "opening-allocations-grid") {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 720.dp) 2 else 1
                    val rowChunks = remember(openingSource.rows, columns) { openingSource.rows.chunked(columns) }
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowChunks.forEach { chunk ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                chunk.forEach { row ->
                                    key("opening-allocation-${row.allocationId.value}") {
                                        val hasSlices = row.allocationId.value in sliceAllocationIds
                                        val zero = openingCounts?.zeroAllocations?.contains(row.allocationId) == true
                                        val editable = !localBusy && !state.formFrozen && openingCounts?.sourceProblem == null
                                        PosCard(
                                            modifier = Modifier.weight(1f),
                                            padding = PaddingValues(16.dp),
                                        ) {
                                            StatusPill(
                                                text = when {
                                                    zero -> posText(Res.string.pos_w17_opening_status_zero_en, Res.string.pos_w17_opening_status_zero_ar)
                                                    hasSlices -> posText(Res.string.pos_w17_opening_status_started_en, Res.string.pos_w17_opening_status_started_ar)
                                                    else -> posText(Res.string.pos_w17_opening_status_pending_en, Res.string.pos_w17_opening_status_pending_ar)
                                                },
                                                info = hasSlices && !zero,
                                                caution = !hasSlices && !zero,
                                            )
                                            RecordContents(row.record, collapseTechnicalIds = true)
                                            HorizontalDivider(color = LocalUkkeraTokens.current.border.subtle)
                                            PosSecondaryButton(
                                                text = posText(Res.string.pos_w17_opening_enter_count_en, Res.string.pos_w17_opening_enter_count_ar),
                                                onClick = { controller.countOpeningAllocation(row.allocationId, token) },
                                                enabled = editable && !hasSlices && group != null && form.lines.size < group.maximumLines,
                                                glyph = Glyph.EDIT,
                                            )
                                            ConfirmRow(
                                                posText(Res.string.pos_w17_opening_zero_confirm_en, Res.string.pos_w17_opening_zero_confirm_ar),
                                                zero,
                                                editable && !hasSlices,
                                            ) { controller.confirmOpeningZero(row.allocationId, it, token) }
                                            if (hasSlices) {
                                                Text(
                                                    posText(Res.string.pos_w17_opening_remove_entries_hint_en, Res.string.pos_w17_opening_remove_entries_hint_ar),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Muted,
                                                )
                                            }
                                        }
                                    }
                                }
                                repeat(columns - chunk.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (group != null) {
        item(key = "form-lines-heading") {
            val language = LocalAppLanguage.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    language.text(group.label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = LocalUkkeraTokens.current.text.primary,
                )
                if (form.lines.isNotEmpty()) {
                    StatusPill(text = language.digits(form.lines.size.toString()), info = true)
                }
            }
        }
        val lineOffset = if (openingSource != null) openingCounts?.lineOffset ?: 0 else 0
        val visibleLines = if (openingSource != null) form.lines.drop(lineOffset).take(LocalOpeningAllocationPage.PAGE_SIZE) else form.lines
        itemsIndexed(
            visibleLines,
            key = { _, it -> "line-${it.lineId.value}" },
            contentType = { _, _ -> "form-line" },
        ) { index, line ->
            val language = LocalAppLanguage.current
            val tokens = LocalUkkeraTokens.current
            PosCard(padding = PaddingValues(16.dp)) {
                val number = language.digits((lineOffset + index + 1).toString())
                val lineTechnical = if (foodForm) emptyList() else group.columns.filter {
                    it.isTechnicalPlumbingField() && state.issue?.let { issue -> issue.field == it.field && issue.lineId == line.lineId } != true
                }
                val lineVisible = if (foodForm) group.columns.filterNot { it.readOnly } else group.columns.filterNot { it in lineTechnical }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(text = copy(Copy.LINE_NUMBER, number), info = true)
                    if (lineTechnical.isNotEmpty()) {
                        TechnicalPlumbingInfoButton(
                            fields = lineTechnical,
                            values = line.values,
                            title = posText(Res.string.pos_w18_details_line_refs_title_en, Res.string.pos_w18_details_line_refs_title_ar),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (group.allowDuplicateLines) {
                        PosSecondaryButton(
                            text = if (openingSource != null) {
                                posText(Res.string.pos_w17_form_add_another_entry_en, Res.string.pos_w17_form_add_another_entry_ar)
                            } else {
                                posText(Res.string.pos_w17_form_duplicate_item_en, Res.string.pos_w17_form_duplicate_item_ar)
                            },
                            onClick = { controller.duplicateLine(line.lineId, token) },
                            enabled = !localBusy && !state.formFrozen && form.lines.size < group.maximumLines,
                            glyph = Glyph.COPY,
                        )
                    }
                    PosSecondaryButton(
                        text = if (openingSource != null) {
                            posText(Res.string.pos_w17_form_remove_entry_en, Res.string.pos_w17_form_remove_entry_ar)
                        } else {
                            posText(Res.string.pos_w17_form_remove_item_en, Res.string.pos_w17_form_remove_item_ar)
                        },
                        onClick = { controller.removeLine(line.lineId, token) },
                        enabled = !localBusy && !state.formFrozen && form.lines.size > group.minimumLines,
                        glyph = Glyph.TRASH,
                    )
                }
                if (foodForm) {
                    FoodDraftSelectionHeader(line)
                    FoodDraftDetails(group.columns, line.values, line.lineId)
                }
                if (lineVisible.isNotEmpty()) {
                    HorizontalDivider(color = tokens.border.subtle)
                    ResponsiveScalarFieldGrid(
                        fields = lineVisible,
                        values = line.values,
                        enabled = !localBusy && !state.formFrozen,
                        currency = draftCurrency,
                        isFieldError = { f -> state.issue?.let { it.field == f && it.lineId == line.lineId } == true },
                        chooseReference = { f -> controller.openReferencePicker(f, token, line.lineId) },
                        onChange = { f, next -> controller.edit(f, next, token, line.lineId) },
                        useQuantityStepper = true,
                    )
                }
            }
        }
        if (openingSource != null && form.lines.isNotEmpty()) item(key = "opening-slices-pager") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_opening_prev_entries_en, Res.string.pos_w17_opening_prev_entries_ar),
                        onClick = { controller.pageOpeningSlices(token, nextPage = false) },
                        enabled = !localBusy && !state.formFrozen && lineOffset != 0,
                        glyph = Glyph.ARROW_BACK,
                    )
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_opening_next_entries_en, Res.string.pos_w17_opening_next_entries_ar),
                        onClick = { controller.pageOpeningSlices(token, nextPage = true) },
                        enabled = !localBusy && !state.formFrozen && lineOffset + visibleLines.size < form.lines.size,
                        glyph = Glyph.ARROW_FORWARD,
                    )
                }
                if (form.lines.size >= group.maximumLines) {
                    Notice(
                        posText(Res.string.pos_workflow_this_draft_has_reached_its_entry_lim_en, Res.string.pos_workflow_this_draft_has_reached_its_entry_lim_ar),
                        caution = true,
                        code = "POS-OPS-026",
                        screen = "workflow.form.editor.section",
                    )
                }
            }
        }
        if (group.allowBlankLines) item(key = "form-add-line") {
            PosSecondaryButton(
                text = copy(Copy.ADD_LINE),
                onClick = { controller.addLine(token) },
                enabled = !localBusy && !state.formFrozen && form.lines.size < group.maximumLines,
                glyph = Glyph.PLUS,
            )
        }
    }
    if (form.descriptor.action in foodSelectionActions && !state.formFrozen) item("food-price-preview") {
        val displayCurrent = controller.foodPreviewDisplayCurrent(token)
        LocalFoodPricePreviewPanel(
            state.foodPricePreview.takeIf { displayCurrent },
            state.foodPricePreviewProblem.takeIf { displayCurrent },
            enabled = displayCurrent && !localBusy && !state.recoveryRequired,
            remoteMasterClient = remoteMasterClient,
        ) { controller.previewFood(token) }
    }
    if (!routineAutoComplete) form.descriptor.confirmation?.let { confirmation ->
        item(key = "form-confirmation-row") {
            val language = LocalAppLanguage.current
            PosCard(subtle = true, padding = PaddingValues(14.dp)) {
                ConfirmRow(
                    language.text(confirmation),
                    form.confirmed,
                    !localBusy && !state.formFrozen && (openingSource == null || state.openingCanSave),
                ) { controller.confirmForm(it, token) }
            }
        }
    }
    item(key = "form-actions-footer") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.issue?.let { issue ->
                Notice(
                    copy(
                        when {
                            issue.tooLarge -> Copy.INPUT_TOO_LARGE
                            issue.field == LocalField.CONFIRMED -> Copy.CONFIRMATION_REQUIRED
                            else -> Copy.INPUT_INVALID
                        },
                    ),
                    caution = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    code = "POS-OPS-025",
                    screen = "workflow.form.editor.section",
                )
            }
            state.stageProblem?.let {
                Notice(localProblem(it), caution = true, code = "POS-OPS-024", screen = "workflow.form.editor.section")
            }
            if (!state.formFrozen) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (routineAutoComplete) {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w12_b4_save_en, Res.string.pos_w12_b4_save_ar),
                            onClick = { controller.stageSubmitAndAcknowledge(token) },
                            enabled = !localBusy && !state.recoveryRequired && (openingSource == null || state.openingCanSave),
                            glyph = Glyph.CHECK,
                            modifier = Modifier.testTag(PosTestTags.WORKFLOW_STAGE_SUBMIT_BUTTON),
                        )
                    } else {
                        PosPrimaryButton(
                            text = posText(Res.string.pos_w17_form_save_for_review_en, Res.string.pos_w17_form_save_for_review_ar),
                            onClick = { controller.stage(token) },
                            enabled = !localBusy && !state.recoveryRequired && (openingSource == null || state.openingCanSave),
                            glyph = Glyph.CHECK,
                            modifier = Modifier.testTag(PosTestTags.WORKFLOW_STAGE_SUBMIT_BUTTON),
                        )
                    }
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_form_discard_close_en, Res.string.pos_w17_form_discard_close_ar),
                        onClick = {
                            if (form.dirty) onRequestDiscardForm() else controller.discardForm(token)
                        },
                        enabled = !localBusy,
                        glyph = Glyph.CLOSE,
                    )
                }
            }
        }
    }
}
