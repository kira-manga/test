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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
public fun SectionHeading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val tokens = LocalUkkeraTokens.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(tokens.spacing.space1)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            color = tokens.text.primary,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = tokens.text.secondary)
        }
    }
}

/** Proportional heading for use inside cards so card titles never dominate or wrap excessively. */
@Composable
public fun CardHeading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val tokens = LocalUkkeraTokens.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = tokens.text.primary,
            modifier = Modifier.semantics { heading() },
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.text.secondary)
        }
    }
}

/** Elevated crisp pure-white commercial POS card container with warm architectural hairline border. */
@Composable
public fun PosCard(
    modifier: Modifier = Modifier,
    subtle: Boolean = false,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (subtle) tokens.surface.sunken else tokens.surface.card,
        shape = RoundedCornerShape(tokens.radius.xxl),
        border = BorderStroke(1.dp, if (subtle) tokens.border.subtle else tokens.border.default),
        shadowElevation = if (subtle) 0.dp else 1.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(padding),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
            content = content,
        )
    }
}

/** Calm semantic pill badge: default positive/ready uses Emerald, info uses Cobalt, caution Amber, error Crimson. */
@Composable
public fun StatusPill(
    text: String,
    caution: Boolean = false,
    error: Boolean = false,
    info: Boolean = false,
    maxLines: Int = 1,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val (bg, fg, border) = when {
        error -> Triple(tokens.status.danger.surface, tokens.status.danger.text, tokens.status.danger.border)
        caution -> Triple(tokens.status.warning.surface, tokens.status.warning.text, tokens.status.warning.border)
        info -> Triple(tokens.status.info.surface, tokens.status.info.text, tokens.status.info.border)
        else -> Triple(tokens.status.success.surface, tokens.status.success.text, tokens.status.success.border)
    }
    val multiLine = maxLines > 1
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(if (multiLine) tokens.radius.lg else tokens.radius.pill),
        border = BorderStroke(1.dp, border),
    ) {
        Text(
            text,
            modifier = Modifier.padding(
                horizontal = 10.dp,
                vertical = if (multiLine) 6.dp else 4.dp,
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Process-wide hook wired by the app module so every displayed caution/error [Notice]
 * emits a structured diagnostic event without adding a module dependency from design-system.
 */
public object PosNoticeTelemetry {
    @kotlin.concurrent.Volatile
    public var onControl: ((String, Boolean) -> Unit)? = null

    @kotlin.concurrent.Volatile
    public var onNoticeDisplayed: ((code: String?, severity: String, screen: String?, summary: String) -> Unit)? = null
}

@Composable
public fun Notice(
    text: String,
    modifier: Modifier = Modifier,
    caution: Boolean = false,
    error: Boolean = false,
    info: Boolean = false,
    code: String? = null,
    screen: String? = null,
    eventKey: Any? = null,
) {
    val tokens = LocalUkkeraTokens.current
    val (bg, border, fg, glyph) = when {
        error -> Quad(tokens.status.danger.surface, tokens.status.danger.border, tokens.status.danger.text, Glyph.WARNING)
        caution -> Quad(tokens.status.warning.surface, tokens.status.warning.border, tokens.status.warning.text, Glyph.WARNING)
        info -> Quad(tokens.status.info.surface, tokens.status.info.border, tokens.status.info.text, Glyph.INFO)
        else -> Quad(tokens.status.success.surface, tokens.status.success.border, tokens.status.success.text, Glyph.INFO)
    }
    val inlineCode = remember(text) { extractInlinePosCode(text) }
    val resolvedCode = inlineCode ?: code
    if (error || caution) require(code != null && screen != null && PosProblemRegistry.valid(code, screen))
    val displayText = text
    if (error || caution || resolvedCode != null) {
        NoticeTelemetry(resolvedCode, if (error) "ERROR" else if (caution) "WARN" else "INFO", screen, eventKey)
    }
    Surface(
        modifier.fillMaxWidth(),
        color = bg,
        shape = RoundedCornerShape(tokens.radius.xl),
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = tokens.spacing.space3),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            PosIcon(glyph, tint = fg, modifier = Modifier.padding(top = 1.dp).size(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(displayText, style = MaterialTheme.typography.bodyMedium, color = fg)
                // A support code belongs to a problem. Healthy guidance keeps it in telemetry only.
                if ((error || caution) && code != null && inlineCode == null) {
                    Text("[$code]", style = MaterialTheme.typography.labelMedium, color = fg)
                }
            }
        }
    }
}

/** Reports one displayed problem and its resolution. Never carries message text. */
@Composable
internal fun NoticeTelemetry(code: String?, severity: String, screen: String?, eventKey: Any? = null) {
    DisposableEffect(code, severity, screen, eventKey) {
        PosNoticeTelemetry.onNoticeDisplayed?.invoke(code, severity, screen, "")
        onDispose { PosNoticeTelemetry.onNoticeDisplayed?.invoke(code, "RESOLVED", screen, "") }
    }
}

private val INLINE_POS_CODE_REGEX = Regex("\\[(POS-[A-Z]{2,8}-\\d{2,3})\\]")

private fun extractInlinePosCode(text: String): String? =
    INLINE_POS_CODE_REGEX.find(text)?.groupValues?.getOrNull(1)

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
    val tokens = LocalUkkeraTokens.current
    var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val headerModifier = Modifier
        .fillMaxWidth()
        .touchTarget()
        .let { if (tag != null) it.testTag(tag) else it }
        .clickable(role = Role.Button) { expanded = !expanded }
        .padding(horizontal = tokens.spacing.space4, vertical = tokens.spacing.space3)
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surface.card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tokens.border.default),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = headerModifier,
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = tokens.text.primary)
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.text.secondary)
                    }
                }
                PosIcon(
                    if (expanded) Glyph.CHEVRON_DOWN else Glyph.CHEVRON_RIGHT,
                    tint = tokens.text.secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = tokens.border.subtle)
                    Column(
                        Modifier.fillMaxWidth().padding(tokens.spacing.space4),
                        verticalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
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
    val tokens = LocalUkkeraTokens.current
    Surface(
        modifier = modifier,
        color = if (accent) tokens.brand.container else tokens.surface.card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (accent) tokens.brand.containerBorder else tokens.border.default),
        shadowElevation = if (accent) 0.dp else 1.dp,
    ) {
        Column(
            Modifier.padding(horizontal = tokens.spacing.space4, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.space1),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (accent) tokens.brand.onContainer else tokens.text.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                color = if (accent) tokens.brand.onContainer else tokens.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (accent) tokens.brand.action else tokens.text.secondary,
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
    val tokens = LocalUkkeraTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surface.card,
        shape = RoundedCornerShape(tokens.radius.xxl),
        border = BorderStroke(1.dp, tokens.border.default),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.space6, vertical = tokens.spacing.space8),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(color = tokens.surface.sunken, shape = CircleShape) {
                PosIcon(glyph, tint = tokens.brand.action, modifier = Modifier.padding(14.dp).size(24.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = tokens.text.secondary, textAlign = TextAlign.Center)
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Spacer(Modifier.height(tokens.spacing.space1))
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, tokens.border.default),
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
    val tokens = LocalUkkeraTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surface.card,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tokens.border.default),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = tokens.spacing.space3),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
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
                                    done -> tokens.status.success.action
                                    active -> tokens.brand.action
                                    else -> tokens.surface.sunken
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) {
                            PosIcon(Glyph.CHECK, tint = tokens.brand.actionOn, modifier = Modifier.size(14.dp))
                        } else {
                            Text(
                                language.digits((idx + 1).toString()),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) tokens.brand.actionOn else tokens.text.secondary,
                            )
                        }
                    }
                    if (active) Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.text.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Crisp Royal Cobalt filter chip colors with warm architectural border hierarchy. */
@Composable
public fun posFilterChipColors() = LocalUkkeraTokens.current.let { tokens ->
    FilterChipDefaults.filterChipColors(
        containerColor = tokens.surface.card,
        labelColor = tokens.text.primary,
        iconColor = tokens.text.secondary,
        selectedContainerColor = tokens.brand.container,
        selectedLabelColor = tokens.brand.onContainer,
        selectedLeadingIconColor = tokens.brand.action,
        disabledContainerColor = tokens.surface.sunken,
        disabledLabelColor = tokens.text.secondary,
    )
}

@Composable
public fun PosChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingGlyph: Glyph? = null,
) {
    val tokens = LocalUkkeraTokens.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(tokens.radius.pill),
        colors = posFilterChipColors(),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = tokens.border.default,
            selectedBorderColor = tokens.brand.action,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp,
        ),
        leadingIcon = leadingGlyph?.let { g ->
            { PosIcon(g, tint = if (selected) tokens.brand.action else tokens.text.secondary, modifier = Modifier.size(16.dp)) }
        },
        label = {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        modifier = modifier.touchTarget(),
    )
}

@Composable
private fun PosActionButton(
    text: String,
    onClick: () -> Unit,
    telemetryKind: String,
    containerColor: Color,
    contentColor: Color,
    disabledContainerColor: Color,
    disabledContentColor: Color,
    iconTint: Color,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    glyphSize: androidx.compose.ui.unit.Dp = 18.dp,
    border: BorderStroke? = null,
) {
    val tokens = LocalUkkeraTokens.current
    LaunchedEffect(enabled) {
        if (!enabled) PosNoticeTelemetry.onControl?.invoke(telemetryKind, false)
    }
    Button(
        onClick = { PosNoticeTelemetry.onControl?.invoke(telemetryKind, true); onClick() },
        enabled = enabled,
        shape = RoundedCornerShape(tokens.radius.xl),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = disabledContainerColor,
            disabledContentColor = disabledContentColor,
        ),
        border = border,
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        contentPadding = contentPadding,
        modifier = modifier.touchTarget(),
    ) {
        if (glyph != null) {
            PosIcon(
                glyph,
                tint = if (enabled) iconTint else disabledContentColor,
                modifier = Modifier.size(glyphSize),
            )
            Spacer(Modifier.width(tokens.spacing.space2))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Primary Royal Cobalt CTA button. */
@Composable
public fun PosPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    val tokens = LocalUkkeraTokens.current
    PosActionButton(
        text = text,
        onClick = onClick,
        telemetryKind = "primary",
        containerColor = tokens.brand.action,
        contentColor = tokens.brand.actionOn,
        disabledContainerColor = tokens.surface.disabled,
        disabledContentColor = tokens.text.disabled,
        iconTint = tokens.brand.actionOn,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = tokens.spacing.space3),
        modifier = modifier,
        enabled = enabled,
        glyph = glyph,
    )
}

/** Semantic Checkout / Charge Emerald CTA button reserved for Pay & positive completion actions. */
@Composable
public fun PosSuccessButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    val tokens = LocalUkkeraTokens.current
    PosActionButton(
        text = text,
        onClick = onClick,
        telemetryKind = "primary",
        containerColor = tokens.status.success.main,
        contentColor = tokens.status.success.on,
        disabledContainerColor = tokens.surface.disabled,
        disabledContentColor = tokens.text.disabled,
        iconTint = tokens.status.success.on,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = tokens.spacing.space3),
        modifier = modifier,
        enabled = enabled,
        glyph = glyph,
    )
}

/** Refined tonal secondary button with crisp warm hairline border and zero visual clutter. */
@Composable
public fun PosSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    val tokens = LocalUkkeraTokens.current
    PosActionButton(
        text = text,
        onClick = onClick,
        telemetryKind = "secondary",
        containerColor = tokens.surface.card,
        contentColor = tokens.text.primary,
        disabledContainerColor = tokens.surface.sunken,
        disabledContentColor = tokens.text.disabled,
        iconTint = tokens.brand.action,
        contentPadding = PaddingValues(horizontal = tokens.spacing.space4, vertical = 11.dp),
        modifier = modifier,
        enabled = enabled,
        glyph = glyph,
        glyphSize = 17.dp,
        border = BorderStroke(1.dp, tokens.border.default),
    )
}

@Composable
public fun PosScreen(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeading(title)
        content()
    }
}

@Composable
public fun PosDestinationRow(
    title: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(14.dp),
        color = tokens.surface.card,
        border = BorderStroke(1.dp, tokens.border.default),
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = tokens.text.primary, modifier = Modifier.weight(1f))
            PosIcon(Glyph.CHEVRON_RIGHT, tint = tokens.text.secondary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
public fun PosTextField(
    value: String,
    label: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    maxLength: Int? = null,
    isError: Boolean = false,
    placeholder: String? = null,
    supportingText: String? = null,
    ltr: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val tokens = LocalUkkeraTokens.current
    OutlinedTextField(
        value = value,
        onValueChange = { next ->
            if (maxLength == null || next.length <= maxLength) onChange(next)
        },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = tokens.text.muted) } },
        supportingText = supportingText?.let {
            { Text(it, color = if (isError) tokens.status.danger.text else tokens.text.secondary) }
        },
        isError = isError,
        enabled = enabled,
        singleLine = singleLine,
        textStyle = if (ltr) {
            MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)
        } else {
            MaterialTheme.typography.bodyLarge
        },
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = imeAction),
        keyboardActions = keyboardActions,
    )
}

/** Accessible full-width checkbox row with 48dp touch target and shared visual alignment. */
@Composable
public fun PosCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = LocalUkkeraTokens.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .touchTarget()
            .clip(RoundedCornerShape(10.dp))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) tokens.text.primary else tokens.text.disabled,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
public fun PosLoadingState(modifier: Modifier = Modifier) {
    PosFixedProgressSlot(visible = true, modifier = modifier)
}
