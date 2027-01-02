package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun rememberWindowWidthDp(): Dp {
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    return if (containerWidthPx > 0) {
        with(density) { containerWidthPx.toDp() }
    } else {
        1024.dp
    }
}

/**
 * Adaptive master-detail layout for catalog, orders, staff, inventory, and reports workspaces.
 *
 * - Wide (`>= [wideBreakpoint]`, default 840.dp): side-by-side list pane + subtle divider + detail/editor pane.
 * - Compact (`< [wideBreakpoint]`): single pane displaying either the list or the active detail pane,
 *   with an optional compact back bar when [onBack] is provided.
 */
@Composable
public fun PosMasterDetailLayout(
    hasDetail: Boolean,
    listPane: @Composable () -> Unit,
    detailPane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    emptyDetailPane: (@Composable () -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    backLabel: String? = null,
    detailTitle: String? = null,
    parentTitle: String? = null,
    listWeight: Float = 0.42f,
    wideBreakpoint: Dp = 840.dp,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val topBarRegistry = LocalTopBarOverrideRegistry.current
    val clampedListWeight = listWeight.coerceIn(0.30f, 0.55f)
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompact = maxWidth < wideBreakpoint
        val registerTopBarBack = isCompact && hasDetail && onBack != null && topBarRegistry != null
        RegisterPosTopBarOverride(
            active = registerTopBarBack,
            title = detailTitle?.takeIf { it.isNotBlank() } ?: backLabel.orEmpty(),
            parentTitle = parentTitle,
            onNavigateUp = { onBack?.invoke() },
        )

        if (!isCompact) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(clampedListWeight)
                        .fillMaxHeight(),
                ) {
                    listPane()
                }
                VerticalDivider(thickness = 1.dp, color = tokens.border.default)
                Box(
                    modifier = Modifier
                        .weight(1f - clampedListWeight)
                        .fillMaxHeight(),
                ) {
                    if (hasDetail) {
                        detailPane()
                    } else if (emptyDetailPane != null) {
                        emptyDetailPane()
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(tokens.spacing.space6),
                            contentAlignment = Alignment.Center,
                        ) {
                            val emptySelectionTitle = when (language) {
                                AppLanguage.ARABIC -> "اختر عنصراً لعرض التفاصيل"
                                AppLanguage.ENGLISH -> "Select an item to view details"
                            }
                            PosEmptyState(
                                glyph = Glyph.INFO,
                                title = emptySelectionTitle,
                            )
                        }
                    }
                }
            }
        } else {
            if (hasDetail) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // When mounted inside UkkeraApp (LocalTopBarOverrideRegistry != null),
                    // the shell renders ONE Back icon in PosTopAppBar. Keep the inline fallback
                    // only when mounted standalone outside the app shell.
                    if (onBack != null && topBarRegistry == null) {
                        Surface(
                            color = tokens.surface.card,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val resolvedBack = backLabel ?: when (language) {
                                        AppLanguage.ARABIC -> "رجوع"
                                        AppLanguage.ENGLISH -> "Back"
                                    }
                                    PosTopBarPillButton(
                                        text = resolvedBack,
                                        onClick = onBack,
                                        glyph = Glyph.BACK,
                                    )
                                }
                                HorizontalDivider(thickness = 1.dp, color = tokens.border.default)
                            }
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        detailPane()
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    listPane()
                }
            }
        }
    }
}

/**
 * Pure responsive column-count calculator for [PosResponsiveGrid].
 * Ensures at least [minColumns] and at most [maxColumns] columns fit within [availableWidthDp].
 */
public fun computeResponsiveGridColumns(
    availableWidthDp: Float,
    minItemWidthDp: Float,
    minColumns: Int = 1,
    maxColumns: Int = 4,
    horizontalSpacingDp: Float = 12f,
): Int {
    val safeMin = minColumns.coerceAtLeast(1)
    val safeMax = maxColumns.coerceAtLeast(safeMin)
    if (availableWidthDp <= 0f || minItemWidthDp <= 0f) return safeMin
    val safeSpacing = horizontalSpacingDp.coerceAtLeast(0f)
    val fit = ((availableWidthDp + safeSpacing) / (minItemWidthDp + safeSpacing)).toInt()
    return fit.coerceIn(safeMin, safeMax)
}

/**
 * Responsive multi-column grid helper that computes its column count from available width and
 * renders equal-height rows (`IntrinsicSize.Max`), replacing tall single-column vertical dumps
 * cleanly inside both scrollable and non-scrollable containers.
 */
@Composable
public fun <T> PosResponsiveGrid(
    items: List<T>,
    modifier: Modifier = Modifier,
    minItemWidth: Dp = 280.dp,
    minColumns: Int = 1,
    maxColumns: Int = 4,
    horizontalSpacing: Dp = 12.dp,
    verticalSpacing: Dp = 12.dp,
    itemContent: @Composable BoxScope.(T) -> Unit,
) {
    if (items.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = computeResponsiveGridColumns(
            availableWidthDp = maxWidth.value,
            minItemWidthDp = minItemWidth.value,
            minColumns = minColumns,
            maxColumns = maxColumns,
            horizontalSpacingDp = horizontalSpacing.value,
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        ) {
            if (columns == 1) {
                items.forEach { item ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        itemContent(item)
                    }
                }
            } else {
                items.chunked(columns).forEach { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
                    ) {
                        rowItems.forEach { item ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            ) {
                                itemContent(item)
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean chip group container supporting either multi-line wrapping ([FlowRow], default) or a
 * single-row horizontally scrollable strip ([scrollable] = true), with optional section label.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun PosChipGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    scrollable: Boolean = false,
    horizontalSpacing: Dp = 8.dp,
    verticalSpacing: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = tokens.text.secondary,
            )
        }
        if (scrollable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                content()
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
                verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            ) {
                content()
            }
        }
    }
}

@Immutable
public data class PosTabItem(
    val id: String,
    val label: String,
    val badgeCount: Int = 0,
    val glyph: Glyph? = null,
)

/**
 * Modern segmented-pill tab bar styled with [UkkeraTokens], supporting icons, optional per-tab
 * badge counts, equal-width desktop/tablet distribution, horizontal scrolling for dense tab sets,
 * and automatic EN LTR / AR RTL mirroring.
 */
@Composable
public fun PosTabBar(
    tabs: List<PosTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = tabs.size > 4,
) {
    if (tabs.isEmpty()) return
    val safeIndex = selectedIndex.coerceIn(0, tabs.lastIndex)
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val containerShape = RoundedCornerShape(14.dp)
    val pillShape = RoundedCornerShape(10.dp)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val availableWidth = maxWidth
        val useScrollable = scrollable ||
            (tabs.size >= 4 && (availableWidth < 860.dp || tabs.any { it.label.length > 14 && it.glyph != null })) ||
            (tabs.size >= 3 && availableWidth < 430.dp)

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = tokens.surface.sunken,
            shape = containerShape,
            border = BorderStroke(1.dp, tokens.border.default),
            shadowElevation = 0.dp,
        ) {
            val rowModifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
                .let { if (useScrollable) it.horizontalScroll(rememberScrollState()) else it }
                .selectableGroup()

            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val selected = index == safeIndex
                    val pillModifier = (if (useScrollable) Modifier else Modifier.weight(1f))
                        .heightIn(min = 44.dp)
                        .clip(pillShape)
                        .visibleKeyboardFocus()
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        )

                    Surface(
                        modifier = pillModifier,
                        color = if (selected) tokens.surface.card else Color.Transparent,
                        contentColor = if (selected) tokens.text.primary else tokens.text.secondary,
                        shape = pillShape,
                        border = if (selected) BorderStroke(1.dp, tokens.brand.containerBorder) else null,
                        shadowElevation = if (selected) 1.dp else 0.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            if (tab.glyph != null) {
                                PosIcon(
                                    glyph = tab.glyph,
                                    tint = if (selected) tokens.brand.action else tokens.text.secondary,
                                    size = 16.dp,
                                )
                            }
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) tokens.text.primary else tokens.text.secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (tab.badgeCount > 0) {
                                Surface(
                                    color = if (selected) tokens.brand.container else tokens.surface.card,
                                    shape = RoundedCornerShape(tokens.radius.pill),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) tokens.brand.containerBorder else tokens.border.default,
                                    ),
                                ) {
                                    Text(
                                        text = language.digits(tab.badgeCount.toString()),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) tokens.brand.onContainer else tokens.text.secondary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Immutable
public data class PosSegmentOption<T>(
    val value: T,
    val label: String,
    val glyph: Glyph? = null,
    val enabled: Boolean = true,
)

/**
 * Clean Material 3 single-choice segmented control for 2–4 mutually exclusive options.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun <T> PosSegmentedControl(
    options: List<PosSegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val tokens = LocalUkkeraTokens.current
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            val isSelected = option.value == selected
            SegmentedButton(
                selected = isSelected,
                onClick = { onSelect(option.value) },
                enabled = option.enabled,
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = tokens.brand.container,
                    activeContentColor = tokens.brand.onContainer,
                    activeBorderColor = tokens.brand.action,
                    inactiveContainerColor = tokens.surface.card,
                    inactiveContentColor = tokens.text.primary,
                    inactiveBorderColor = tokens.border.default,
                    disabledActiveContainerColor = tokens.surface.disabled,
                    disabledActiveContentColor = tokens.text.disabled,
                    disabledInactiveContainerColor = tokens.surface.sunken,
                    disabledInactiveContentColor = tokens.text.disabled,
                ),
                icon = {
                    if (option.glyph != null) {
                        PosIcon(
                            glyph = option.glyph,
                            tint = if (isSelected) tokens.brand.action else tokens.text.secondary,
                            size = 16.dp,
                        )
                    } else {
                        SegmentedButtonDefaults.Icon(active = isSelected)
                    }
                },
                modifier = Modifier.touchTarget(),
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Adaptive modal container:
 * - Compact (`< [compactBreakpoint]`, default 600.dp): Material 3 [ModalBottomSheet].
 * - Wide (`>= [compactBreakpoint]`): centered styled [Dialog] with max width `[maxDialogWidth]` and close button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun PosModalSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    compactBreakpoint: Dp = 600.dp,
    maxDialogWidth: Dp = 560.dp,
    compactOverride: Boolean? = null,
    headerActions: @Composable RowScope.() -> Unit = {},
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!visible) return
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val windowWidth = rememberWindowWidthDp()
    val useSheet = compactOverride ?: (windowWidth < compactBreakpoint)
    val closeDesc = when (language) {
        AppLanguage.ARABIC -> "إغلاق"
        AppLanguage.ENGLISH -> "Close"
    }

    if (useSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            containerColor = tokens.surface.raised,
            contentColor = tokens.text.primary,
            shape = RoundedCornerShape(topStart = tokens.radius.xxl, topEnd = tokens.radius.xxl),
            modifier = modifier,
        ) {
            PosModalFrame(
                title = title,
                subtitle = subtitle,
                closeDescription = closeDesc,
                onDismissRequest = onDismissRequest,
                headerActions = headerActions,
                footer = footer,
                content = content,
            )
        }
    } else {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = modifier
                    .padding(24.dp)
                    .widthIn(min = 360.dp, max = maxDialogWidth)
                    .fillMaxWidth()
                    .heightIn(max = 760.dp),
                color = tokens.surface.raised,
                contentColor = tokens.text.primary,
                shape = RoundedCornerShape(tokens.radius.xxl),
                border = BorderStroke(1.dp, tokens.border.default),
                shadowElevation = 6.dp,
            ) {
                PosModalFrame(
                    title = title,
                    subtitle = subtitle,
                    closeDescription = closeDesc,
                    onDismissRequest = onDismissRequest,
                    headerActions = headerActions,
                    footer = footer,
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun PosModalFrame(
    title: String,
    subtitle: String?,
    closeDescription: String,
    onDismissRequest: () -> Unit,
    headerActions: @Composable RowScope.() -> Unit,
    footer: (@Composable RowScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.space5, vertical = tokens.spacing.space4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.text.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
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
            headerActions()
            PosTopBarIconButton(
                glyph = Glyph.CLOSE,
                contentDescription = closeDescription,
                onClick = onDismissRequest,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.border.subtle)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(horizontal = tokens.spacing.space5, vertical = tokens.spacing.space4),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
            content = content,
        )
        if (footer != null) {
            HorizontalDivider(thickness = 1.dp, color = tokens.border.subtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.spacing.space5, vertical = tokens.spacing.space3),
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = footer,
            )
        }
    }
}

/**
 * Clean top header for pushed sub-screens displaying parent breadcrumb + current screen title
 * + clear Back button + optional trailing actions, eliminating stacked duplicate headers.
 */
@Composable
public fun PosBreadcrumbHeader(
    parentTitle: String,
    currentTitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    includeStatusBarPadding: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val backDescription = when (language) {
        AppLanguage.ARABIC -> "العودة إلى $parentTitle"
        AppLanguage.ENGLISH -> "Back to $parentTitle"
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surface.card,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { if (includeStatusBarPadding) it.statusBarsPadding() else it },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(horizontal = tokens.spacing.space4, vertical = tokens.spacing.space2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
            ) {
                PosTopBarIconButton(
                    glyph = Glyph.BACK,
                    contentDescription = backDescription,
                    onClick = onBack,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = parentTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.text.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(tokens.radius.sm))
                                .clickable(role = Role.Button, onClick = onBack)
                                .padding(horizontal = 2.dp, vertical = 1.dp),
                        )
                        PosIcon(
                            glyph = Glyph.CHEVRON_RIGHT,
                            tint = tokens.text.muted,
                            size = 14.dp,
                        )
                        Text(
                            text = currentTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.text.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .semantics { heading() },
                        )
                    }
                    if (!subtitle.isNullOrBlank()) {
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
