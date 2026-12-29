package com.ukkera.pos.app

import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.LeaveGuard
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationState
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.ui.*
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Shared native CMP root. The caller owns and retains [runtime] across ordinary recomposition. */
@Composable
fun UkkeraApp(
    runtime: UkkeraRuntime,
    onExitRequest: () -> Unit = {},
    onLocalSetupRequest: (() -> Unit)? = null,
    onEmployeePolicyRequest: ((LocalSetupEmployeePolicyTarget) -> Unit)? = null,
    onMasterServiceRequest: (() -> Unit)? = null,
    preferredInitialArea: AppArea? = null,
    onPreferredInitialAreaConsumed: () -> Unit = {},
    lanConnectionBanner: LocalLanConnectionBannerState = LocalLanConnectionBannerState(),
    onRetryLanReconnect: (() -> Unit)? = null,
    onUpdateMasterEndpoint: ((String, Int) -> Unit)? = null,
) {
    val navigation by runtime.navigator.state.collectAsState()
    val presentation by runtime.presentation.collectAsState()
    androidx.compose.runtime.SideEffect { installPosNoticeTelemetry() }
    val token = runtime.navigator.token()
    val platformBack = rememberPlatformBack()
    val goBack: () -> Unit = {
        when {
            !navigation.attached -> Unit
            platformBack != null -> platformBack()
            else -> runtime.navigate(NavigationAction.Back, token, onExitRequest)
        }
    }
    var escapeDown by remember { mutableStateOf(false) }
    var cashierSearchShortcut by remember { mutableStateOf<(() -> Unit)?>(null) }
    var moreSheetOpen by remember(navigation.rootGeneration) { mutableStateOf(false) }
    var appliedPreferredArea by remember(navigation.rootGeneration, preferredInitialArea) { mutableStateOf(false) }
    DisposableEffect(runtime) {
        runtime.attachHost()
        onDispose { runtime.detachHost() }
    }
    // Native employee entry has already made the workspace choice. The runtime checks the root.
    LaunchedEffect(runtime) {
        if (onLocalSetupRequest != null) runtime.openSignIn(company = false, runtime.navigator.token())
    }
    LaunchedEffect(navigation.isWorkspace, navigation.rootGeneration, preferredInitialArea) {
        val target = preferredInitialArea
        if (target != null && !appliedPreferredArea && navigation.isWorkspace) {
            appliedPreferredArea = true
            if (target in navigation.stacks && navigation.selectedArea != target) {
                runtime.navigate(NavigationAction.SelectArea(target), runtime.navigator.token())
            }
            onPreferredInitialAreaConsumed()
        }
    }
    // Successful authentication removes its sign-in entry/coroutine scope. Authorization of
    // quarantined routes instead belongs to this new root, canceled on logout or host removal.
    LaunchedEffect(runtime, navigation.rootGeneration) { runtime.restoreAuthenticatedRoutes() }
    LaunchedEffect(runtime, navigation.rootGeneration) { runtime.monitorAuthenticatedSession() }
    CompositionLocalProvider(
        LocalEndpointSettings provides EndpointSettings(lanConnectionBanner, onUpdateMasterEndpoint),
        LocalAppLanguage provides presentation.language,
        LocalLayoutDirection provides presentation.language.direction,
    ) {
        PosTheme {
            Surface(
                Modifier.fillMaxSize().onPreviewKeyEvent { event ->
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
                            if (moreSheetOpen) moreSheetOpen = false
                            else if (confirmation != null) runtime.cancelLeave(confirmation.id)
                            else goBack()
                        }
                        true
                    }
                },
                color = CanvasBg,
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val trainingSurface = presentation.training ||
                        runtime.dependencies.compositionMode == LocalSetupCompositionMode.TRAINING
                    val fontScale = LocalDensity.current.fontScale
                    val expanded = usesSidebar(maxWidth.value, fontScale)
                    val rail = usesNavigationRail(maxWidth.value, fontScale)
                    val compactPhone = !expanded && !rail
                    val narrowSidebar = maxWidth < 1040.dp
                    val openStationSettings: (() -> Unit)? = if (runtime.stationSettingsAvailable()) {
                        { runtime.navigate(NavigationAction.Push(AppRoute.StationSettings(navigation.selectedArea)), token) }
                    } else null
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
                                onOpenStationHardware = openStationSettings,
                                onBack = goBack,
                            )
                            ConnectionStrip(
                                runtime, navigation, presentation, token, lanConnectionBanner,
                                onRetryLanReconnect, canUpdateEndpoint = onUpdateMasterEndpoint != null,
                            )
                            if (trainingSurface) PosStatusStrip(
                                copy(if (presentation.training) Copy.SYNTHETIC_BANNER else Copy.COMPOSITION_TRAINING_BANNER),
                            )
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
                            val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                            if (compactPhone && navigation.isWorkspace && !imeVisible) {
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
                            onOpenStationHardware = openStationSettings?.let { open ->
                                {
                                    moreSheetOpen = false
                                    open()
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
                            text = { Text(copy(if (trainingSurface) Copy.DISCARD_BODY else Copy.LIVE_DISCARD_BODY)) },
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

private fun isPrivateLanIpv4Address(host: String): Boolean {
    val parts = host.split('.')
    if (parts.size != 4) return false
    val octets = parts.map { part ->
        if (part.isEmpty() || part.length > 3 || !part.all(Char::isDigit)) return false
        part.toIntOrNull()?.takeIf { it in 0..255 } ?: return false
    }
    val a = octets[0]
    val b = octets[1]
    return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
}

/**
 * Connection state for the whole workspace. The current screen, its draft and any physical binding
 * stay untouched underneath; retry rechecks the same session and never signs out or pairs again.
 */
@Composable
private fun ConnectionStrip(
    runtime: UkkeraRuntime,
    navigation: NavigationState,
    presentation: RuntimePresentation,
    token: NavigationToken,
    lan: LocalLanConnectionBannerState,
    onRetryLan: (() -> Unit)?,
    canUpdateEndpoint: Boolean,
) {
    val offline = lan.status == LocalLanConnectionBannerStatus.OFFLINE
    val lanReconnecting = lan.status == LocalLanConnectionBannerStatus.RECONNECTING
    val sessionOnly = lan.status == LocalLanConnectionBannerStatus.HIDDEN
    if (sessionOnly && !presentation.sessionReconnecting) return
    val message = when {
        offline -> posText(Res.string.wave_connection_1_en, Res.string.wave_connection_1_ar)
        lanReconnecting -> posText(Res.string.wave_connection_0_en, Res.string.wave_connection_0_ar)
        else -> copy(Copy.SYNC_STATUS_RECONNECTING)
    }
    PosStatusStrip(
        text = message,
        problem = if (offline) PosProblem(code = "POS-NET-002", screen = "workspace.connection",
            severity = ProblemSeverity.WARNING, message = message) else null,
        busy = lanReconnecting || sessionOnly && presentation.refreshingSession,
        modifier = Modifier.testTag("connection-strip"),
    ) {
        val retry: (() -> Unit)? = if (sessionOnly) ({ runtime.retryConnection(token) }) else onRetryLan.takeIf { offline }
        retry?.let {
            TextButton(onClick = it, enabled = !sessionOnly || !presentation.refreshingSession) {
                Text(posText(Res.string.wave_retry_en, Res.string.wave_retry_ar))
            }
        }
        if (canUpdateEndpoint && navigation.activeEntry.route !is AppRoute.ConnectionSettings) {
            TextButton(onClick = {
                runtime.navigate(NavigationAction.Push(AppRoute.ConnectionSettings(navigation.selectedArea)), token)
            }) { Text(posText(Res.string.wave_connection_2_en, Res.string.wave_connection_2_ar)) }
        }
    }
}

/** Real station hardware only. Training surfaces never reach a physical printer or drawer. */
private fun UkkeraRuntime.stationSettingsAvailable(): Boolean =
    navigator.state.value.root == SecurityRoot.BRANCH_WORKSPACE && !presentation.value.training &&
        dependencies.compositionMode != LocalSetupCompositionMode.TRAINING &&
        dependencies.peripherals.capabilities.let {
            it.supportsTcpEscPos || it.supportsUsbEscPos || it.supportsBluetoothEscPos ||
                it.supportsSerialScanner || it.supportsSerialScale
        }

@Composable
internal fun StationSettingsScreen(runtime: UkkeraRuntime, token: NavigationToken) {
    if (!runtime.stationSettingsAvailable()) { LiveUnavailableScreen(token.area); return }
    val presentation by runtime.presentation.collectAsState()
    var dirty by remember(token.entryId) { mutableStateOf(false) }
    DisposableEffect(runtime, token.entryId, dirty) {
        val guard = if (dirty) runtime.navigator.registerGuard(token.entryId, LeaveGuard.DIRTY) else null
        onDispose { guard?.let(runtime.navigator::removeGuard) }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 1100.dp).fillMaxWidth()) {
            LocalPeripheralsSettingsSection(
                gateway = runtime.dependencies.peripherals,
                branchName = presentation.display?.branchName,
                actorName = presentation.display?.actorName,
                onUnsavedChangesChanged = { dirty = it },
            )
        }
    }
}

private data class EndpointSettings(val state: LocalLanConnectionBannerState, val update: ((String, Int) -> Unit)?)
private val LocalEndpointSettings = androidx.compose.runtime.staticCompositionLocalOf {
    EndpointSettings(LocalLanConnectionBannerState(), null)
}

@Composable
internal fun ConnectionSettingsScreen(runtime: UkkeraRuntime, token: NavigationToken) {
    val settings = LocalEndpointSettings.current
    var address by remember(settings.state.endpointAddress) { mutableStateOf(settings.state.endpointAddress.orEmpty()) }
    var port by remember(settings.state.endpointPort) { mutableStateOf(settings.state.endpointPort?.toString().orEmpty()) }
    val host = address.trim()
    val valid = isPrivateLanIpv4Address(host)
    val number = port.toIntOrNull()?.takeIf { it in 1..65535 }
    PosScreen(posText(Res.string.wave_endpoint_en, Res.string.wave_endpoint_ar), Modifier.verticalScroll(rememberScrollState())) {
        Text(posText(Res.string.wave_existing_pairing_en, Res.string.wave_existing_pairing_ar))
        PosTextField(address, posText(Res.string.wave_address_en, Res.string.wave_address_ar), { address = it })
        if (host.isNotEmpty() && !valid) {
            PosProblemBanner(PosProblem(code = "POS-NET-001", screen = "connection.settings",
                severity = ProblemSeverity.ERROR, message = posText(Res.string.wave_private_ip_en, Res.string.wave_private_ip_ar)))
        }
        PosTextField(port, posText(Res.string.wave_port_en, Res.string.wave_port_ar), { port = it.filter(Char::isDigit).take(5) })
        PosPrimaryButton(posText(Res.string.wave_reconnect_en, Res.string.wave_reconnect_ar), {
            val update = settings.update
            if (update != null && number != null && valid && runtime.navigator.isCurrent(token)) {
                runtime.navigate(NavigationAction.Back, token)
                if (!runtime.closed && runtime.navigator.state.value.rootGeneration == token.rootGeneration &&
                    runtime.navigator.state.value.activeEntry.id != token.entryId) update(host, number)
            }
        }, enabled = valid && number != null && settings.update != null)
        PosSecondaryButton(copy(Copy.BACK), { runtime.navigate(NavigationAction.Back, token) })
    }
}
