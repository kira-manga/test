package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalDraftValue
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFormDraft
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalOpeningAllocationPage
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalWorkBusy
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.foodDraftFields
import com.ukkera.pos.app.foodSelectionActions
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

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
    val scalars = form.foodDraftFields()
    val group = form.descriptor.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull()
    val openingSource = form.descriptor.openingAllocations
    val openingCounts = state.openingCounts

    item {
        val language = LocalAppLanguage.current
        SectionHeading(language.text(form.descriptor.title))
        Notice(copy(when {
            !state.formFrozen -> Copy.FORM_EDIT_HELP
            state.busy == LocalWorkBusy.STAGING -> Copy.STAGING_OPERATION
            state.operation is LocalOperationResult.Pending -> Copy.SAVED_NOT_SUBMITTED
            else -> Copy.OPERATION_UNKNOWN
        }))
        form.descriptor.explanation?.let { Text(language.text(it), Modifier.padding(top = 8.dp)) }
    }
    if (foodForm) item { FoodDraftDetails(scalars, form.values) }
    items(
        scalars.filterNot { foodForm && it.readOnly },
        key = { "field-${it.field.name}" },
        contentType = { it.kind },
    ) { field ->
        ScalarEditor(
            field,
            form.values[field.field] ?: LocalDraftValue(),
            !localBusy && !state.formFrozen,
            isError = state.issue?.let { it.field == field.field && it.lineId == null } == true,
            chooseReference = { controller.openReferencePicker(field.field, token) },
            change = { controller.edit(field.field, it, token) },
        )
    }
    if (openingSource != null) {
        item {
            val language = LocalAppLanguage.current
            SectionHeading(posText(Res.string.pos_workflow_count_every_allocation_en, Res.string.pos_workflow_count_every_allocation_ar))
            Text(posText(Res.string.pos_workflow_unsaved_counts_stay_only_in_this_scr_en, Res.string.pos_workflow_unsaved_counts_stay_only_in_this_scr_ar), style = MaterialTheme.typography.bodySmall)
            state.openingCountProgress?.let { progress ->
                Text(posResolvedText(language, Res.string.pos_workflow_counts_reviewed_actual_zero_positive_en, Res.string.pos_workflow_counts_reviewed_actual_zero_positive_ar, progress.totalAllocations - progress.unfinishedAllocations, progress.totalAllocations, progress.zeroAllocations, progress.positiveSlices))
                if (progress.positiveSlices > LocalOpeningAllocationPage.MAX_POSITIVE_LINES) Notice(posResolvedText(language, Res.string.pos_workflow_this_count_has_more_than_16_positive_en, Res.string.pos_workflow_this_count_has_more_than_16_positive_ar), caution = true, code = "POS-OPS-029", screen = "workflow.form.editor.section")
                else if (progress.unfinishedAllocations > 0) Text(posResolvedText(language, Res.string.pos_workflow_allocations_still_need_all_actual_co_en, Res.string.pos_workflow_allocations_still_need_all_actual_co_ar, progress.unfinishedAllocations))
                else if (progress.positiveSlices == 0) Notice(posResolvedText(language, Res.string.pos_workflow_every_allocation_was_counted_zero_th_en, Res.string.pos_workflow_every_allocation_was_counted_zero_th_ar), info = true)
            }
            openingCounts?.sourceProblem?.let { problem ->
                Notice(localReadProblem(problem, remoteMasterClient), caution = true, code = "POS-OPS-027", screen = "workflow.form.editor.section")
                Text(posResolvedText(language, Res.string.pos_workflow_your_counts_are_kept_read_the_alloca_en, Res.string.pos_workflow_your_counts_are_kept_read_the_alloca_ar))
            }
            Text(posText(Res.string.pos_workflow_approved_quantities_and_values_below_en, Res.string.pos_workflow_approved_quantities_and_values_below_ar))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { controller.readOpeningAllocations(token) },
                    enabled = !localBusy && !state.formFrozen,
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_first_allocation_page_retry_en, Res.string.pos_workflow_first_allocation_page_retry_ar)) }
                OutlinedButton(
                    onClick = { controller.readOpeningAllocations(token, nextPage = true) },
                    enabled = !localBusy && !state.formFrozen && openingSource.nextCursor != null,
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_next_allocations_en, Res.string.pos_workflow_next_allocations_ar)) }
            }
        }
        val sliceAllocationIds = form.lines.mapNotNull { it.values[LocalField.ALLOCATION_ID]?.text }.toSet()
        items(
            openingSource.rows,
            key = { "opening-allocation-${it.allocationId.value}" },
            contentType = { "opening-allocation" },
        ) { row ->
            val language = LocalAppLanguage.current
            val hasSlices = row.allocationId.value in sliceAllocationIds
            val zero = openingCounts?.zeroAllocations?.contains(row.allocationId) == true
            val editable = !localBusy && !state.formFrozen && openingCounts?.sourceProblem == null
            PosCard(padding = PaddingValues(18.dp)) {
                RecordContents(row.record)
                Text(
                    language.text(when {
                        zero -> posLocalText(Res.string.pos_workflow_actual_count_zero_en, Res.string.pos_workflow_actual_count_zero_ar)
                        hasSlices -> posLocalText(Res.string.pos_workflow_count_entry_started_complete_every_a_en, Res.string.pos_workflow_count_entry_started_complete_every_a_ar)
                        else -> posLocalText(Res.string.pos_workflow_actual_count_not_entered_yet_en, Res.string.pos_workflow_actual_count_not_entered_yet_ar)
                    }),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                OutlinedButton(
                    onClick = { controller.countOpeningAllocation(row.allocationId, token) },
                    enabled = editable && !hasSlices && group != null && form.lines.size < group.maximumLines,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_count_stock_here_en, Res.string.pos_workflow_count_stock_here_ar)) }
                ConfirmRow(
                    posText(Res.string.pos_workflow_i_physically_counted_zero_stock_for_en, Res.string.pos_workflow_i_physically_counted_zero_stock_for_ar),
                    zero,
                    editable && !hasSlices,
                ) { controller.confirmOpeningZero(row.allocationId, it, token) }
                if (hasSlices) Text(posText(Res.string.pos_workflow_remove_all_its_physical_slices_first_en, Res.string.pos_workflow_remove_all_its_physical_slices_first_ar), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
    if (group != null) {
        item {
            val language = LocalAppLanguage.current
            Text(language.text(group.label), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        }
        val lineOffset = if (openingSource != null) openingCounts?.lineOffset ?: 0 else 0
        val visibleLines = if (openingSource != null) form.lines.drop(lineOffset).take(LocalOpeningAllocationPage.PAGE_SIZE) else form.lines
        itemsIndexed(
            visibleLines,
            key = { _, it -> "line-${it.lineId.value}" },
            contentType = { _, _ -> "form-line" },
        ) { index, line ->
            val language = LocalAppLanguage.current
            PosCard(padding = PaddingValues(18.dp)) {
                val number = language.digits((lineOffset + index + 1).toString())
                Text(copy(Copy.LINE_NUMBER, number), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                if (foodForm) {
                    FoodDraftSelectionHeader(line)
                    FoodDraftDetails(group.columns, line.values, line.lineId)
                }
                group.columns.filterNot { foodForm && it.readOnly }.forEach { field ->
                    key(field.field) {
                        ScalarEditor(
                            field,
                            line.values[field.field] ?: LocalDraftValue(),
                            !localBusy && !state.formFrozen,
                            isError = state.issue?.let { it.field == field.field && it.lineId == line.lineId } == true,
                            chooseReference = { controller.openReferencePicker(field.field, token, line.lineId) },
                            change = { controller.edit(field.field, it, token, line.lineId) },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { controller.removeLine(line.lineId, token) },
                        enabled = !localBusy && !state.formFrozen && form.lines.size > group.minimumLines,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) { Text((if (openingSource != null) posText(Res.string.pos_workflow_remove_physical_slice_en, Res.string.pos_workflow_remove_physical_slice_ar) else copy(Copy.REMOVE_LINE)) + " · " + number) }
                    if (group.allowDuplicateLines) OutlinedButton(
                        onClick = { controller.duplicateLine(line.lineId, token) },
                        enabled = !localBusy && !state.formFrozen && form.lines.size < group.maximumLines,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.touchTarget(),
                    ) { Text((if (openingSource != null) posText(Res.string.pos_workflow_add_another_physical_slice_en, Res.string.pos_workflow_add_another_physical_slice_ar) else copy(Copy.DUPLICATE_LINE)) + " · " + number) }
                }
            }
        }
        if (openingSource != null && form.lines.isNotEmpty()) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { controller.pageOpeningSlices(token, nextPage = false) },
                    enabled = !localBusy && !state.formFrozen && lineOffset != 0,
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_first_counted_slices_en, Res.string.pos_workflow_first_counted_slices_ar)) }
                OutlinedButton(
                    onClick = { controller.pageOpeningSlices(token, nextPage = true) },
                    enabled = !localBusy && !state.formFrozen && lineOffset + visibleLines.size < form.lines.size,
                    modifier = Modifier.touchTarget(),
                ) { Text(posText(Res.string.pos_workflow_next_counted_slices_en, Res.string.pos_workflow_next_counted_slices_ar)) }
            }
            if (form.lines.size >= group.maximumLines) Notice(posText(Res.string.pos_workflow_this_draft_has_reached_its_entry_lim_en, Res.string.pos_workflow_this_draft_has_reached_its_entry_lim_ar), caution = true, code = "POS-OPS-026", screen = "workflow.form.editor.section")
        }
        if (group.allowBlankLines) item {
            OutlinedButton(
                onClick = { controller.addLine(token) },
                enabled = !localBusy && !state.formFrozen && form.lines.size < group.maximumLines,
                modifier = Modifier.touchTarget(),
            ) { Text(copy(Copy.ADD_LINE)) }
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
    form.descriptor.confirmation?.let { confirmation ->
        item {
            val language = LocalAppLanguage.current
            ConfirmRow(
                language.text(confirmation),
                form.confirmed,
                !localBusy && !state.formFrozen && (openingSource == null || state.openingCanSave),
            ) { controller.confirmForm(it, token) }
        }
    }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.issue?.let { issue ->
                Notice(
                    copy(when {
                        issue.tooLarge -> Copy.INPUT_TOO_LARGE
                        issue.field == LocalField.CONFIRMED -> Copy.CONFIRMATION_REQUIRED
                        else -> Copy.INPUT_INVALID
                    }),
                    caution = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-OPS-025", screen = "workflow.form.editor.section")
            }
            state.stageProblem?.let { Notice(localProblem(it), caution = true, code = "POS-OPS-024", screen = "workflow.form.editor.section") }
            if (!state.formFrozen) FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { controller.stage(token) },
                    enabled = !localBusy && !state.recoveryRequired && (openingSource == null || state.openingCanSave),
                    modifier = Modifier.touchTarget().testTag(PosTestTags.WORKFLOW_STAGE_SUBMIT_BUTTON),
                ) { Text(copy(Copy.STAGE_OPERATION)) }
                OutlinedButton(
                    onClick = {
                        if (form.dirty) onRequestDiscardForm() else controller.discardForm(token)
                    },
                    enabled = !localBusy,
                    modifier = Modifier.touchTarget(),
                ) { Text(copy(Copy.CLOSE)) }
            }
        }
    }
}
