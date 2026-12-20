package com.ukkera.pos.app

import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.BackCoordinator
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationEntry
import com.ukkera.pos.app.navigation.NavigationState
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.ui.*
import com.ukkera.pos.security.LocalSetupCompositionMode
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Shared native CMP root. The caller owns and retains [runtime] across ordinary recomposition. */
@Composable
fun UkkeraApp(
    runtime: UkkeraRuntime,
    onExitRequest: () -> Unit = {},
    onLocalSetupRequest: (() -> Unit)? = null,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)? = null,
    onMasterServiceRequest: (() -> Unit)? = null,
) {
    val navigation by runtime.navigator.state.collectAsState()
    val presentation by runtime.presentation.collectAsState()
    val token = runtime.navigator.token()
    var escapeDown by remember { mutableStateOf(false) }
    var cashierSearchShortcut by remember { mutableStateOf<(() -> Unit)?>(null) }
    var moreSheetOpen by remember(navigation.rootGeneration) { mutableStateOf(false) }
    var stationHardwareOpen by remember(navigation.rootGeneration) { mutableStateOf(false) }
    DisposableEffect(runtime) {
        runtime.attachHost()
        onDispose { runtime.detachHost() }
    }
    // Native employee entry has already made the workspace choice. The runtime checks the root.
    LaunchedEffect(runtime) {
        if (onLocalSetupRequest != null) runtime.openSignIn(company = false, runtime.navigator.token())
    }
    // Successful authentication removes its sign-in entry/coroutine scope. Authorization of
    // quarantined routes instead belongs to this new root, canceled on logout or host removal.
    LaunchedEffect(runtime, navigation.rootGeneration) { runtime.restoreAuthenticatedRoutes() }
    LaunchedEffect(runtime, navigation.rootGeneration) { runtime.monitorAuthenticatedSession() }
    CompositionLocalProvider(
        LocalAppLanguage provides presentation.language,
        LocalLayoutDirection provides presentation.language.direction,
    ) {
        PosTheme {
            Surface(
                Modifier.fillMaxSize().safeDrawingPadding().onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed)) {
                        val focusSearch = cashierSearchShortcut
                        if (navigation.confirmation == null && focusSearch != null) {
                            focusSearch()
                            true
                        } else false
                    } else if (event.key != Key.Escape) false
                    else {
                        if (event.type == KeyEventType.KeyUp) escapeDown = false
                        if (event.type == KeyEventType.KeyDown && !escapeDown) {
                            escapeDown = true
                            val confirmation = navigation.confirmation
                            if (stationHardwareOpen) stationHardwareOpen = false
                            else if (moreSheetOpen) moreSheetOpen = false
                            else if (confirmation != null) runtime.cancelLeave(confirmation.id)
                            else if (onLocalSetupRequest != null && navigation.activeEntry.route == AppRoute.BranchSignIn) {
                                if (!runtime.closed && runtime.navigator.isCurrent(token)) {
                                    runtime.navigate(NavigationAction.Back, token)
                                    onExitRequest()
                                }
                            } else runtime.navigate(NavigationAction.Back, token, onExitRequest)
                        }
                        true
                    }
                },
                color = CanvasBg,
            ) {
                BoxWithConstraints {
                    val trainingSurface = presentation.training ||
                        runtime.dependencies.compositionMode == LocalSetupCompositionMode.TRAINING
                    val fontScale = LocalDensity.current.fontScale
                    val expanded = usesSidebar(maxWidth.value, fontScale)
                    val rail = usesNavigationRail(maxWidth.value, fontScale)
                    val compactPhone = !expanded && !rail
                    val narrowSidebar = maxWidth < 1040.dp
                    val stationHardwareAvailable = !trainingSurface &&
                        navigation.root == SecurityRoot.BRANCH_WORKSPACE &&
                        AppArea.DEVICES in navigation.stacks.keys &&
                        AppArea.DEVICES in presentation.display?.allowedAreas.orEmpty() &&
                        runtime.dependencies.peripherals.capabilities.let {
                            it.supportsTcpEscPos || it.supportsUsbEscPos || it.supportsBluetoothEscPos ||
                                it.supportsSerialScanner || it.supportsSerialScale
                        }
                    LaunchedEffect(stationHardwareAvailable) {
                        if (!stationHardwareAvailable) stationHardwareOpen = false
                    }
                    Row(Modifier.fillMaxSize()) {
                        if (expanded && navigation.isWorkspace) {
                            Sidebar(runtime, navigation, presentation, token, onExitRequest, trainingSurface, narrowSidebar)
                        } else if (rail && navigation.isWorkspace) {
                            NavigationRailBar(runtime, navigation, token, onExitRequest, trainingSurface)
                        }
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Header(
                                runtime = runtime,
                                state = navigation,
                                presentation = presentation,
                                token = token,
                                hasSideNav = expanded || rail,
                                exit = onExitRequest,
                                trainingSurface = trainingSurface,
                                onOpenStationHardware = if (stationHardwareAvailable) ({ stationHardwareOpen = true }) else null,
                                directBackToEntry = onLocalSetupRequest != null && navigation.activeEntry.route == AppRoute.BranchSignIn,
                            )
                            if (trainingSurface) {
                                Surface(color = AmberSurface, modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PosIcon(Glyph.WARNING, tint = AmberText, modifier = Modifier.size(16.dp))
                                        Text(
                                            copy(if (presentation.training) Copy.SYNTHETIC_BANNER else Copy.COMPOSITION_TRAINING_BANNER),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AmberText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                // Root reset discards all old protected animations/saveable owners, not an overlay.
                                if (!runtime.closed) key(navigation.rootGeneration) {
                                    NavigationHost(
                                        runtime,
                                        navigation,
                                        onExitRequest,
                                        onLocalSetupRequest,
                                        onEmployeePolicyRequest,
                                        onMasterServiceRequest,
                                    ) {
                                        cashierSearchShortcut = it
                                    }
                                }
                            }
                            if (compactPhone && navigation.isWorkspace) {
                                CompactBottomBar(
                                    state = navigation,
                                    hasMoreActions = !trainingSurface && navigation.root == SecurityRoot.BRANCH_WORKSPACE,
                                    onSelect = { area -> runtime.navigate(NavigationAction.SelectArea(area), token) },
                                    onOpenMore = { moreSheetOpen = true },
                                )
                            }
                        }
                    }
                    if (moreSheetOpen && compactPhone && navigation.isWorkspace) {
                        CompactMoreWorkspacesDialog(
                            runtime = runtime,
                            state = navigation,
                            presentation = presentation,
                            token = token,
                            onDismiss = { moreSheetOpen = false },
                            onSelect = { area ->
                                moreSheetOpen = false
                                runtime.navigate(NavigationAction.SelectArea(area), token)
                            },
                            onOpenStationHardware = if (stationHardwareAvailable) {
                                {
                                    moreSheetOpen = false
                                    stationHardwareOpen = true
                                }
                            } else null,
                        )
                    }
                    if (stationHardwareOpen && stationHardwareAvailable) {
                        val language = LocalAppLanguage.current
                        AlertDialog(
                            onDismissRequest = { stationHardwareOpen = false },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = SurfaceWhite,
                            title = { Text(if (language == AppLanguage.ARABIC) "أجهزة المحطة" else "Station hardware") },
                            text = {
                                Column(
                                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    LocalPeripheralsSettingsSection(
                                        gateway = runtime.dependencies.peripherals,
                                        branchName = presentation.display?.branchName,
                                        actorName = presentation.display?.actorName,
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { stationHardwareOpen = false }, modifier = Modifier.touchTarget()) {
                                    Text(copy(Copy.CLOSE))
                                }
                            },
                        )
                    }
                    navigation.confirmation?.let { pending ->
                        AlertDialog(
                            onDismissRequest = { runtime.cancelLeave(pending.id) },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = SurfaceWhite,
                            title = { Text(copy(Copy.DISCARD_TITLE)) },
                            text = { Text(copy(Copy.DISCARD_BODY)) },
                            confirmButton = {
                                Button(
                                    onClick = { runtime.confirmLeave(pending.id, onExitRequest) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) { Text(copy(Copy.DISCARD_LEAVE)) }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { runtime.cancelLeave(pending.id) },
                                    modifier = Modifier.touchTarget(),
                                ) { Text(copy(Copy.KEEP_WORKING)) }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Text-size-aware breakpoint, independent of platform and locale. */
fun usesSidebar(widthDp: Float, fontScale: Float): Boolean = widthDp / fontScale.coerceAtLeast(1f) >= 840f

/** Tablet / medium breakpoint using an 84dp dark navigation rail. */
fun usesNavigationRail(widthDp: Float, fontScale: Float): Boolean {
    val effective = widthDp / fontScale.coerceAtLeast(1f)
    return effective >= 600f && effective < 840f
}

private enum class NavGroup(val en: String, val ar: String) {
    OPERATIONS("Operations", "العمليات"),
    INVENTORY("Catalog & Stock", "الأصناف والمخزون"),
    MANAGEMENT("Management", "الإدارة"),
}

private fun navGroupFor(area: AppArea): NavGroup = when (area) {
    AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER -> NavGroup.OPERATIONS
    AppArea.CATALOG, AppArea.STOCK, AppArea.PURCHASING -> NavGroup.INVENTORY
    else -> NavGroup.MANAGEMENT
}

/** Up to 4 primary bottom-bar tabs on compact phones; overflow moves into the More sheet. */
private fun partitionCompactAreas(areas: List<AppArea>): Pair<List<AppArea>, List<AppArea>> {
    if (areas.size <= 4) return areas to emptyList()
    val preferred = listOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK)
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
private fun Header(
    runtime: UkkeraRuntime,
    state: NavigationState,
    presentation: RuntimePresentation,
    token: NavigationToken,
    hasSideNav: Boolean,
    exit: () -> Unit,
    trainingSurface: Boolean,
    onOpenStationHardware: (() -> Unit)? = null,
    directBackToEntry: Boolean = false,
) {
    Surface(color = SurfaceWhite) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = if (hasSideNav) 20.dp else 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.root != SecurityRoot.BOOTSTRAP && (!state.isWorkspace || state.activeStack.size > 1)) {
                    IconButton(
                        onClick = {
                            if (directBackToEntry) {
                                if (!runtime.closed && runtime.navigator.isCurrent(token)) {
                                    runtime.navigate(NavigationAction.Back, token)
                                    exit()
                                }
                            } else {
                                runtime.navigate(NavigationAction.Back, token, exit)
                            }
                        },
                        Modifier.touchTarget().testTag("header-back"),
                    ) { PosIcon(Glyph.BACK, copy(Copy.BACK), tint = TextPrimary) }
                }
                if (!hasSideNav) {
                    Surface(color = PrimaryEmerald, shape = RoundedCornerShape(10.dp)) {
                        PosIcon(Glyph.BAG, tint = Color.White, modifier = Modifier.padding(7.dp).size(18.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (state.isWorkspace) {
                            if (presentation.training) copy(if (state.root == SecurityRoot.COMPANY_WORKSPACE) Copy.TRAINING_COMPANY_NAME else Copy.TRAINING_BRANCH_NAME)
                            else presentation.display?.branchName ?: presentation.display?.companyName ?: copy(Copy.BRAND)
                        } else copy(Copy.BRAND),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (trainingSurface) {
                        Text(
                            copy(Copy.TRAINING),
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (!state.isWorkspace) {
                        Text(
                            copy(Copy.LOCAL_BUILD),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val languageLabel = copy(Copy.LANGUAGE)
                OutlinedButton(
                    onClick = { runtime.changeLanguage(presentation.language.toggle()) },
                    modifier = Modifier.touchTarget().testTag("header-language").semantics { contentDescription = languageLabel },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Outline),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        copy(if (presentation.language == AppLanguage.ARABIC) Copy.ENGLISH else Copy.ARABIC),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                }
                if (!presentation.training &&
                    runtime.dependencies.compositionMode != LocalSetupCompositionMode.TRAINING &&
                    state.root == SecurityRoot.BRANCH_WORKSPACE
                ) {
                    if (hasSideNav && onOpenStationHardware != null) {
                        val hardwareLabel = if (presentation.language == AppLanguage.ARABIC) "أجهزة المحطة" else "Station hardware"
                        IconButton(
                            onClick = onOpenStationHardware,
                            modifier = Modifier.touchTarget().testTag("header-station-hardware"),
                        ) {
                            PosIcon(Glyph.SETTINGS, hardwareLabel, tint = TextPrimary)
                        }
                    }
                    if (hasSideNav) {
                        IconButton(
                            onClick = { runtime.refreshLocalSession(token) },
                            enabled = !presentation.refreshingSession,
                            modifier = Modifier.touchTarget().testTag("header-renew-session"),
                        ) {
                            PosIcon(Glyph.REFRESH, copy(Copy.RENEW_SESSION), tint = Muted)
                        }
                    }
                    IconButton(
                        onClick = { runtime.lock(token) },
                        modifier = Modifier.touchTarget().testTag("header-lock"),
                    ) {
                        PosIcon(Glyph.LOCK, copy(Copy.LOCK_WORKSPACE), tint = TextPrimary)
                    }
                }
                if (!hasSideNav && state.isWorkspace) {
                    IconButton(
                        onClick = { runtime.navigate(NavigationAction.ExitWorkspace, token, exit) },
                        modifier = Modifier.touchTarget().testTag("header-exit"),
                    ) {
                        PosIcon(Glyph.EXIT, copy(if (trainingSurface) Copy.EXIT_TRAINING else Copy.SIGN_OUT), tint = TextPrimary)
                    }
                }
            }
            HorizontalDivider(color = Outline)
        }
    }
}

@Composable
private fun Sidebar(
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
            if (language == AppLanguage.ARABIC) "المشغّل" else "Operator"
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
    val initial = actorPrimary.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "U"

    Column(
        Modifier.width(if (narrow) 184.dp else 236.dp).fillMaxHeight().background(Forest).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = PrimaryEmerald, shape = RoundedCornerShape(10.dp)) {
                PosIcon(Glyph.BAG, modifier = Modifier.padding(6.dp).size(18.dp), tint = Color.White)
            }
            Column {
                Text(copy(Copy.BRAND), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                Text(
                    if (trainingSurface) copy(Copy.TRAINING) else copy(Copy.LOCAL_BUILD),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94B8AE),
                    maxLines = 1,
                )
            }
        }
        HorizontalDivider(color = Color(0xFF1E403E))
        val navScroll = rememberScrollState()
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(navScroll),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            grouped.forEachIndexed { groupIdx, (group, areas) ->
                if (groupIdx > 0) Spacer(Modifier.height(4.dp))
                Text(
                    text = if (language == AppLanguage.ARABIC) group.ar else group.en.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF8FB5AA),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                )
                areas.forEach { area ->
                    val isSelected = state.selectedArea == area
                    Button(
                        onClick = { runtime.navigate(NavigationAction.SelectArea(area), token) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .touchTarget()
                            .testTag("nav-sidebar-${area.name}")
                            .semantics { selected = isSelected },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) Mint else Color.Transparent,
                            contentColor = if (isSelected) OnMint else Color(0xFFE2EFEA),
                        ),
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
                    ) {
                        PosIcon(areaGlyph(area), tint = if (isSelected) OnMint else Color(0xFFA7CFC3), modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            areaTitle(area),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = Color(0xFF1E403E))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(32.dp).background(PrimaryEmerald, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(initial, color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.weight(1f)) {
                Text(actorPrimary, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    actorRole ?: copy(if (presentation.training) Copy.TRAINING else Copy.LOCAL_SESSION),
                    color = Color(0xFF94B8AE),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        OutlinedButton(
            onClick = { runtime.navigate(NavigationAction.ExitWorkspace, token, exit) },
            modifier = Modifier.fillMaxWidth().touchTarget().testTag("nav-sign-out"),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, Color(0xFF2D5552)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        ) {
            PosIcon(Glyph.EXIT, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(copy(if (trainingSurface) Copy.EXIT_TRAINING else Copy.SIGN_OUT))
        }
    }
}

/** Sleek 84dp Navigation Rail for medium / tablet viewports (600–919dp). */
@Composable
private fun NavigationRailBar(
    runtime: UkkeraRuntime,
    state: NavigationState,
    token: NavigationToken,
    exit: () -> Unit,
    trainingSurface: Boolean,
) {
    Column(
        Modifier.width(84.dp).fillMaxHeight().background(Forest).padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(color = PrimaryEmerald, shape = RoundedCornerShape(10.dp)) {
            PosIcon(Glyph.BAG, modifier = Modifier.padding(8.dp).size(20.dp), tint = Color.White)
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
                    AppArea.DRAWER -> if (language == AppLanguage.ARABIC) "الدرج" else "Drawer"
                    AppArea.CATALOG -> if (language == AppLanguage.ARABIC) "الأصناف" else "Catalog"
                    AppArea.PURCHASING -> if (language == AppLanguage.ARABIC) "الشراء" else "Buying"
                    AppArea.PEOPLE -> if (language == AppLanguage.ARABIC) "الأفراد" else "People"
                    AppArea.COMPANY_SETTINGS -> if (language == AppLanguage.ARABIC) "الشركة" else "Company"
                    else -> areaTitle(area)
                }
                Surface(
                    onClick = { runtime.navigate(NavigationAction.SelectArea(area), token) },
                    color = if (isSelected) Mint else Color.Transparent,
                    shape = RoundedCornerShape(12.dp),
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
                        PosIcon(areaGlyph(area), tint = if (isSelected) OnMint else Color(0xFFA7CFC3), modifier = Modifier.size(20.dp))
                        Text(
                            railLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) OnMint else Color(0xFFE2EFEA),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        IconButton(
            onClick = { runtime.navigate(NavigationAction.ExitWorkspace, token, exit) },
            modifier = Modifier.touchTarget().testTag("nav-rail-sign-out"),
        ) {
            PosIcon(Glyph.EXIT, copy(if (trainingSurface) Copy.EXIT_TRAINING else Copy.SIGN_OUT), tint = Color.White)
        }
    }
}

/** Fixed 5-slot Bottom Navigation Bar for compact phones (<600dp) with a grouped More sheet. */
@Composable
private fun CompactBottomBar(
    state: NavigationState,
    hasMoreActions: Boolean = false,
    onSelect: (AppArea) -> Unit,
    onOpenMore: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val allAreas = state.stacks.keys.toList()
    val (primary, overflow) = remember(allAreas) { partitionCompactAreas(allAreas) }
    val selectedInOverflow = state.selectedArea in overflow

    Surface(color = SurfaceWhite, shadowElevation = 6.dp) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = Outline)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                primary.forEach { area ->
                    val isSelected = state.selectedArea == area
                    val compactLabel = if (area == AppArea.DRAWER && language == AppLanguage.ENGLISH) {
                        "Drawer"
                    } else {
                        areaTitle(area)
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
                        label = if (language == AppLanguage.ARABIC) "المزيد" else "More",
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
    Column(
        modifier = modifier
            .touchTarget()
            .testTag(tag)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(
            modifier = Modifier
                .background(if (selected) Mint else Color.Transparent, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            PosIcon(glyph, tint = if (selected) OnMint else Muted, modifier = Modifier.size(20.dp))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) PrimaryEmerald else Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CompactMoreWorkspacesDialog(
    runtime: UkkeraRuntime,
    state: NavigationState,
    presentation: RuntimePresentation,
    token: NavigationToken,
    onDismiss: () -> Unit,
    onSelect: (AppArea) -> Unit,
    onOpenStationHardware: (() -> Unit)? = null,
) {
    val language = LocalAppLanguage.current
    val allAreas = state.stacks.keys.toList()
    val (_, overflow) = remember(allAreas) { partitionCompactAreas(allAreas) }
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
                    if (language == AppLanguage.ARABIC) "مساحات العمل" else "More workspaces",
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
                        if (language == AppLanguage.ARABIC) group.ar else group.en,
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
                                        if (language == AppLanguage.ARABIC) "أجهزة المحطة" else "Station hardware",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (language == AppLanguage.ARABIC) "الطابعات والماسحات والأدراج" else "Printers, scanners & drawers",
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
                            runtime.refreshLocalSession(token)
                            onDismiss()
                        },
                        enabled = !presentation.refreshingSession,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().touchTarget().testTag("nav-more-renew-session"),
                    ) {
                        PosIcon(Glyph.REFRESH, tint = TextPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(copy(Copy.RENEW_SESSION), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun NavigationHost(
    runtime: UkkeraRuntime,
    state: NavigationState,
    exit: () -> Unit,
    onLocalSetupRequest: (() -> Unit)?,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)?,
    onMasterServiceRequest: (() -> Unit)?,
    registerCashierSearch: ((() -> Unit)?) -> Unit,
) {
    val rootScope = runtime.rootScope
    val token = runtime.navigator.token()
    // All stacks remain decorated while only one is displayed: tab switches retain intended VMs.
    val decorated = state.stacks.mapValues { (area, entries) ->
        key(area) {
            rememberDecoratedNavEntries(
                backStack = entries,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(viewModelStoreOwner = rootScope, removeViewModelStoreOnPop = { true }),
                ),
                entryProvider = { entry ->
                    NavEntry(entry, contentKey = "${state.rootGeneration}:${entry.id}") { current ->
                        val title = areaTitle(RouteRegistry.area(current.route))
                        Box(Modifier.fillMaxSize().semantics { paneTitle = title }) {
                            val model = koinViewModel<EntryViewModel>(key = "entry-${current.id}", scope = rootScope.koinScope, parameters = { parametersOf(current.id) })
                            // Nav3 caches entry content by backstack. Observe policy-only revisions
                            // inside that cached content, not merely in its remembered provider.
                            val entryNavigation by runtime.navigator.state.collectAsState()
                            // An outgoing animated entry must NEVER capture the incoming entry's identity.
                            val entryToken = runtime.navigator.token().copy(
                                rootGeneration = entryNavigation.rootGeneration,
                                revision = entryNavigation.revision,
                                entryId = current.id,
                                area = RouteRegistry.area(current.route),
                            )
                            EntryAdapter(
                                runtime,
                                current.route,
                                model,
                                entryToken,
                                exit,
                                onLocalSetupRequest,
                                onEmployeePolicyRequest,
                                onMasterServiceRequest,
                                registerCashierSearch,
                            )
                        }
                    }
                },
            )
        }
    }
    val preview = BackCoordinator.allowsPredictivePreview(state)
    val sceneStrategies = remember(preview) { listOf(DynamicBackPreviewStrategy(preview)) }
    // Keep one Scene type and one NavDisplay across preview-eligibility changes so the active
    // SaveableStateProvider key is never mounted twice during a leave-confirmation transition,
    // while still stripping Scene.previousEntries whenever predictive back preview is disallowed.
    val handleBack: () -> Unit = {
        if (onLocalSetupRequest != null && state.activeEntry.route == AppRoute.BranchSignIn) {
            if (!runtime.closed && runtime.navigator.isCurrent(token)) {
                runtime.navigate(NavigationAction.Back, token)
                exit()
            }
        } else {
            runtime.navigate(NavigationAction.Back, token, exit)
        }
    }
    NavDisplay(
        entries = decorated.getValue(state.selectedArea),
        modifier = Modifier.fillMaxSize(),
        sceneStrategies = sceneStrategies,
        onBack = handleBack,
    )
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = !preview && state.attached,
        onBackCompleted = {
            state.confirmation?.let { runtime.cancelLeave(it.id) }
                ?: handleBack()
        },
    )
}

private data class DynamicBackPreviewStrategy(private val allowPreview: Boolean) : SceneStrategy<NavigationEntry> {
    override fun SceneStrategyScope<NavigationEntry>.calculateScene(entries: List<NavEntry<NavigationEntry>>): Scene<NavigationEntry> =
        PosNavScene(entries.last(), if (allowPreview) entries.dropLast(1) else emptyList())
}

private data class PosNavScene(
    val entry: NavEntry<NavigationEntry>,
    override val previousEntries: List<NavEntry<NavigationEntry>>,
) : Scene<NavigationEntry> {
    override val key: Any get() = entry.contentKey
    override val entries: List<NavEntry<NavigationEntry>> = listOf(entry)
    override val content: @Composable () -> Unit = { entry.Content() }
}

@Composable
private fun EntryAdapter(
    runtime: UkkeraRuntime,
    route: AppRoute,
    model: EntryViewModel,
    token: NavigationToken,
    exit: () -> Unit,
    onLocalSetupRequest: (() -> Unit)?,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)?,
    onMasterServiceRequest: (() -> Unit)?,
    registerCashierSearch: ((() -> Unit)?) -> Unit,
) {
    val entryState by model.state.collectAsState()
    val training = runtime.rootScope.session.training
    if (route == AppRoute.SessionAccess) {
        LocalSessionAccessScreen(runtime, token)
        return
    }
    if (training == null && runtime.navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE) {
        if (route == AppRoute.SetupClosure) {
            LocalSetupClosureScreen(runtime, token, model)
            return
        }
        LocalWorkflowScreen(runtime, route, model, token, onEmployeePolicyRequest, registerSearchShortcut = registerCashierSearch)
        return
    }
    when (route) {
        AppRoute.Start -> WelcomeScreen(runtime, token, onLocalSetupRequest)
        AppRoute.BranchSignIn -> SignInScreen(
            runtime,
            token,
            company = false,
            onLocalSetupRequest = onLocalSetupRequest,
            onMasterServiceRequest = onMasterServiceRequest,
            onBackToEntry = if (onLocalSetupRequest != null) exit else null,
        )
        AppRoute.LocalEnrollment -> EnrollmentScreen(runtime, token)
        AppRoute.CompanySignIn -> SignInScreen(runtime, token, company = true)
        AppRoute.SessionAccess -> Unit // Status is handled before any business-controller access.
        AppRoute.Cashier -> if (training != null) CashierScreen(
            training,
            entryState,
            model::change,
            review = { runtime.navigate(NavigationAction.Push(AppRoute.QuotePreview), token) },
            registerSearchShortcut = registerCashierSearch,
        ) else LiveUnavailableScreen(AppArea.CASHIER)
        AppRoute.QuotePreview -> if (training != null) QuoteScreen(
            training,
            back = { runtime.navigate(NavigationAction.Back, token, exit) },
        ) else LiveUnavailableScreen(AppArea.CASHIER)
        AppRoute.Orders -> if (training != null) OrdersScreen { id -> runtime.navigate(NavigationAction.Push(AppRoute.Order(id)), token) } else LiveUnavailableScreen(AppArea.ORDERS)
        is AppRoute.Order -> if (training != null) OrderDetailScreen(route.orderId) else LiveUnavailableScreen(AppArea.ORDERS)
        AppRoute.Food, is AppRoute.FoodOrder, is AppRoute.FoodStation, is AppRoute.FoodHandoff -> FoodUnavailableTraining()
        AppRoute.Drawer -> if (training != null) DrawerScreen(entryState, model::change) else LiveUnavailableScreen(AppArea.DRAWER)
        AppRoute.Stock -> if (training != null) StockScreen(training, entryState, model::change) else LiveUnavailableScreen(AppArea.STOCK)
        AppRoute.Reports -> ReportsScreen()
        AppRoute.Setup -> SetupScreen(runtime.dependencies.platform) { step -> runtime.navigate(NavigationAction.Push(AppRoute.SetupStep(step)), token) }
        is AppRoute.SetupStep -> SetupStepScreen(route.step, training != null, entryState, model::change)
        AppRoute.SetupClosure -> LiveUnavailableScreen(AppArea.SETUP)
        AppRoute.Catalog, AppRoute.People, AppRoute.Purchasing, AppRoute.Devices, AppRoute.CompanySettings ->
            CompanyScreen(RouteRegistry.area(route), training)
    }
}
