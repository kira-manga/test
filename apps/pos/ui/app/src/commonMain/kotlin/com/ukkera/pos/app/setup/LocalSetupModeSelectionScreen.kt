package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosTestTags
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/**
 * Explicit original setup-mode selection. LIVE continues to the existing production setup
 * service. TRAINING creates or reopens one separately rooted, separately keyed, separately
 * identified synthetic training composition. This selection never changes an existing
 * composition's mode and never promotes training into live.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun LocalSetupModeSelectionScreen(
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onLive: () -> Unit,
    onTraining: (LocalTrainingCompositionSlot) -> Unit,
    onBack: () -> Unit,
) {
    CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
        PosTheme {
            Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = onBack,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                PosIcon(Glyph.BACK, tint = TextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(posText(Res.string.pos_setup_back_to_device_choices_en, Res.string.pos_setup_back_to_device_choices_ar))
                            }
                            OutlinedButton(
                                onClick = { onLanguageChange(language.toggle()) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) {
                                Text(if (language == AppLanguage.ENGLISH) "العربية" else "English")
                            }
                        }

                        PosPrimaryButton(
                            text = posText(Res.string.pos_setup_branch_setup_en, Res.string.pos_setup_branch_setup_ar),
                            onClick = onLive,
                            modifier = Modifier.fillMaxWidth().testTag(PosTestTags.SETUP_MODE_LIVE_BUTTON),
                        )
                        TextButton(
                            onClick = { onTraining(LocalTrainingCompositionSlot.entries.first()) },
                            modifier = Modifier.fillMaxWidth().touchTarget().testTag(PosTestTags.SETUP_MODE_DEMO_BUTTON),
                        ) { Text(posText(Res.string.pos_setup_try_demo_mode_en, Res.string.pos_setup_try_demo_mode_ar)) }
                    }
                }
            }
        }
    }
}

