package com.ukkera.pos.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationState
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.ui.*
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText
import com.ukkera.pos.app.ui.posResolvedText

private enum class NavGroup(val enRes: org.jetbrains.compose.resources.StringResource, val arRes: org.jetbrains.compose.resources.StringResource) {
    OPERATIONS(Res.string.pos_platform_operations_en, Res.string.pos_platform_operations_ar),
    INVENTORY(Res.string.pos_platform_catalog_stock_en, Res.string.pos_platform_catalog_stock_ar),
    MANAGEMENT(Res.string.pos_platform_management_en, Res.string.pos_platform_management_ar),
}

private fun navGroupFor(area: AppArea): NavGroup = when (area) {
    AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER -> NavGroup.OPERATIONS
    AppArea.CATALOG, AppArea.STOCK, AppArea.PURCHASING -> NavGroup.INVENTORY
    else -> NavGroup.MANAGEMENT
}

/** Up to 4 primary bottom-bar tabs on compact phones; overflow moves into the More sheet. */
internal fun partitionCompactAreas(areas: List<AppArea>): Pair<List<AppArea>, List<AppArea>> {
    if (areas.size <= 4) return areas to emptyList()
    // Managers on phones get 1-tap access to the cross-platform Manager Dashboard right on the bottom bar.
    val preferred = if (AppArea.REPORTS in areas) {
        listOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.REPORTS)
    } else {
        listOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK)
    }
    val primary = mutableListOf<AppArea>()
    for (p in preferred) {
        if (p in areas && primary.size < 4) primary.add(p)
    }
    for (a in areas) {
        if (a !in primary && primary.size < 4) primary.add(a)
    }
    val overflow = areas.filterNot { it in primary }
    return primary to overflow
}

@Composable
internal fun Header(
    runtime: UkkeraRuntime,
    state: NavigationState,
    presentation: RuntimePresentation,
    token: NavigationToken,
    hasSideNav: Boolean,
    exit: () -> Unit,
    trainingSurface: Boolean,
    onOpenStationHardware: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val branchLabel = if (presentation.training) {
        copy(if (state.root == SecurityRoot.COMPANY_WORKSPACE) Copy.TRAINING_COMPANY_NAME else Copy.TRAINING_BRANCH_NAME)
    } else {
        presentation.display?.branchName ?: presentation.display?.companyName ?: copy(Copy.BRAND)
    }
    val barTitle = when {
        state.isWorkspace -> branchLabel
        else -> copy(Copy.BRAND)
    }
    val barSubtitle = when {
        state.isWorkspace && hasSideNav -> presentation.display?.companyName?.takeIf { it != branchLabel }
        !state.isWorkspace && !trainingSurface -> copy(Copy.LOCAL_BUILD)
        else -> null
    }
    val showBack = state.root != SecurityRoot.BOOTSTRAP && (!state.isWorkspace || state.activeStack.size > 1)
    val showBranchActions = !presentation.training &&
        runtime.dependencies.compositionMode != LocalSetupCompositionMode.TRAINING &&
        state.root == SecurityRoot.BRANCH_WORKSPACE

    PosTopAppBar(
        title = barTitle,
        subtitle = barSubtitle,
        showBrandMark = !hasSideNav,
        compact = !hasSideNav,
        statusPill = if (trainingSurface) {
            { StatusPill(copy(Copy.TRAINING), caution = true) }
        } else null,
        navigationIcon = if (showBack) {
            {
                PosTopBarIconButton(
                    glyph = Glyph.BACK,
                    contentDescription = copy(Copy.BACK),
                    onClick = onBack,
                    modifier = Modifier.testTag("header-back"),
                )
            }
        } else null,
        actions = {
            val languageLabel = copy(Copy.LANGUAGE)
            PosTopBarPillButton(
                text = copy(if (presentation.language == AppLanguage.ARABIC) Copy.ENGLISH else Copy.ARABIC),
                onClick = { runtime.changeLanguage(presentation.language.toggle()) },
                contentDescriptionText = languageLabel,
                modifier = Modifier.testTag("header-language"),
            )
            if (showBranchActions) {
                if (hasSideNav && onOpenStationHardware != null) {
                    val hardwareLabel = posResolvedText(presentation.language, Res.string.pos_platform_station_hardware_en, Res.string.pos_platform_station_hardware_ar)
                    PosTopBarIconButton(
                        glyph = Glyph.SETTINGS,
                        contentDescription = hardwareLabel,
                        onClick = onOpenStationHardware,
                        modifier = Modifier.testTag("header-station-hardware"),
                    )
                }
                if (hasSideNav) {
                    PosTopBarIconButton(
                        glyph = Glyph.REFRESH,
                        contentDescription = copy(Copy.REFRESH),
                        onClick = { runtime.refreshActiveWorkspace(token) },
                        enabled = !presentation.refreshingSession,
                        tint = PrimaryEmerald,
                        modifier = Modifier.testTag("header-renew-session"),
                    )
                }
                if (!hasSideNav) {
                    PosTopBarDivider()
                    PosTopBarIconButton(
                        glyph = Glyph.LOCK,
                        contentDescription = copy(Copy.LOCK_WORKSPACE),
                        onClick = { runtime.lock(token) },
                        modifier = Modifier.testTag("header-lock"),
                    )
                }
            }
            if (!hasSideNav && state.isWorkspace) {
                PosTopBarIconButton(
                    glyph = Glyph.EXIT,
                    contentDescription = copy(if (trainingSurface) Copy.EXIT_TRAINING else Copy.SIGN_OUT),
                    onClick = { runtime.navigate(NavigationAction.ExitWorkspace, token, exit) },
                    modifier = Modifier.testTag("header-exit"),
                )
            }
        },
    )
}

@Composable
internal fun Sidebar(
    runtime: UkkeraRuntime,
    state: NavigationState,
    presentation: RuntimePresentation,
    token: NavigationToken,
    exit: () -> Unit,
    trainingSurface: Boolean,
    narrow: Boolean,
) {
    val language = LocalAppLanguage.current
    val grouped = remember(state.stacks.keys.toList()) {
        val areas = state.stacks.keys.toList()
        NavGroup.entries.mapNotNull { group ->
            val items = areas.filter { navGroupFor(it) == group }
            if (items.isEmpty()) null else group to items
        }
    }
    val rawActorName = if (presentation.training) {
        copy(Copy.TRAINING_ACTOR)
    } else {
        presentation.display?.actorName.orEmpty().ifBlank {
            posText(Res.string.pos_platform_operator_en, Res.string.pos_platform_operator_ar)
        }
    }
    val (actorPrimary, actorRole) = remember(rawActorName, presentation.training) {
        val openParen = rawActorName.indexOf('(')
        val closeParen = rawActorName.lastIndexOf(')')
        if (openParen > 0 && closeParen > openParen) {
            rawActorName.substring(0, openParen).trim() to rawActorName.substring(openParen + 1, closeParen).trim()
        } else {
            rawActorName to null
        }
    }
    val initial = remember(actorPrimary) {
        actorPrimary.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "U"
    }

    val tokens = LocalUkkeraTokens.current
    val sb = tokens.sidebar
    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier
                .width(if (narrow) 204.dp else 242.dp)
                .fillMaxHeight()
                .background(sb.background)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(color = sb.activeBg, shape = RoundedCornerShape(10.dp)) {
                    PosIcon(Glyph.BAG, modifier = Modifier.padding(7.dp).size(17.dp), tint = sb.activeText)
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        copy(Copy.BRAND),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = sb.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (trainingSurface) copy(Copy.TRAINING)
                        else presentation.display?.branchName ?: presentation.display?.companyName ?: copy(Copy.LOCAL_BUILD),
                        style = MaterialTheme.typography.labelSmall,
                        color = sb.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider(color = sb.border)
            val navScroll = rememberScrollState()
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(navScroll),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                grouped.forEachIndexed { groupIdx, (group, areas) ->
                    if (groupIdx > 0) Spacer(Modifier.height(4.dp))
                    Text(
                        text = posText(group.enRes, group.arRes).let { if (language == AppLanguage.ARABIC) it else it.uppercase() },
                        style = MaterialTheme.typography.labelSmall,
                        color = sb.muted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                    areas.forEach { area ->
                        val isSelected = state.selectedArea == area
                        Surface(
                            onClick = { runtime.navigate(NavigationAction.SelectArea(area), token) },
                            color = if (isSelected) sb.activeBg else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .testTag("nav-sidebar-${area.name}")
                                .semantics {
                                    role = Role.Button
                                    selected = isSelected
                                },
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                PosIcon(
                                    areaGlyph(area),
                                    tint = if (isSelected) sb.activeText else sb.muted,
                                    modifier = Modifier.size(19.dp),
                                )
                                Text(
                                    areaTitle(area),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) sb.activeText else sb.text.copy(alpha = 0.88f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = sb.border)
            Surface(
                color = sb.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, sb.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(32.dp).background(sb.activeBg, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(initial, color = sb.activeText, style = MaterialTheme.typography.labelLarge)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            actorPrimary,
                            color = sb.text,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            actorRole ?: copy(if (presentation.training) Copy.TRAINING else Copy.LOCAL_SESSION),
                            color = sb.muted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { runtime.navigate(NavigationAction.ExitWorkspace, token, exit) },
                    modifier = Modifier.weight(1f).touchTarget().testTag("nav-sign-out"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, sb.border),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = sb.surface,
                        contentColor = sb.text,
                    ),
                ) {
                    PosIcon(Glyph.EXIT, tint = sb.muted, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(copy(if (trainingSurface) Copy.EXIT_TRAINING else Copy.SIGN_OUT))
                }
                SideNavLock(runtime, state, token, trainingSurface)
            }
        }
        VerticalDivider(thickness = 1.dp, color = sb.border)
    }
}

@Composable
private fun SideNavLock(
    runtime: UkkeraRuntime,
    state: NavigationState,
    token: NavigationToken,
    trainingSurface: Boolean,
) {
    if (trainingSurface || state.root != SecurityRoot.BRANCH_WORKSPACE) return
    IconButton(
        onClick = { runtime.lock(token) },
        modifier = Modifier.touchTarget().testTag("header-lock"),
    ) {
        PosIcon(Glyph.LOCK, copy(Copy.LOCK_WORKSPACE), tint = LocalUkkeraTokens.current.sidebar.text)
    }
}

/** Sleek 84dp Dark Obsidian AppRail for medium / tablet viewports (600–839dp). */
@Composable
internal fun NavigationRailBar(
    runtime: UkkeraRuntime,
    state: NavigationState,
    token: NavigationToken,
    exit: () -> Unit,
    trainingSurface: Boolean,
) {
    val tokens = LocalUkkeraTokens.current
    val sb = tokens.sidebar
    Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier
                .width(84.dp)
                .fillMaxHeight()
                .background(sb.background)
                .padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(color = sb.activeBg, shape = RoundedCornerShape(10.dp)) {
                PosIcon(Glyph.BAG, modifier = Modifier.padding(9.dp).size(19.dp), tint = sb.activeText)
            }
            Spacer(Modifier.height(4.dp))
            val scroll = rememberScrollState()
            val language = LocalAppLanguage.current
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                state.stacks.keys.forEach { area ->
                    val isSelected = state.selectedArea == area
                    val railLabel = when (area) {
                        AppArea.DRAWER -> posResolvedText(language, Res.string.pos_platform_drawer_en, Res.string.pos_platform_drawer_ar)
                        AppArea.CATALOG -> posResolvedText(language, Res.string.pos_platform_catalog_en, Res.string.pos_platform_catalog_ar)
                        AppArea.PURCHASING -> posResolvedText(language, Res.string.pos_platform_buying_en, Res.string.pos_platform_buying_ar)
                        AppArea.REPORTS -> posResolvedText(language, Res.string.pos_platform_dashboard_short_en, Res.string.pos_platform_dashboard_short_ar)
                        AppArea.PEOPLE -> posResolvedText(language, Res.string.pos_platform_people_en, Res.string.pos_platform_people_ar)
                        AppArea.COMPANY_SETTINGS -> posResolvedText(language, Res.string.pos_setup_company_en, Res.string.pos_setup_company_ar)
                        else -> areaTitle(area)
                    }
                    Surface(
                        onClick = { runtime.navigate(NavigationAction.SelectArea(area), token) },
                        color = if (isSelected) sb.activeBg else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .touchTarget()
                            .testTag("nav-rail-${area.name}")
                            .semantics { selected = isSelected },
                    ) {
                        Column(
                            Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            PosIcon(
                                areaGlyph(area),
                                tint = if (isSelected) sb.activeText else sb.muted,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                railLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) sb.activeText else sb.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = sb.border)
            SideNavLock(runtime, state, token, trainingSurface)
            IconButton(
                onClick = { runtime.navigate(NavigationAction.ExitWorkspace, token, exit) },
                modifier = Modifier.touchTarget().testTag("nav-rail-sign-out"),
            ) {
                PosIcon(
                    Glyph.EXIT,
                    copy(if (trainingSurface) Copy.EXIT_TRAINING else Copy.SIGN_OUT),
                    tint = sb.muted,
                )
            }
        }
        VerticalDivider(thickness = 1.dp, color = sb.border)
    }
}

/** Fixed 5-slot Bottom Navigation Bar for compact phones (<600dp) with a grouped More sheet. */
@Composable
internal fun CompactBottomBar(
    state: NavigationState,
    hasMoreActions: Boolean = false,
    onSelect: (AppArea) -> Unit,
    onOpenMore: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val (primary, overflow) = remember(state.stacks.keys) { partitionCompactAreas(state.stacks.keys.toList()) }
    val selectedInOverflow = state.selectedArea in overflow

    val tokens = LocalUkkeraTokens.current
    Surface(color = tokens.surface.card, shadowElevation = 2.dp) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = tokens.border.default)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                primary.forEach { area ->
                    val isSelected = state.selectedArea == area
                    val compactLabel = when (area) {
                        AppArea.DRAWER -> posResolvedText(language, Res.string.pos_platform_drawer_en, Res.string.pos_platform_drawer_ar)
                        AppArea.CATALOG -> posResolvedText(language, Res.string.pos_platform_catalog_en, Res.string.pos_platform_catalog_ar)
                        AppArea.REPORTS -> posResolvedText(language, Res.string.pos_platform_dashboard_short_en, Res.string.pos_platform_dashboard_short_ar)
                        AppArea.PEOPLE -> posResolvedText(language, Res.string.pos_platform_people_en, Res.string.pos_platform_people_ar)
                        AppArea.PURCHASING -> posResolvedText(language, Res.string.pos_platform_buying_en, Res.string.pos_platform_buying_ar)
                        else -> areaTitle(area)
                    }
                    BottomNavItem(
                        label = compactLabel,
                        glyph = areaGlyph(area),
                        selected = isSelected,
                        tag = "nav-bottom-${area.name}",
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(area) },
                    )
                }
                if (overflow.isNotEmpty() || hasMoreActions) {
                    BottomNavItem(
                        label = posText(Res.string.pos_platform_more_en, Res.string.pos_platform_more_ar),
                        glyph = Glyph.MENU,
                        selected = selectedInOverflow,
                        tag = "nav-bottom-more",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    glyph: Glyph,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    Column(
        modifier = modifier
            .padding(horizontal = 3.dp, vertical = 3.dp)
            .touchTarget()
            .testTag(tag)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(
            modifier = Modifier
                .background(if (selected) tokens.brand.action else Color.Transparent, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            PosIcon(glyph, tint = if (selected) tokens.brand.actionOn else tokens.text.secondary, modifier = Modifier.size(20.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) tokens.brand.action else tokens.text.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun CompactMoreWorkspacesDialog(
    runtime: UkkeraRuntime,
    state: NavigationState,
    presentation: RuntimePresentation,
    token: NavigationToken,
    onDismiss: () -> Unit,
    onSelect: (AppArea) -> Unit,
    onOpenStationHardware: (() -> Unit)? = null,
) {
    val (_, overflow) = remember(state.stacks.keys) { partitionCompactAreas(state.stacks.keys.toList()) }
    val grouped = remember(overflow) {
        NavGroup.entries.mapNotNull { group ->
            val items = overflow.filter { navGroupFor(it) == group }
            if (items.isEmpty()) null else group to items
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = SurfaceWhite,
        title = {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    posText(Res.string.pos_platform_more_workspaces_en, Res.string.pos_platform_more_workspaces_ar),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                TextButton(onClick = onDismiss, modifier = Modifier.touchTarget()) {
                    Text(copy(Copy.CLOSE))
                }
            }
        },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                grouped.forEach { (group, areas) ->
                    Text(
                        posText(group.enRes, group.arRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        areas.forEach { area ->
                            val isSelected = state.selectedArea == area
                            Surface(
                                onClick = { onSelect(area) },
                                color = if (isSelected) Mint else SurfaceSubtle,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (isSelected) PrimaryEmerald else Outline),
                                modifier = Modifier.fillMaxWidth().touchTarget().testTag("nav-more-${area.name}"),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PosIcon(areaGlyph(area), tint = if (isSelected) OnMint else TextPrimary)
                                    Text(
                                        areaTitle(area),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isSelected) OnMint else TextPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    PosIcon(Glyph.CHEVRON_RIGHT, tint = Muted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                if (!presentation.training &&
                    runtime.dependencies.compositionMode != LocalSetupCompositionMode.TRAINING &&
                    state.root == SecurityRoot.BRANCH_WORKSPACE
                ) {
                    HorizontalDivider(color = Outline)
                    if (onOpenStationHardware != null) {
                        Surface(
                            onClick = onOpenStationHardware,
                            color = SurfaceSubtle,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Outline),
                            modifier = Modifier.fillMaxWidth().touchTarget().testTag("nav-more-station-hardware"),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PosIcon(Glyph.PRINTER, tint = TextPrimary)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        posText(Res.string.pos_platform_station_hardware_en, Res.string.pos_platform_station_hardware_ar),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        posText(Res.string.pos_platform_printers_scanners_drawers_en, Res.string.pos_platform_printers_scanners_drawers_ar),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                PosIcon(Glyph.CHEVRON_RIGHT, tint = Muted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            runtime.refreshActiveWorkspace(token)
                            onDismiss()
                        },
                        enabled = !presentation.refreshingSession,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().touchTarget().testTag("nav-more-renew-session"),
                    ) {
                        PosIcon(Glyph.REFRESH, tint = TextPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(copy(Copy.REFRESH), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
    )
}
