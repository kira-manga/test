package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Clean, modern tappable list card (`>= 56dp` min height) designed to replace raw inline
 * "Open"/"فتح" action buttons across list and master-detail workspaces.
 *
 * Features:
 * - Sanitized title (`sanitizeDisplayTitle` + `isolateIdentifiersInRtl`)
 * - Optional leading icon or custom avatar slot
 * - Optional subtitle & compact metadata chips
 * - Trailing tabular-numeral (`tnum`) metric + optional secondary metric
 * - Optional semantic [StatusPill] via [status] or custom [statusPill]
 * - Click-isolated `ⓘ` [PosInfoDetailsButton] (never triggers the card's [onClick])
 * - Auto-mirrored RTL/LTR [Glyph.CHEVRON_RIGHT]
 * - Active/selected highlight border & subtle tint for master-detail panes
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun PosListCard(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    subtitle: String? = null,
    titleFallback: String = "",
    leadingGlyph: Glyph? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    metadataChips: List<String> = emptyList(),
    trailingMetric: String? = null,
    trailingSubMetric: String? = null,
    status: HumanizedStatus? = null,
    statusPill: (@Composable () -> Unit)? = null,
    infoDetailsTitle: String? = null,
    infoDetailsSubtitle: String? = null,
    infoDetailsEntries: List<PosTechnicalDetailEntry> = emptyList(),
    infoDetailsTestTag: String? = null,
    infoDetailsExtraContent: (@Composable ColumnScope.() -> Unit)? = null,
    showChevron: Boolean = onClick != null,
    selected: Boolean = false,
    enabled: Boolean = true,
    testTag: String? = null,
    supportingContent: (@Composable ColumnScope.() -> Unit)? = null,
    trailingActions: (@Composable RowScope.() -> Unit)? = null,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current

    val displayTitle = remember(title, titleFallback, language) {
        val sanitized = sanitizeDisplayTitle(title, titleFallback.ifBlank { title })
        isolateIdentifiersInRtl(sanitized, language)
    }
    val displaySubtitle = remember(subtitle, language) {
        subtitle?.takeIf { it.isNotBlank() }?.let { isolateIdentifiersInRtl(it, language) }
    }
    val visibleMetadata = remember(metadataChips, language) {
        metadataChips.mapNotNull { chip ->
            chip.trim().takeIf { it.isNotEmpty() }?.let { isolateIdentifiersInRtl(it, language) }
        }
    }
    val hasInfoDetails = infoDetailsEntries.any { it.value.isNotBlank() } || infoDetailsExtraContent != null
    val resolvedInfoTitle = infoDetailsTitle?.takeIf { it.isNotBlank() } ?: displayTitle.ifBlank {
        when (language) {
            AppLanguage.ARABIC -> "تفاصيل السجل"
            AppLanguage.ENGLISH -> "Record details"
        }
    }

    val containerColor = when {
        !enabled -> tokens.surface.sunken
        selected -> tokens.brand.container
        else -> tokens.surface.card
    }
    val borderStroke = when {
        selected -> BorderStroke(1.5.dp, tokens.brand.action)
        else -> BorderStroke(1.dp, tokens.border.default)
    }
    val shape = RoundedCornerShape(tokens.radius.xl)
    val baseModifier = modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .let { if (testTag != null) it.testTag(testTag) else it }
        .semantics(mergeDescendants = onClick == null) {
            if (selected) this.selected = true
            if (onClick != null) this.role = Role.Button
        }

    val cardBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (leadingContent != null) {
                    Box(contentAlignment = Alignment.Center) {
                        leadingContent()
                    }
                } else if (leadingGlyph != null) {
                    Surface(
                        color = if (selected) tokens.surface.card else tokens.surface.sunken,
                        shape = RoundedCornerShape(tokens.radius.lg),
                        border = BorderStroke(
                            1.dp,
                            if (selected) tokens.brand.containerBorder else tokens.border.subtle,
                        ),
                    ) {
                        PosIcon(
                            glyph = leadingGlyph,
                            tint = when {
                                !enabled -> tokens.text.disabled
                                selected -> tokens.brand.action
                                else -> tokens.text.primary
                            },
                            modifier = Modifier.padding(9.dp).size(18.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (enabled) tokens.text.primary else tokens.text.disabled,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (statusPill != null) {
                            statusPill()
                        } else if (status != null) {
                            StatusPill(
                                text = status.label,
                                caution = status.caution,
                                error = status.error,
                                info = status.info,
                            )
                        }
                    }

                    if (!displaySubtitle.isNullOrBlank()) {
                        Text(
                            text = displaySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.text.secondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (visibleMetadata.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            visibleMetadata.forEach { chipText ->
                                Surface(
                                    color = if (selected) tokens.surface.card else tokens.surface.sunken,
                                    shape = RoundedCornerShape(tokens.radius.sm),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) tokens.brand.containerBorder else tokens.border.subtle,
                                    ),
                                ) {
                                    Text(
                                        text = chipText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.text.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (!trailingMetric.isNullOrBlank() || !trailingSubMetric.isNullOrBlank()) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (!trailingMetric.isNullOrBlank()) {
                            Text(
                                text = trailingMetric,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.Bold,
                                color = if (enabled) tokens.text.primary else tokens.text.disabled,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!trailingSubMetric.isNullOrBlank()) {
                            Text(
                                text = trailingSubMetric,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                color = tokens.text.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (trailingActions != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        content = trailingActions,
                    )
                }

                if (hasInfoDetails) {
                    PosInfoDetailsButton(
                        title = resolvedInfoTitle,
                        subtitle = infoDetailsSubtitle,
                        entries = infoDetailsEntries,
                        testTag = infoDetailsTestTag,
                        extraContent = infoDetailsExtraContent,
                    )
                }

                if (showChevron) {
                    PosIcon(
                        glyph = Glyph.CHEVRON_RIGHT,
                        tint = when {
                            !enabled -> tokens.text.disabled
                            selected -> tokens.brand.action
                            else -> tokens.text.muted
                        },
                        size = 18.dp,
                    )
                }
            }

            if (supportingContent != null) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    content = supportingContent,
                )
            }
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = baseModifier.visibleKeyboardFocus(),
            color = containerColor,
            shape = shape,
            border = borderStroke,
            shadowElevation = if (selected) 1.dp else 0.dp,
            content = cardBody,
        )
    } else {
        Surface(
            modifier = baseModifier,
            color = containerColor,
            shape = shape,
            border = borderStroke,
            shadowElevation = 0.dp,
            content = cardBody,
        )
    }
}
