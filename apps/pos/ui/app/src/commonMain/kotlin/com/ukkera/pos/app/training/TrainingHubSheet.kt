package com.ukkera.pos.app.training

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalUkkeraTokens
import com.ukkera.pos.app.ui.PosChip
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosModalSheet
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.PosSpotlightStepUi
import com.ukkera.pos.app.ui.SpotlightAnchorRegistry
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.posText

/** Language-independent test tags for the Guided Training Hub and controls. */
public object TrainingHubTestTags {
    public const val HUB_SHEET: String = "training-hub-sheet"
    public const val HUB_LIVE_BANNER: String = "training-hub-live-banner"
    public const val HUB_OPEN_SANDBOX_BUTTON: String = "training-hub-open-sandbox"
    public const val HUB_RECOMMENDED_CARD: String = "training-hub-recommended-card"
    public const val HUB_FULL_TOUR_BUTTON: String = "training-hub-full-tour-button"
    public const val HUB_MODES_GUIDE: String = "training-hub-modes-guide"

    public fun audienceChip(audience: TrainingAudience): String =
        "training-hub-filter-${audience.name.lowercase()}"

    public fun moduleCard(moduleId: TrainingModuleId): String =
        "training-hub-module-${moduleId.name.lowercase()}"

    public fun moduleStartButton(moduleId: TrainingModuleId): String =
        "training-hub-start-${moduleId.name.lowercase()}"
}

/**
 * Resolves the best spotlight anchor ID for [step] against the live [registry], preferring the
 * primary [TrainingStep.anchorId] and gracefully falling back to the first mounted fallback anchor.
 */
public fun resolveSpotlightAnchorId(
    step: TrainingStep,
    registry: SpotlightAnchorRegistry?,
): String? {
    if (registry == null) return step.anchorId
    val primary = step.anchorId
    if (primary != null && registry.boundsFor(primary) != null) return primary
    val fallback = step.fallbackAnchorIds.firstOrNull { registry.boundsFor(it) != null }
    return fallback ?: primary
}

/**
 * Converts [TrainingTourState] + Compose string resources into [PosSpotlightStepUi] ready to pass
 * directly into [com.ukkera.pos.app.ui.PosSpotlightHost].
 */
@Composable
public fun buildSpotlightStepUi(
    state: TrainingTourState,
    registry: SpotlightAnchorRegistry? = null,
    language: AppLanguage = LocalAppLanguage.current,
): PosSpotlightStepUi? {
    val module = state.activeModule ?: return null
    val step = state.activeStep ?: return null

    val stepNumber = state.stepIndex + 1
    val totalSteps = module.steps.size.coerceAtLeast(1)
    val resolvedAnchor = resolveSpotlightAnchorId(step, registry)

    val nextLabel = when {
        state.isLastStepOverall -> posText(Res.string.pos_w17_trn_btn_finish_en, Res.string.pos_w17_trn_btn_finish_ar)
        state.isLastStepInModule && state.fullWalkthroughActive ->
            posText(Res.string.pos_w17_trn_btn_next_module_en, Res.string.pos_w17_trn_btn_next_module_ar)
        else -> posText(Res.string.pos_w17_trn_btn_next_en, Res.string.pos_w17_trn_btn_next_ar)
    }

    val visualContent: (@Composable () -> Unit)? = step.visualKind?.let { kind ->
        { TrainingVisualDiagram(kind = kind) }
    }

    return PosSpotlightStepUi(
        stepNumber = stepNumber,
        totalSteps = totalSteps,
        moduleBadge = posText(module.badge),
        title = posText(step.title),
        whatText = posText(step.what),
        actionText = posText(step.action),
        whyText = posText(step.why),
        anchorId = resolvedAnchor,
        preferredPlacement = step.preferredPlacement,
        allowTargetTap = state.allowTargetTapForCurrentStep,
        canGoBack = state.canGoBack,
        isLastStep = state.isLastStepOverall,
        nextLabel = nextLabel,
        backLabel = posText(Res.string.pos_w17_trn_btn_back_en, Res.string.pos_w17_trn_btn_back_ar),
        skipLabel = posText(Res.string.pos_w17_trn_btn_skip_en, Res.string.pos_w17_trn_btn_skip_ar),
        restartLabel = posText(Res.string.pos_w17_trn_btn_restart_en, Res.string.pos_w17_trn_btn_restart_ar),
        stepCounterText = posText(
            Res.string.pos_w17_trn_step_counter_en,
            Res.string.pos_w17_trn_step_counter_ar,
            language.digits(stepNumber.toString()),
            language.digits(totalSteps.toString()),
        ),
        whatLabel = posText(Res.string.pos_w17_trn_label_what_en, Res.string.pos_w17_trn_label_what_ar),
        actionLabel = posText(Res.string.pos_w17_trn_label_action_en, Res.string.pos_w17_trn_label_action_ar),
        whyLabel = posText(Res.string.pos_w17_trn_label_why_en, Res.string.pos_w17_trn_label_why_ar),
        visualContent = visualContent,
    )
}

/**
 * Interactive Guided Training Hub modal sheet / centered wide dialog.
 *
 * Surfaces a contextual recommendation for the current screen, a full 10-module tour CTA,
 * an expandable Single-Device vs. Multi-Device Store quick guide, audience filter chips,
 * and a responsive 2-column (wide) / 1-column (phone) module catalog.
 */
@Composable
public fun TrainingHubSheet(
    visible: Boolean,
    tourState: TrainingTourState,
    isLiveWorkspace: Boolean,
    onDismiss: () -> Unit,
    onStartModule: (TrainingModuleId) -> Unit,
    onStartFullWalkthrough: () -> Unit,
    modifier: Modifier = Modifier,
    onSwitchToSandbox: (() -> Unit)? = null,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    var selectedAudience by remember { mutableStateOf(TrainingAudience.ALL) }

    val recommendedModule = remember(tourState.hubContextArea) {
        TrainingCurriculum.recommendedModuleForArea(tourState.hubContextArea)
    }
    val rankedModules = remember(tourState.hubContextArea, selectedAudience) {
        val ordered = TrainingCurriculum.modulesForArea(tourState.hubContextArea)
        TrainingCurriculum.filterByAudience(ordered, selectedAudience)
    }

    PosModalSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = posText(Res.string.pos_w17_trn_hub_title_en, Res.string.pos_w17_trn_hub_title_ar),
        subtitle = posText(Res.string.pos_w18_trn_hub_subtitle_en, Res.string.pos_w18_trn_hub_subtitle_ar),
        maxDialogWidth = 760.dp,
        modifier = modifier.testTag(TrainingHubTestTags.HUB_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
        ) {
            // 1. Calm read-only live workspace banner + optional Practice Sandbox button
            if (isLiveWorkspace) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(TrainingHubTestTags.HUB_LIVE_BANNER),
                    color = tokens.status.info.surface,
                    shape = RoundedCornerShape(tokens.radius.xl),
                    border = BorderStroke(1.dp, tokens.status.info.border),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(tokens.spacing.space3),
                        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                        ) {
                            PosIcon(
                                glyph = Glyph.SHIELD,
                                tint = tokens.status.info.text,
                                modifier = Modifier.padding(top = 2.dp).size(18.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = posText(
                                        Res.string.pos_w17_trn_hub_live_banner_title_en,
                                        Res.string.pos_w17_trn_hub_live_banner_title_ar,
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.status.info.text,
                                )
                                Text(
                                    text = posText(
                                        Res.string.pos_w17_trn_hub_live_banner_body_en,
                                        Res.string.pos_w17_trn_hub_live_banner_body_ar,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.status.info.text,
                                )
                            }
                        }
                        if (onSwitchToSandbox != null) {
                            PosSecondaryButton(
                                text = posText(
                                    Res.string.pos_w17_trn_hub_open_sandbox_en,
                                    Res.string.pos_w17_trn_hub_open_sandbox_ar,
                                ),
                                onClick = onSwitchToSandbox,
                                glyph = Glyph.COMPASS,
                                modifier = Modifier.testTag(TrainingHubTestTags.HUB_OPEN_SANDBOX_BUTTON),
                            )
                        }
                    }
                }
            }

            // 2. Contextual "Recommended for this screen" card
            if (recommendedModule != null) {
                val isCompleted = recommendedModule.id in tourState.completedModules
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(TrainingHubTestTags.HUB_RECOMMENDED_CARD),
                    color = tokens.brand.container,
                    shape = RoundedCornerShape(tokens.radius.xxl),
                    border = BorderStroke(1.5.dp, tokens.brand.containerBorder),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(tokens.spacing.space4),
                        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                        ) {
                            StatusPill(
                                text = posText(
                                    Res.string.pos_w17_trn_hub_recommended_badge_en,
                                    Res.string.pos_w17_trn_hub_recommended_badge_ar,
                                ),
                                info = true,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (isCompleted) {
                                StatusPill(
                                    text = posText(
                                        Res.string.pos_w17_trn_hub_status_completed_en,
                                        Res.string.pos_w17_trn_hub_status_completed_ar,
                                    ),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                        ) {
                            Surface(
                                color = tokens.surface.card,
                                shape = RoundedCornerShape(tokens.radius.lg),
                                border = BorderStroke(1.dp, tokens.brand.containerBorder),
                            ) {
                                PosIcon(
                                    glyph = recommendedModule.glyph,
                                    tint = tokens.brand.primary,
                                    modifier = Modifier.padding(10.dp).size(20.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = posText(recommendedModule.title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.brand.onContainer,
                                )
                                Text(
                                    text = posText(recommendedModule.summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.text.secondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = posText(
                                    Res.string.pos_w17_trn_hub_step_count_en,
                                    Res.string.pos_w17_trn_hub_step_count_ar,
                                    language.digits(recommendedModule.steps.size.toString()),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.brand.onContainer,
                            )
                            PosPrimaryButton(
                                text = if (isCompleted) {
                                    posText(Res.string.pos_w17_trn_hub_btn_replay_en, Res.string.pos_w17_trn_hub_btn_replay_ar)
                                } else {
                                    posText(Res.string.pos_w17_trn_hub_btn_start_en, Res.string.pos_w17_trn_hub_btn_start_ar)
                                },
                                onClick = { onStartModule(recommendedModule.id) },
                                glyph = Glyph.PLAY,
                            )
                        }
                    }
                }
            }

            // 3. Full 10-Module Guided Tour Card + Completion Progress
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface.card,
                shape = RoundedCornerShape(tokens.radius.xxl),
                border = BorderStroke(1.dp, tokens.border.default),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(tokens.spacing.space4),
                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                    ) {
                        Surface(
                            color = tokens.brand.container,
                            shape = RoundedCornerShape(tokens.radius.lg),
                        ) {
                            PosIcon(
                                glyph = Glyph.BOOK_OPEN,
                                tint = tokens.brand.primary,
                                modifier = Modifier.padding(10.dp).size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = posText(
                                    Res.string.pos_w17_trn_hub_full_tour_title_en,
                                    Res.string.pos_w17_trn_hub_full_tour_title_ar,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.text.primary,
                            )
                            Text(
                                text = posText(
                                    Res.string.pos_w18_trn_hub_full_tour_subtitle_en,
                                    Res.string.pos_w18_trn_hub_full_tour_subtitle_ar,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.text.secondary,
                            )
                        }
                    }

                    // Overall progress bar
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = posText(
                                Res.string.pos_w17_trn_hub_progress_label_en,
                                Res.string.pos_w17_trn_hub_progress_label_ar,
                                language.digits(tourState.completedModules.size.toString()),
                                language.digits(TrainingCurriculum.modules.size.toString()),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.text.secondary,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(tokens.radius.pill))
                                .background(tokens.surface.sunken),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(tourState.overallCompletionFraction)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(tokens.radius.pill))
                                    .background(tokens.status.success.main),
                            )
                        }
                    }

                    PosPrimaryButton(
                        text = posText(
                            Res.string.pos_w17_trn_hub_full_tour_cta_en,
                            Res.string.pos_w17_trn_hub_full_tour_cta_ar,
                        ),
                        onClick = onStartFullWalkthrough,
                        glyph = Glyph.PLAY,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TrainingHubTestTags.HUB_FULL_TOUR_BUTTON),
                    )
                }
            }

            // 4. Expandable Solo Mode vs. Team / Multi-Device Mode Quick Guide
            ExpandableDetailsSection(
                title = posText(
                    Res.string.pos_w18_trn_hub_modes_guide_title_en,
                    Res.string.pos_w18_trn_hub_modes_guide_title_ar,
                ),
                subtitle = posText(
                    Res.string.pos_w18_trn_hub_modes_guide_subtitle_en,
                    Res.string.pos_w18_trn_hub_modes_guide_subtitle_ar,
                ),
                tag = TrainingHubTestTags.HUB_MODES_GUIDE,
            ) {
                SingleVsMultiDeviceVisualCard()
            }

            // 5. Audience Filter Chips + Module Catalog Heading
            Text(
                text = posText(
                    Res.string.pos_w17_trn_hub_modules_heading_en,
                    Res.string.pos_w17_trn_hub_modules_heading_ar,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = tokens.text.primary,
                modifier = Modifier.semantics { heading() },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
            ) {
                TrainingAudience.entries.forEach { audience ->
                    PosChip(
                        selected = selectedAudience == audience,
                        onClick = { selectedAudience = audience },
                        label = audienceLabel(audience),
                        modifier = Modifier.testTag(TrainingHubTestTags.audienceChip(audience)),
                    )
                }
            }

            // 6. Responsive 2-col (wide) / 1-col (phone) Module Grid
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val columns = if (maxWidth >= 560.dp) 2 else 1
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                ) {
                    rankedModules.chunked(columns).forEach { rowModules ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                        ) {
                            rowModules.forEach { module ->
                                TrainingModuleCard(
                                    module = module,
                                    completed = module.id in tourState.completedModules,
                                    onStart = { onStartModule(module.id) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (columns == 2 && rowModules.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrainingModuleCard(
    module: TrainingModule,
    completed: Boolean,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val numberText = language.digits(module.number.toString().padStart(2, '0'))

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TrainingHubTestTags.moduleCard(module.id)),
        color = tokens.surface.card,
        shape = RoundedCornerShape(tokens.radius.xxl),
        border = BorderStroke(
            1.dp,
            if (completed) tokens.status.success.border else tokens.border.default,
        ),
        shadowElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(tokens.spacing.space4),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
            ) {
                Surface(
                    color = tokens.brand.container,
                    shape = RoundedCornerShape(tokens.radius.md),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        PosIcon(
                            glyph = module.glyph,
                            tint = tokens.brand.primary,
                            size = 15.dp,
                        )
                        Text(
                            text = numberText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.brand.onContainer,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (completed) {
                    StatusPill(
                        text = posText(
                            Res.string.pos_w17_trn_hub_status_completed_en,
                            Res.string.pos_w17_trn_hub_status_completed_ar,
                        ),
                    )
                } else {
                    StatusPill(
                        text = audienceLabel(module.audience),
                        info = true,
                    )
                }
            }

            Text(
                text = posText(module.title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = tokens.text.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = posText(module.summary),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = posText(
                        Res.string.pos_w17_trn_hub_step_count_en,
                        Res.string.pos_w17_trn_hub_step_count_ar,
                        language.digits(module.steps.size.toString()),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.text.muted,
                )
                if (completed) {
                    PosSecondaryButton(
                        text = posText(Res.string.pos_w17_trn_hub_btn_replay_en, Res.string.pos_w17_trn_hub_btn_replay_ar),
                        onClick = onStart,
                        glyph = Glyph.REFRESH,
                        modifier = Modifier.testTag(TrainingHubTestTags.moduleStartButton(module.id)),
                    )
                } else {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_w17_trn_hub_btn_start_en, Res.string.pos_w17_trn_hub_btn_start_ar),
                        onClick = onStart,
                        glyph = Glyph.PLAY,
                        modifier = Modifier.testTag(TrainingHubTestTags.moduleStartButton(module.id)),
                    )
                }
            }
        }
    }
}

@Composable
private fun audienceLabel(audience: TrainingAudience): String = when (audience) {
    TrainingAudience.ALL -> posText(Res.string.pos_w17_trn_audience_all_en, Res.string.pos_w17_trn_audience_all_ar)
    TrainingAudience.OWNER -> posText(Res.string.pos_w17_trn_audience_owner_en, Res.string.pos_w17_trn_audience_owner_ar)
    TrainingAudience.MANAGER -> posText(Res.string.pos_w17_trn_audience_manager_en, Res.string.pos_w17_trn_audience_manager_ar)
    TrainingAudience.CASHIER -> posText(Res.string.pos_w17_trn_audience_cashier_en, Res.string.pos_w17_trn_audience_cashier_ar)
}
