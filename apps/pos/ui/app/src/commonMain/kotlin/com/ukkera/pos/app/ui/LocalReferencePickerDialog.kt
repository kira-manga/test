package com.ukkera.pos.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalReferencePickerState
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalReferencePickerDialog(
    picker: LocalReferencePickerState,
    working: Boolean,
    controller: LocalWorkflowController,
    token: NavigationToken,
    remoteMasterClient: Boolean = false,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    var filter by remember(picker.field, picker.lineId, picker.requested) { mutableStateOf("") }
    var showExactIdLookup by remember(picker.field, picker.lineId) {
        mutableStateOf(picker.invalidId || picker.exactIdText.isNotBlank())
    }
    val choices = remember(picker.page?.choices, filter) {
        picker.page?.choices.orEmpty().filter { choice ->
            filter.isBlank() ||
                choice.label.english.contains(filter, ignoreCase = true) ||
                choice.label.arabic.contains(filter) ||
                choice.reference.id.value.contains(filter, ignoreCase = true)
        }
    }

    PosModalSheet(
        visible = true,
        onDismissRequest = { controller.closeReferencePicker(token) },
        title = language.text(picker.label),
        subtitle = posText(
            Res.string.pos_workflow_active_authorized_records_one_page_a_en,
            Res.string.pos_workflow_active_authorized_records_one_page_a_ar,
        ),
        footer = {
            if (picker.page?.nextAfter != null) {
                PosSecondaryButton(
                    text = posText(Res.string.pos_workflow_next_page_en, Res.string.pos_workflow_next_page_ar),
                    onClick = { controller.referencePage(token, next = true) },
                    enabled = !working,
                )
            }
            TextButton(
                onClick = { controller.closeReferencePicker(token) },
                modifier = Modifier.touchTarget(),
            ) {
                Text(posText(Res.string.pos_workflow_close_en, Res.string.pos_workflow_close_ar))
            }
        },
    ) {
        OutlinedTextField(
            value = filter,
            onValueChange = { if (it.length <= 256) filter = it },
            enabled = !working,
            singleLine = true,
            placeholder = {
                Text(
                    posText(
                        Res.string.pos_w12_b4_ref_search_placeholder_en,
                        Res.string.pos_w12_b4_ref_search_placeholder_ar,
                    ),
                    color = tokens.text.muted,
                )
            },
            leadingIcon = { PosIcon(Glyph.SEARCH, tint = tokens.text.secondary, size = 18.dp) },
            trailingIcon = if (filter.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { filter = "" },
                        enabled = !working,
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(Glyph.CLOSE, tint = tokens.text.secondary, size = 18.dp)
                    }
                }
            } else null,
            shape = RoundedCornerShape(tokens.radius.xl),
            modifier = Modifier.fillMaxWidth(),
        )

        PosFixedProgressSlot(visible = working)

        picker.problem?.let { problem ->
            Notice(
                localReadProblem(problem, remoteMasterClient),
                caution = true,
                code = "POS-OPS-006",
                screen = "reference.picker.dialog",
            )
        }

        if (!working && picker.page != null && choices.isEmpty()) {
            PosEmptyState(
                glyph = Glyph.SEARCH,
                title = posText(
                    Res.string.pos_workflow_no_active_matching_records_on_this_p_en,
                    Res.string.pos_workflow_no_active_matching_records_on_this_p_ar,
                ),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(
                    choices,
                    key = { it.reference.id.value },
                    contentType = { "reference-picker-choice" },
                ) { choice ->
                    Surface(
                        onClick = { controller.chooseReference(choice, token) },
                        enabled = !working,
                        shape = RoundedCornerShape(tokens.radius.xl),
                        color = tokens.surface.card,
                        border = BorderStroke(1.dp, tokens.border.default),
                        modifier = Modifier.fillMaxWidth().touchTarget(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val displayLabel = sanitizeDisplayTitle(
                                raw = language.text(choice.label),
                                fallback = posText(
                                    Res.string.pos_w18_details_item_fallback_en,
                                    Res.string.pos_w18_details_item_fallback_ar,
                                ),
                            )
                            Text(
                                text = displayLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.text.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            PosIcon(Glyph.CHEVRON_RIGHT, tint = tokens.text.muted, size = 18.dp)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosChip(
                selected = showExactIdLookup,
                enabled = !working,
                onClick = { showExactIdLookup = !showExactIdLookup },
                label = posText(Res.string.pos_workflow_find_by_id_en, Res.string.pos_workflow_find_by_id_ar),
                leadingGlyph = if (showExactIdLookup) Glyph.CHEVRON_DOWN else Glyph.SEARCH,
            )
            TextButton(
                onClick = { controller.referencePage(token) },
                enabled = !working,
                modifier = Modifier.touchTarget(),
            ) {
                PosIcon(Glyph.REFRESH, tint = tokens.text.secondary, size = 16.dp)
                Text(" " + posText(Res.string.pos_workflow_first_page_refresh_en, Res.string.pos_workflow_first_page_refresh_ar))
            }
        }

        AnimatedVisibility(visible = showExactIdLookup) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = picker.exactIdText,
                    onValueChange = { controller.changeReferenceId(it, token) },
                    enabled = !working,
                    label = {
                        Text(
                            posText(
                                Res.string.pos_workflow_exact_record_id_optional_en,
                                Res.string.pos_workflow_exact_record_id_optional_ar,
                            ),
                        )
                    },
                    singleLine = true,
                    isError = picker.invalidId,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                    supportingText = {
                        if (picker.invalidId) {
                            Text(
                                posText(
                                    Res.string.pos_workflow_enter_a_valid_record_id_en,
                                    Res.string.pos_workflow_enter_a_valid_record_id_ar,
                                ),
                            )
                        }
                    },
                    shape = RoundedCornerShape(tokens.radius.xl),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_workflow_look_up_id_en, Res.string.pos_workflow_look_up_id_ar),
                        onClick = { controller.referencePage(token, exact = true) },
                        enabled = !working,
                    )
                }
            }
        }

        picker.page?.notice?.let { notice ->
            SyncMetadataNoticeContent(rawText = language.text(notice), language = language)
        }
    }
}
