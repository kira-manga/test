package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalReferencePickerState
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalReferencePickerDialog(picker: LocalReferencePickerState, working: Boolean,
    controller: LocalWorkflowController, token: NavigationToken, remoteMasterClient: Boolean = false) {
    val language = LocalAppLanguage.current
    var filter by remember(picker.field, picker.lineId, picker.requested) { mutableStateOf("") }
    val choices = remember(picker.page?.choices, filter) {
        picker.page?.choices.orEmpty().filter { choice ->
            filter.isBlank() ||
                choice.label.english.contains(filter, ignoreCase = true) ||
                choice.label.arabic.contains(filter) ||
                choice.reference.id.value.contains(filter, ignoreCase = true)
        }
    }
    AlertDialog(onDismissRequest = { controller.closeReferencePicker(token) },
        title = { Text(language.text(picker.label)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(posText(Res.string.pos_workflow_active_authorized_records_one_page_a_en, Res.string.pos_workflow_active_authorized_records_one_page_a_ar))
                    OutlinedTextField(picker.exactIdText, { controller.changeReferenceId(it, token) }, enabled = !working,
                        label = { Text(posText(Res.string.pos_workflow_exact_record_id_optional_en, Res.string.pos_workflow_exact_record_id_optional_ar)) }, singleLine = true,
                        isError = picker.invalidId, textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        supportingText = { if (picker.invalidId) Text(posText(Res.string.pos_workflow_enter_a_valid_record_id_en, Res.string.pos_workflow_enter_a_valid_record_id_ar)) },
                        modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { controller.referencePage(token, exact = true) },
                            enabled = !working, modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_look_up_id_en, Res.string.pos_workflow_look_up_id_ar)) }
                        TextButton(onClick = { controller.referencePage(token) }, enabled = !working,
                            modifier = Modifier.touchTarget()) { Text(posText(Res.string.pos_workflow_first_page_refresh_en, Res.string.pos_workflow_first_page_refresh_ar)) }
                        TextButton(onClick = { controller.referencePage(token, next = true) },
                            enabled = !working && picker.page?.nextAfter != null, modifier = Modifier.touchTarget()) {
                            Text(posText(Res.string.pos_workflow_next_page_en, Res.string.pos_workflow_next_page_ar))
                        }
                    }
                    OutlinedTextField(filter, { if (it.length <= 256) filter = it }, enabled = !working,
                        label = { Text(posText(Res.string.pos_workflow_filter_this_page_only_en, Res.string.pos_workflow_filter_this_page_only_ar)) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                }
                item { PosFixedProgressSlot(visible = working) }
                picker.problem?.let { problem -> item { Notice(localReadProblem(problem, remoteMasterClient), caution = true, code = "POS-OPS-006", screen = "reference.picker.dialog") } }
                if (!working && picker.page != null && choices.isEmpty()) item {
                    Text(posText(Res.string.pos_workflow_no_active_matching_records_on_this_p_en, Res.string.pos_workflow_no_active_matching_records_on_this_p_ar),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                items(choices, key = { it.reference.id.value }, contentType = { "reference-picker-choice" }) { choice ->
                    OutlinedButton(onClick = { controller.chooseReference(choice, token) }, enabled = !working,
                        modifier = Modifier.fillMaxWidth().touchTarget()) {
                        Column {
                            Text(language.text(choice.label))
                            Text(choice.reference.id.value, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
                        }
                    }
                }
                picker.page?.notice?.let { notice ->
                    item { SyncMetadataNoticeContent(rawText = language.text(notice), language = language) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { controller.closeReferencePicker(token) }, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_workflow_close_en, Res.string.pos_workflow_close_ar))
        } })
}
