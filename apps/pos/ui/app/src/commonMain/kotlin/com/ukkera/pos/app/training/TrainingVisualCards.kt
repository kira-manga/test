package com.ukkera.pos.app.training

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.LocalUkkeraTokens
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.posText

/** Dispatches a [TrainingVisualKind] to its bilingual visual diagram component. */
@Composable
public fun TrainingVisualDiagram(
    kind: TrainingVisualKind,
    modifier: Modifier = Modifier,
) {
    when (kind) {
        TrainingVisualKind.SINGLE_VS_MULTI_DEVICE -> SingleVsMultiDeviceVisualCard(modifier = modifier)
        TrainingVisualKind.PAIRING_FLOW -> MultiDevicePairingVisualCard(modifier = modifier)
        TrainingVisualKind.ROLE_ACCESS_MATRIX -> RoleAccessMatrixVisualCard(modifier = modifier)
        TrainingVisualKind.OWNER_ONBOARDING_FLOW -> OwnerOnboardingVisualCard(modifier = modifier)
    }
}

/**
 * Side-by-side (wide) or stacked (compact) visual comparison of Solo Mode
 * vs. Team / Multi-Device Mode in EN LTR and AR RTL, plus the Settings -> Store Mode note.
 */
@Composable
public fun SingleVsMultiDeviceVisualCard(
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 460.dp
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                ) {
                    StoreModeOptionCard(
                        glyph = Glyph.GRID,
                        title = posText(Res.string.pos_w18_trn_vis_solo_title_en, Res.string.pos_w18_trn_vis_solo_title_ar),
                        badge = posText(Res.string.pos_w17_trn_vis_single_badge_en, Res.string.pos_w17_trn_vis_single_badge_ar),
                        body = posText(Res.string.pos_w17_trn_vis_single_body_en, Res.string.pos_w17_trn_vis_single_body_ar),
                        bestFor = posText(Res.string.pos_w17_trn_vis_single_best_en, Res.string.pos_w17_trn_vis_single_best_ar),
                        accentBg = tokens.brand.container,
                        accentBorder = tokens.brand.containerBorder,
                        accentIconTint = tokens.brand.primary,
                        infoBadge = true,
                        modifier = Modifier.weight(1f),
                    )
                    StoreModeOptionCard(
                        glyph = Glyph.DEVICES,
                        title = posText(Res.string.pos_w18_trn_vis_team_title_en, Res.string.pos_w18_trn_vis_team_title_ar),
                        badge = posText(Res.string.pos_w17_trn_vis_multi_badge_en, Res.string.pos_w17_trn_vis_multi_badge_ar),
                        body = posText(Res.string.pos_w17_trn_vis_multi_body_en, Res.string.pos_w17_trn_vis_multi_body_ar),
                        bestFor = posText(Res.string.pos_w17_trn_vis_multi_best_en, Res.string.pos_w17_trn_vis_multi_best_ar),
                        accentBg = tokens.status.success.surface,
                        accentBorder = tokens.status.success.border,
                        accentIconTint = tokens.status.success.action,
                        infoBadge = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                ) {
                    StoreModeOptionCard(
                        glyph = Glyph.GRID,
                        title = posText(Res.string.pos_w18_trn_vis_solo_title_en, Res.string.pos_w18_trn_vis_solo_title_ar),
                        badge = posText(Res.string.pos_w17_trn_vis_single_badge_en, Res.string.pos_w17_trn_vis_single_badge_ar),
                        body = posText(Res.string.pos_w17_trn_vis_single_body_en, Res.string.pos_w17_trn_vis_single_body_ar),
                        bestFor = posText(Res.string.pos_w17_trn_vis_single_best_en, Res.string.pos_w17_trn_vis_single_best_ar),
                        accentBg = tokens.brand.container,
                        accentBorder = tokens.brand.containerBorder,
                        accentIconTint = tokens.brand.primary,
                        infoBadge = true,
                    )
                    StoreModeOptionCard(
                        glyph = Glyph.DEVICES,
                        title = posText(Res.string.pos_w18_trn_vis_team_title_en, Res.string.pos_w18_trn_vis_team_title_ar),
                        badge = posText(Res.string.pos_w17_trn_vis_multi_badge_en, Res.string.pos_w17_trn_vis_multi_badge_ar),
                        body = posText(Res.string.pos_w17_trn_vis_multi_body_en, Res.string.pos_w17_trn_vis_multi_body_ar),
                        bestFor = posText(Res.string.pos_w17_trn_vis_multi_best_en, Res.string.pos_w17_trn_vis_multi_best_ar),
                        accentBg = tokens.status.success.surface,
                        accentBorder = tokens.status.success.border,
                        accentIconTint = tokens.status.success.action,
                        infoBadge = false,
                    )
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = tokens.status.info.surface,
            shape = RoundedCornerShape(tokens.radius.md),
            border = BorderStroke(1.dp, tokens.status.info.border),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PosIcon(
                    glyph = Glyph.INFO,
                    tint = tokens.status.info.text,
                    size = 14.dp,
                )
                Text(
                    text = posText(
                        Res.string.pos_w18_trn_vis_modes_switch_note_en,
                        Res.string.pos_w18_trn_vis_modes_switch_note_ar,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.status.info.text,
                )
            }
        }
    }
}

/**
 * Clean 4-step visual strip showing the first-login Owner Onboarding Wizard in EN LTR and AR RTL:
 * 1. Solo or Team Mode -> 2. Cash Drawer & Safe -> 3. Default Supplier -> 4. Pair Devices (Team).
 */
@Composable
public fun OwnerOnboardingVisualCard(
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val steps = listOf(
        Triple(
            language.digits("1"),
            posText(Res.string.pos_w18_trn_vis_onb_step1_title_en, Res.string.pos_w18_trn_vis_onb_step1_title_ar),
            posText(Res.string.pos_w18_trn_vis_onb_step1_sub_en, Res.string.pos_w18_trn_vis_onb_step1_sub_ar),
        ),
        Triple(
            language.digits("2"),
            posText(Res.string.pos_w18_trn_vis_onb_step2_title_en, Res.string.pos_w18_trn_vis_onb_step2_title_ar),
            posText(Res.string.pos_w18_trn_vis_onb_step2_sub_en, Res.string.pos_w18_trn_vis_onb_step2_sub_ar),
        ),
        Triple(
            language.digits("3"),
            posText(Res.string.pos_w18_trn_vis_onb_step3_title_en, Res.string.pos_w18_trn_vis_onb_step3_title_ar),
            posText(Res.string.pos_w18_trn_vis_onb_step3_sub_en, Res.string.pos_w18_trn_vis_onb_step3_sub_ar),
        ),
        Triple(
            language.digits("4"),
            posText(Res.string.pos_w18_trn_vis_onb_step4_title_en, Res.string.pos_w18_trn_vis_onb_step4_title_ar),
            posText(Res.string.pos_w18_trn_vis_onb_step4_sub_en, Res.string.pos_w18_trn_vis_onb_step4_sub_ar),
        ),
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            when {
                maxWidth >= 560.dp -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        steps.forEachIndexed { index, (num, title, subtitle) ->
                            PairingStepNode(
                                stepNumber = num,
                                title = title,
                                subtitle = subtitle,
                                isFinal = index == steps.lastIndex,
                                modifier = Modifier.weight(1f),
                            )
                            if (index < steps.lastIndex) {
                                PosIcon(
                                    glyph = Glyph.ARROW_FORWARD,
                                    tint = tokens.brand.primary,
                                    size = 14.dp,
                                )
                            }
                        }
                    }
                }
                maxWidth >= 340.dp -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(steps.subList(0, 2), steps.subList(2, 4)).forEachIndexed { rowIndex, rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                rowItems.forEachIndexed { colIndex, (num, title, subtitle) ->
                                    val absoluteIndex = rowIndex * 2 + colIndex
                                    PairingStepNode(
                                        stepNumber = num,
                                        title = title,
                                        subtitle = subtitle,
                                        isFinal = absoluteIndex == steps.lastIndex,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (colIndex == 0) {
                                        PosIcon(
                                            glyph = Glyph.ARROW_FORWARD,
                                            tint = tokens.brand.primary,
                                            size = 14.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        steps.forEachIndexed { index, (num, title, subtitle) ->
                            PairingStepNode(
                                stepNumber = num,
                                title = title,
                                subtitle = subtitle,
                                isFinal = index == steps.lastIndex,
                            )
                        }
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = tokens.status.success.surface,
            shape = RoundedCornerShape(tokens.radius.md),
            border = BorderStroke(1.dp, tokens.status.success.border),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PosIcon(
                    glyph = Glyph.CHECK_CIRCLE,
                    tint = tokens.status.success.text,
                    size = 14.dp,
                )
                Text(
                    text = posText(
                        Res.string.pos_w18_trn_vis_onb_footer_en,
                        Res.string.pos_w18_trn_vis_onb_footer_ar,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.status.success.text,
                )
            }
        }
    }
}

@Composable
private fun StoreModeOptionCard(
    glyph: Glyph,
    title: String,
    badge: String,
    body: String,
    bestFor: String,
    accentBg: Color,
    accentBorder: Color,
    accentIconTint: Color,
    infoBadge: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surface.card,
        shape = RoundedCornerShape(tokens.radius.xl),
        border = BorderStroke(1.dp, accentBorder),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(tokens.spacing.space3),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
            ) {
                Surface(
                    color = accentBg,
                    shape = RoundedCornerShape(tokens.radius.md),
                ) {
                    PosIcon(
                        glyph = glyph,
                        tint = accentIconTint,
                        modifier = Modifier.padding(6.dp).size(16.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.text.primary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(text = badge, info = infoBadge)
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.primary,
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = tokens.surface.sunken,
                shape = RoundedCornerShape(tokens.radius.md),
            ) {
                Text(
                    text = bestFor,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.text.secondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/**
 * 3-step visual diagram explaining local store Wi-Fi/LAN pairing between Master and Client registers.
 */
@Composable
public fun MultiDevicePairingVisualCard(
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val steps = listOf(
        Triple(
            language.digits("1"),
            posText(Res.string.pos_w17_trn_vis_pair_step1_title_en, Res.string.pos_w17_trn_vis_pair_step1_title_ar),
            posText(Res.string.pos_w17_trn_vis_pair_step1_sub_en, Res.string.pos_w17_trn_vis_pair_step1_sub_ar),
        ),
        Triple(
            language.digits("2"),
            posText(Res.string.pos_w17_trn_vis_pair_step2_title_en, Res.string.pos_w17_trn_vis_pair_step2_title_ar),
            posText(Res.string.pos_w17_trn_vis_pair_step2_sub_en, Res.string.pos_w17_trn_vis_pair_step2_sub_ar),
        ),
        Triple(
            language.digits("3"),
            posText(Res.string.pos_w17_trn_vis_pair_step3_title_en, Res.string.pos_w17_trn_vis_pair_step3_title_ar),
            posText(Res.string.pos_w17_trn_vis_pair_step3_sub_en, Res.string.pos_w17_trn_vis_pair_step3_sub_ar),
        ),
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 460.dp
            if (wide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    steps.forEachIndexed { index, (num, title, subtitle) ->
                        PairingStepNode(
                            stepNumber = num,
                            title = title,
                            subtitle = subtitle,
                            isFinal = index == steps.lastIndex,
                            modifier = Modifier.weight(1f),
                        )
                        if (index < steps.lastIndex) {
                            PosIcon(
                                glyph = Glyph.ARROW_FORWARD,
                                tint = tokens.brand.primary,
                                size = 16.dp,
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    steps.forEachIndexed { index, (num, title, subtitle) ->
                        PairingStepNode(
                            stepNumber = num,
                            title = title,
                            subtitle = subtitle,
                            isFinal = index == steps.lastIndex,
                        )
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = tokens.status.info.surface,
            shape = RoundedCornerShape(tokens.radius.md),
            border = BorderStroke(1.dp, tokens.status.info.border),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PosIcon(
                    glyph = Glyph.SHIELD,
                    tint = tokens.status.info.text,
                    size = 14.dp,
                )
                Text(
                    text = posText(Res.string.pos_w17_trn_vis_pair_footer_en, Res.string.pos_w17_trn_vis_pair_footer_ar),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.status.info.text,
                )
            }
        }
    }
}

@Composable
private fun PairingStepNode(
    stepNumber: String,
    title: String,
    subtitle: String,
    isFinal: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val badgeBg = if (isFinal) tokens.status.success.action else tokens.brand.primary
    val badgeFg = if (isFinal) tokens.status.success.on else tokens.brand.actionOn
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surface.card,
        shape = RoundedCornerShape(tokens.radius.lg),
        border = BorderStroke(1.dp, tokens.border.default),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .background(badgeBg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stepNumber,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = badgeFg,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.text.primary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                )
            }
        }
    }
}

/**
 * Clean role capability overview showing Owner, Manager, and Cashier responsibilities.
 */
@Composable
public fun RoleAccessMatrixVisualCard(
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RoleCapabilityRow(
            glyph = Glyph.SHIELD,
            roleName = posText(Res.string.pos_w17_trn_audience_owner_en, Res.string.pos_w17_trn_audience_owner_ar),
            description = posText(Res.string.pos_w17_trn_vis_role_owner_desc_en, Res.string.pos_w17_trn_vis_role_owner_desc_ar),
            badgeBg = tokens.brand.container,
            badgeFg = tokens.brand.onContainer,
            badgeBorder = tokens.brand.containerBorder,
        )
        RoleCapabilityRow(
            glyph = Glyph.CHART,
            roleName = posText(Res.string.pos_w17_trn_audience_manager_en, Res.string.pos_w17_trn_audience_manager_ar),
            description = posText(Res.string.pos_w17_trn_vis_role_manager_desc_en, Res.string.pos_w17_trn_vis_role_manager_desc_ar),
            badgeBg = tokens.status.info.surface,
            badgeFg = tokens.status.info.text,
            badgeBorder = tokens.status.info.border,
        )
        RoleCapabilityRow(
            glyph = Glyph.BAG,
            roleName = posText(Res.string.pos_w17_trn_audience_cashier_en, Res.string.pos_w17_trn_audience_cashier_ar),
            description = posText(Res.string.pos_w17_trn_vis_role_cashier_desc_en, Res.string.pos_w17_trn_vis_role_cashier_desc_ar),
            badgeBg = tokens.status.success.surface,
            badgeFg = tokens.status.success.text,
            badgeBorder = tokens.status.success.border,
        )
    }
}

@Composable
private fun RoleCapabilityRow(
    glyph: Glyph,
    roleName: String,
    description: String,
    badgeBg: Color,
    badgeFg: Color,
    badgeBorder: Color,
) {
    val tokens = LocalUkkeraTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = tokens.surface.card,
        shape = RoundedCornerShape(tokens.radius.lg),
        border = BorderStroke(1.dp, tokens.border.default),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = badgeBg,
                shape = RoundedCornerShape(tokens.radius.pill),
                border = BorderStroke(1.dp, badgeBorder),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PosIcon(glyph = glyph, tint = badgeFg, size = 13.dp)
                    Text(
                        text = roleName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg,
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
