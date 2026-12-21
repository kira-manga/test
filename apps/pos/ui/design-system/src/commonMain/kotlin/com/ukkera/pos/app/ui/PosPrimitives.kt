package com.ukkera.pos.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp


@Composable
public fun SectionHeading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
        }
    }
}

/** Proportional heading for use inside cards so card titles never dominate or wrap excessively. */
@Composable
public fun CardHeading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

/** Elevated crisp white commercial POS card container. */
@Composable
public fun PosCard(
    modifier: Modifier = Modifier,
    subtle: Boolean = false,
    padding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (subtle) SurfaceSubtle else SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Outline),
        shadowElevation = if (subtle) 0.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
public fun StatusPill(
    text: String,
    caution: Boolean = false,
    error: Boolean = false,
    info: Boolean = false,
) {
    val (bg, fg) = when {
        error -> ErrorSurface to ErrorText
        caution -> AmberSurface to AmberText
        info -> InfoSurface to InfoText
        else -> Mint to OnMint
    }
    Surface(color = bg, shape = RoundedCornerShape(999.dp)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}


@Composable
public fun Notice(
    text: String,
    modifier: Modifier = Modifier,
    caution: Boolean = false,
    error: Boolean = false,
    info: Boolean = false,
) {
    val (bg, border, fg, glyph) = when {
        error -> Quad(ErrorSurface, ErrorBorder, ErrorText, Glyph.WARNING)
        caution -> Quad(AmberSurface, AmberBorder, AmberText, Glyph.WARNING)
        info -> Quad(InfoSurface, InfoBorder, InfoText, Glyph.INFO)
        else -> Quad(SuccessSurface, SuccessBorder, SuccessText, Glyph.INFO)
    }
    Surface(
        modifier.fillMaxWidth(),
        color = bg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            PosIcon(glyph, tint = fg, modifier = Modifier.padding(top = 1.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = fg)
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/**
 * Progressive-disclosure panel that keeps technical IDs, digests, recovery lookups, and advanced
 * controls cleanly out of everyday cashier/manager screens while staying 1-tap accessible.
 */
@Composable
public fun ExpandableDetailsSection(
    title: String,
    subtitle: String? = null,
    initiallyExpanded: Boolean = false,
    tag: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by remember(title, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val headerModifier = Modifier
        .fillMaxWidth()
        .touchTarget()
        .let { if (tag != null) it.testTag(tag) else it }
        .clickable(role = Role.Button) { expanded = !expanded }
        .padding(horizontal = 16.dp, vertical = 12.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = headerModifier,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                PosIcon(
                    if (expanded) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                    tint = Muted,
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = Outline)
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

/** Crisp dashboard stat card for Cash Drawer, Reports, Inventory, and Overview headers. */
@Composable
public fun KpiMetricTile(
    label: String,
    value: String,
    caption: String? = null,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = if (accent) SuccessSurface else SurfaceWhite,
        shape = RoundedCornerShape(UkkeraLightTokens.radius.xl),
        border = BorderStroke(1.dp, if (accent) SuccessBorder else Outline),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (accent) OnMint else Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                color = if (accent) OnMint else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (accent) PrimaryEmerald else Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Clean commercial empty state with icon badge, clear headline, and optional CTA. */
@Composable
public fun PosEmptyState(
    glyph: Glyph,
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceWhite,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(color = SurfaceSubtle, shape = CircleShape) {
                PosIcon(glyph, tint = Muted, modifier = Modifier.padding(14.dp).size(26.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, textAlign = TextAlign.Center)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted, textAlign = TextAlign.Center)
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/** Horizontal numbered wizard stepper for guided onboarding & setup flows. */
@Composable
public fun PosWizardStepper(
    steps: List<String>,
    currentStepIndex: Int,
    modifier: Modifier = Modifier,
) {
    val language = LocalAppLanguage.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceWhite,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Outline),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            steps.forEachIndexed { idx, label ->
                val done = idx < currentStepIndex
                val active = idx == currentStepIndex
                Row(
                    modifier = if (active) Modifier.weight(1f) else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .background(
                                color = when {
                                    done || active -> PrimaryEmerald
                                    else -> SurfaceSubtle
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) {
                            PosIcon(Glyph.CHECK, tint = Color.White, modifier = Modifier.size(14.dp))
                        } else {
                            Text(
                                language.digits((idx + 1).toString()),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White else Muted,
                            )
                        }
                    }
                    if (active) Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active || done) TextPrimary else Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Brand-styled emerald filter chip (zero lavender, crisp border, 48dp touch target). */
@Composable
public fun posFilterChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = SurfaceWhite,
    labelColor = TextPrimary,
    iconColor = Muted,
    selectedContainerColor = Mint,
    selectedLabelColor = OnMint,
    selectedLeadingIconColor = OnMint,
    disabledContainerColor = SurfaceSubtle,
    disabledLabelColor = Muted,
)

@Composable
public fun PosChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingGlyph: Glyph? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        colors = posFilterChipColors(),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = Outline,
            selectedBorderColor = PrimaryEmerald,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.5.dp,
        ),
        leadingIcon = leadingGlyph?.let { g ->
            { PosIcon(g, tint = if (selected) OnMint else Muted, modifier = Modifier.size(18.dp)) }
        },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier.touchTarget(),
    )
}

@Composable
public fun PosPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(UkkeraLightTokens.radius.lg),
        colors = ButtonDefaults.buttonColors(
            containerColor = PrimaryEmerald,
            contentColor = UkkeraLightTokens.brand.actionOn,
            disabledContainerColor = DisabledSurface,
            disabledContentColor = DisabledText,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = modifier.touchTarget(),
    ) {
        if (glyph != null) {
            PosIcon(
                glyph,
                tint = if (enabled) UkkeraLightTokens.brand.actionOn else DisabledText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Refined tonal secondary button — clear visual step below PosPrimaryButton without boxy outline noise. */
@Composable
public fun PosSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(UkkeraLightTokens.radius.lg),
        colors = ButtonDefaults.buttonColors(
            containerColor = SurfaceWhite,
            contentColor = TextPrimary,
            disabledContainerColor = SurfaceSubtle,
            disabledContentColor = DisabledText,
        ),
        border = BorderStroke(1.dp, Outline),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
        modifier = modifier.touchTarget(),
    ) {
        if (glyph != null) {
            PosIcon(glyph, tint = if (enabled) PrimaryEmerald else DisabledText, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

