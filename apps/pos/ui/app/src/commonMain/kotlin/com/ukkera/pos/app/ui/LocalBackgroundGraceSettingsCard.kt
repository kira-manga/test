package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.training.TrainingAnchorIds
import com.ukkera.pos.types.BackgroundGracePreset
import com.ukkera.pos.types.PosBackgroundGraceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reactive [StateFlow] bridge over [PosBackgroundGraceStore] so the Settings UI reflects preset
 * changes immediately across recompositions and platform storage reloads.
 */
internal object BackgroundGracePreferenceState {
    private val mutablePreset = MutableStateFlow(PosBackgroundGraceStore.current())
    val preset: StateFlow<BackgroundGracePreset> = mutablePreset.asStateFlow()

    init {
        PosBackgroundGraceStore.addListener { updated ->
            mutablePreset.value = updated
        }
    }

    fun syncFromStore(): BackgroundGracePreset {
        val latest = PosBackgroundGraceStore.current()
        mutablePreset.value = latest
        return latest
    }

    fun select(preset: BackgroundGracePreset) {
        PosBackgroundGraceStore.set(preset)
    }
}

@Composable
internal fun backgroundGracePresetLabel(preset: BackgroundGracePreset): String = when (preset) {
    BackgroundGracePreset.FIVE_MINUTES -> posText(
        Res.string.pos_w16_bg_grace_preset_5m_en,
        Res.string.pos_w16_bg_grace_preset_5m_ar,
    )
    BackgroundGracePreset.FIFTEEN_MINUTES -> posText(
        Res.string.pos_w16_bg_grace_preset_15m_en,
        Res.string.pos_w16_bg_grace_preset_15m_ar,
    )
    BackgroundGracePreset.THIRTY_MINUTES -> posText(
        Res.string.pos_w16_bg_grace_preset_30m_en,
        Res.string.pos_w16_bg_grace_preset_30m_ar,
    )
    BackgroundGracePreset.ONE_HOUR -> posText(
        Res.string.pos_w16_bg_grace_preset_60m_en,
        Res.string.pos_w16_bg_grace_preset_60m_ar,
    )
    BackgroundGracePreset.FOUR_HOURS -> posText(
        Res.string.pos_w16_bg_grace_preset_240m_en,
        Res.string.pos_w16_bg_grace_preset_240m_ar,
    )
}

/**
 * Per-device Background Stay-Signed-In Timeout settings card shown inside the Settings hub.
 * Updates [PosBackgroundGraceStore] immediately without touching Master authority or committed data.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalBackgroundGraceSettingsCard(
    modifier: Modifier = Modifier,
) {
    val selectedPreset by BackgroundGracePreferenceState.preset.collectAsState()
    var savedFeedback by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        BackgroundGracePreferenceState.syncFromStore()
        onDispose {}
    }

    PosCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings-background-grace-card")
            .spotlightAnchor(TrainingAnchorIds.SETTINGS_BACKGROUND_GRACE),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(color = Mint, shape = RoundedCornerShape(12.dp)) {
                PosIcon(
                    glyph = Glyph.CLOCK,
                    tint = PrimaryEmerald,
                    modifier = Modifier.padding(10.dp).size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = posText(
                        Res.string.pos_w16_bg_grace_title_en,
                        Res.string.pos_w16_bg_grace_title_ar,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = posText(
                        Res.string.pos_w16_bg_grace_subtitle_en,
                        Res.string.pos_w16_bg_grace_subtitle_ar,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BackgroundGracePreset.entries.forEach { preset ->
                val isSelected = preset == selectedPreset
                PosChip(
                    selected = isSelected,
                    onClick = {
                        BackgroundGracePreferenceState.select(preset)
                        savedFeedback = true
                    },
                    label = backgroundGracePresetLabel(preset),
                    leadingGlyph = if (isSelected) Glyph.CHECK else Glyph.CLOCK,
                    modifier = Modifier.testTag("settings-background-grace-chip-${preset.id}"),
                )
            }
        }

        val selectedLabel = backgroundGracePresetLabel(selectedPreset)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = posText(
                    Res.string.pos_w16_bg_grace_current_en,
                    Res.string.pos_w16_bg_grace_current_ar,
                    selectedLabel,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
            )
            if (savedFeedback) {
                Text(
                    text = posText(
                        Res.string.pos_w16_bg_grace_saved_en,
                        Res.string.pos_w16_bg_grace_saved_ar,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = PrimaryEmerald,
                )
            }
        }
    }
}
