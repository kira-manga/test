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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Modern commercial Top App Bar shared across Entry, Setup, Pairing, and Workspace screens.
 * Crisp white surface, subtle hairline bottom divider, balanced 58dp rhythm, and sleek pill/tonal actions.
 */
@Composable
public fun PosTopAppBar(
    title: String,
    subtitle: String? = null,
    statusPill: (@Composable () -> Unit)? = null,
    showBrandMark: Boolean = false,
    compact: Boolean = false,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(color = SurfaceWhite, shadowElevation = 0.dp) {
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
                        color = BrandTeal,
                        shape = RoundedCornerShape(UkkeraLightTokens.radius.lg),
                    ) {
                        PosIcon(
                            Glyph.BAG,
                            tint = UkkeraLightTokens.brand.actionOn,
                            modifier = Modifier.padding(7.dp).size(17.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (statusPill != null) {
                            statusPill()
                        }
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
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
            HorizontalDivider(thickness = 1.dp, color = OutlineSubtle)
        }
    }
}

/** Sleek tonal 36dp icon button inside a 48dp accessible hit area for Top App Bars and compact toolbars. */
@Composable
public fun PosTopBarIconButton(
    glyph: Glyph,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = TextPrimary,
    emphasized: Boolean = false,
) {
    val bg = when {
        !enabled -> SurfaceSubtle.copy(alpha = 0.5f)
        emphasized -> Mint
        else -> SurfaceSubtle
    }
    val border = when {
        !enabled -> Outline.copy(alpha = 0.6f)
        emphasized -> BrandContainerBorder
        else -> OutlineSubtle
    }
    Box(
        modifier = modifier
            .touchTarget()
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
                tint = if (enabled) tint else Muted.copy(alpha = 0.5f),
                modifier = Modifier.padding(8.dp).size(18.dp),
            )
        }
    }
}

/** Compact pill-shaped button for Top App Bar text actions (Language switch, Lock setup, Back label). */
@Composable
public fun PosTopBarPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    contentDescriptionText: String? = null,
) {
    Box(
        modifier = modifier
            .touchTarget()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .let { base ->
                if (contentDescriptionText != null) base.semantics { contentDescription = contentDescriptionText } else base
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = SurfaceSubtle,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, Outline),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (glyph != null) {
                    PosIcon(
                        glyph = glyph,
                        tint = if (enabled) TextPrimary else Muted,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) TextPrimary else Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Subtle vertical hairline separator between Top App Bar action groups. */
@Composable
public fun PosTopBarDivider() {
    VerticalDivider(
        modifier = Modifier.height(22.dp).padding(horizontal = 2.dp),
        thickness = 1.dp,
        color = Outline,
    )
}

/**
 * Structured commercial interactive row (Square / Shopify / Linear settings & hub list item).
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
    val iconBg = when {
        !enabled -> SurfaceSubtle
        accent -> Mint
        else -> SurfaceSubtle
    }
    val iconTint = when {
        !enabled -> Muted.copy(alpha = 0.5f)
        accent -> PrimaryEmerald
        else -> Forest
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .touchTarget()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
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
                    color = if (enabled) TextPrimary else Muted,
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
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PosIcon(
            glyph = Glyph.CHEVRON_RIGHT,
            tint = if (enabled) Muted else Muted.copy(alpha = 0.4f),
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
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!headerTitle.isNullOrBlank()) {
            Text(
                text = headerTitle,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Muted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = SurfaceWhite,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Outline),
            shadowElevation = 1.dp,
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}
