package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Shell top-bar override registered by an in-place detail/editor sub-view so the shell renders
 * ONE minimal Back icon in [PosTopAppBar] instead of stacking a second inline back banner.
 */
@Immutable
public data class PosTopBarOverride(
    val title: String,
    val parentTitle: String? = null,
    val subtitle: String? = null,
    val onNavigateUp: () -> Unit,
)

/** Reactive LIFO registry of active in-place top-bar overrides for the current workspace shell. */
@Stable
public class PosTopBarOverrideRegistry {
    private val stack = mutableStateListOf<Pair<Any, PosTopBarOverride>>()

    public val activeOverride: PosTopBarOverride?
        get() = stack.lastOrNull()?.second

    public fun register(key: Any, override: PosTopBarOverride) {
        val index = stack.indexOfFirst { it.first == key }
        if (index >= 0) {
            stack[index] = key to override
        } else {
            stack.add(key to override)
        }
    }

    public fun unregister(key: Any) {
        val index = stack.indexOfFirst { it.first == key }
        if (index >= 0) {
            stack.removeAt(index)
        }
    }

    public fun clear() {
        stack.clear()
    }
}

public val LocalTopBarOverrideRegistry = staticCompositionLocalOf<PosTopBarOverrideRegistry?> { null }

/**
 * Registers an in-place sub-view title and Up/Back action into the shell's single [PosTopAppBar]
 * while [active] is true, automatically unregistering on leave or disposal.
 */
@Composable
public fun RegisterPosTopBarOverride(
    active: Boolean,
    title: String,
    onNavigateUp: () -> Unit,
    parentTitle: String? = null,
    subtitle: String? = null,
) {
    val registry = LocalTopBarOverrideRegistry.current ?: return
    val key = remember { Any() }
    val latestOnNavigateUp by rememberUpdatedState(onNavigateUp)
    DisposableEffect(registry, key, active, title, parentTitle, subtitle) {
        if (active) {
            registry.register(
                key,
                PosTopBarOverride(
                    title = title,
                    parentTitle = parentTitle,
                    subtitle = subtitle,
                    onNavigateUp = { latestOnNavigateUp() },
                ),
            )
        } else {
            registry.unregister(key)
        }
        onDispose { registry.unregister(key) }
    }
}

/** True when [text] contains any Arabic script character including Supplement, Extended, and Presentation Forms. */
internal fun containsArabicCharacters(text: String): Boolean = text.any { ch ->
    ch in '\u0600'..'\u06FF' ||
        ch in '\u0750'..'\u077F' ||
        ch in '\u08A0'..'\u08FF' ||
        ch in '\uFB50'..'\uFDFF' ||
        ch in '\uFE70'..'\uFEFF'
}

/**
 * Architectural pure-white Top App Bar shared across Entry, Setup, Pairing, and Workspace screens.
 * Crisp white surface, subtle warm hairline bottom divider, bold title, and compact tonal actions.
 */
@Composable
public fun PosTopAppBar(
    title: String,
    subtitle: String? = null,
    statusPill: (@Composable () -> Unit)? = null,
    showBrandMark: Boolean = false,
    compact: Boolean = false,
    navigationIcon: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val tokens = LocalUkkeraTokens.current
    Surface(modifier = modifier, color = tokens.surface.card, shadowElevation = 0.dp) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
            ) {
                if (navigationIcon != null) {
                    navigationIcon()
                }
                if (showBrandMark) {
                    Surface(
                        color = tokens.brand.primary,
                        shape = RoundedCornerShape(tokens.radius.lg),
                    ) {
                        PosIcon(
                            Glyph.BAG,
                            tint = tokens.brand.actionOn,
                            modifier = Modifier.padding(7.dp).size(17.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (compact && statusPill != null) 3.dp else 1.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = tokens.text.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!compact && statusPill != null) {
                            statusPill()
                        }
                    }
                    val hasCompactPill = compact && statusPill != null
                    val hasSubtitle = !subtitle.isNullOrBlank()
                    if (hasCompactPill && hasSubtitle) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            statusPill()
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.text.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    } else if (hasCompactPill) {
                        statusPill()
                    } else if (hasSubtitle) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.text.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    content = actions,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.border.default)
        }
    }
}

/** Sleek tonal icon button inside a 48dp accessible hit area for Top App Bars and compact toolbars. */
@Composable
public fun PosTopBarIconButton(
    glyph: Glyph,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    emphasized: Boolean = false,
) {
    val tokens = LocalUkkeraTokens.current
    val resolvedTint = if (tint == Color.Unspecified) tokens.text.primary else tint
    val bg = when {
        !enabled -> tokens.surface.sunken.copy(alpha = 0.5f)
        emphasized -> tokens.brand.container
        else -> tokens.surface.sunken
    }
    val border = when {
        !enabled -> tokens.border.default.copy(alpha = 0.6f)
        emphasized -> tokens.brand.containerBorder
        else -> tokens.border.default
    }
    Box(
        modifier = modifier
            .touchTarget()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, border),
        ) {
            PosIcon(
                glyph = glyph,
                tint = if (enabled) resolvedTint else tokens.text.secondary.copy(alpha = 0.5f),
                modifier = Modifier.padding(8.dp).size(17.dp),
            )
        }
    }
}

/** Compact pill-shaped button for Top App Bar text actions (Language switch, Split view, Back label). */
@Composable
public fun PosTopBarPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    contentDescriptionText: String? = null,
) {
    val tokens = LocalUkkeraTokens.current
    val hasArabicScript = remember(text) { containsArabicCharacters(text) }
    Box(
        modifier = modifier
            .touchTarget()
            .clip(RoundedCornerShape(tokens.radius.pill))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .let { base ->
                if (contentDescriptionText != null) base.semantics { contentDescription = contentDescriptionText } else base
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = tokens.surface.sunken,
            shape = RoundedCornerShape(tokens.radius.pill),
            border = BorderStroke(1.dp, tokens.border.default),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (glyph != null) {
                    PosIcon(
                        glyph = glyph,
                        tint = if (enabled) tokens.text.primary else tokens.text.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                val arabicFont = if (hasArabicScript) LocalPosArabicFontFamily.current else null
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = arabicFont,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) tokens.text.primary else tokens.text.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Subtle vertical hairline separator between Top App Bar action groups. */
@Composable
public fun PosTopBarDivider(modifier: Modifier = Modifier) {
    val tokens = LocalUkkeraTokens.current
    VerticalDivider(
        modifier = modifier.height(22.dp).padding(horizontal = 2.dp),
        thickness = 1.dp,
        color = tokens.border.default,
    )
}

/**
 * Structured commercial interactive row (Square / Toast settings & hub list item).
 * Eliminates piles of stacked full-width outlined buttons.
 */
@Composable
public fun PosActionRow(
    title: String,
    subtitle: String? = null,
    glyph: Glyph,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Boolean = false,
    badge: String? = null,
) {
    val tokens = LocalUkkeraTokens.current
    val iconBg = when {
        !enabled -> tokens.surface.sunken
        accent -> tokens.brand.container
        else -> tokens.surface.sunken
    }
    val iconTint = when {
        !enabled -> tokens.text.secondary.copy(alpha = 0.5f)
        accent -> tokens.brand.action
        else -> tokens.text.primary
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .touchTarget()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(color = iconBg, shape = RoundedCornerShape(10.dp)) {
            PosIcon(glyph = glyph, tint = iconTint, modifier = Modifier.padding(9.dp).size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) tokens.text.primary else tokens.text.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!badge.isNullOrBlank()) {
                    StatusPill(text = badge, info = true)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PosIcon(
            glyph = Glyph.CHEVRON_RIGHT,
            tint = if (enabled) tokens.text.secondary else tokens.text.secondary.copy(alpha = 0.4f),
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Crisp elevated white container grouping multiple PosActionRows with clean hairline dividers. */
@Composable
public fun PosActionCardGroup(
    modifier: Modifier = Modifier,
    headerTitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!headerTitle.isNullOrBlank()) {
            Text(
                text = headerTitle,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.text.secondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = tokens.surface.card,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, tokens.border.default),
            shadowElevation = 1.dp,
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}
