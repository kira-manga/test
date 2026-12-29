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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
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
    var escapeDown by remember { mutableStateOf(false) }
    var cashierSearchShortcut by remember { mutableStateOf<(() -> Unit)?>(null) }
    var moreSheetOpen by remember(navigation.rootGeneration) { mutableStateOf(false) }
    var stationHardwareOpen by remember(navigation.rootGeneration) { mutableStateOf(false) }
    var stationHardwareDirty by remember(navigation.rootGeneration) { mutableStateOf(false) }
    var confirmDiscardStationHardware by remember(navigation.rootGeneration) { mutableStateOf(false) }
    var updateEndpointDialogOpen by remember { mutableStateOf(false) }
    var updateEndpointHost by remember(lanConnectionBanner.endpointAddress) {
        mutableStateOf(lanConnectionBanner.endpointAddress.orEmpty())
    }
    var updateEndpointPort by remember(lanConnectionBanner.endpointPort) {
        mutableStateOf(lanConnectionBanner.endpointPort?.toString().orEmpty())
    }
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
                            if (confirmDiscardStationHardware) confirmDiscardStationHardware = false
                            else if (stationHardwareOpen) {
                                if (stationHardwareDirty) confirmDiscardStationHardware = true
                                else stationHardwareOpen = false
                            }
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
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val trainingSurface = presentation.training ||
                        runtime.dependencies.compositionMode == LocalSetupCompositionMode.TRAINING
                    val fontScale = LocalDensity.current.fontScale
                    val expanded = usesSidebar(maxWidth.value, fontScale)
                    val rail = usesNavigationRail(maxWidth.value, fontScale)
                    val compactPhone = !expanded && !rail
                    val narrowSidebar = maxWidth < 1040.dp
                    val stationHardwareAvailable = !trainingSurface &&
                        navigation.root == SecurityRoot.BRANCH_WORKSPACE &&
                        runtime.dependencies.peripherals.capabilities.let {
                            it.supportsTcpEscPos || it.supportsUsbEscPos || it.supportsBluetoothEscPos ||
                                it.supportsSerialScanner || it.supportsSerialScale
                        }
                    LaunchedEffect(stationHardwareAvailable) {
                        if (!stationHardwareAvailable) {
                            stationHardwareOpen = false
                            stationHardwareDirty = false
                            confirmDiscardStationHardware = false
                        }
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
                            if (lanConnectionBanner.status != LocalLanConnectionBannerStatus.HIDDEN) {
                                val isArabic = presentation.language == AppLanguage.ARABIC
                                val isReconnecting = lanConnectionBanner.status == LocalLanConnectionBannerStatus.RECONNECTING
                                Surface(color = AmberSurface, modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (isReconnecting) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                                color = AmberText,
                                            )
                                        } else {
                                            PosIcon(Glyph.WARNING, tint = AmberText, modifier = Modifier.size(16.dp))
                                        }
                                        Text(
                                            text = if (isReconnecting) {
                                                if (isArabic) "جاري إعادة الاتصال بالجهاز الرئيسي للفرع…"
                                                else "Reconnecting to branch Master…"
                                            } else {
                                                if (isArabic) "تعذر الوصول للجهاز الرئيسي للفرع"
                                                else "Branch Master unreachable"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AmberText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (!isReconnecting && onRetryLanReconnect != null) {
                                            TextButton(onClick = onRetryLanReconnect) {
                                                Text(
                                                    if (isArabic) "إعادة المحاولة" else "Retry",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = AmberText,
                                                )
                                            }
                                        }
                                        if (onUpdateMasterEndpoint != null) {
                                            TextButton(onClick = { updateEndpointDialogOpen = true }) {
                                                Text(
                                                    if (isArabic) "تحديث IP/المنفذ" else "Update IP/Port",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = AmberText,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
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
                            onOpenStationHardware = if (stationHardwareAvailable) {
                                {
                                    moreSheetOpen = false
                                    stationHardwareOpen = true
                                }
                            } else null,
                        )
                    }
                    if (stationHardwareOpen && stationHardwareAvailable) {
                        val requestCloseHardware: () -> Unit = {
                            if (stationHardwareDirty) confirmDiscardStationHardware = true
                            else stationHardwareOpen = false
                        }
                        AlertDialog(
                            onDismissRequest = requestCloseHardware,
                            shape = RoundedCornerShape(20.dp),
                            containerColor = SurfaceWhite,
                            title = { Text(posText(Res.string.pos_platform_station_hardware_en, Res.string.pos_platform_station_hardware_ar)) },
                            text = {
                                Column(
                                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    LocalPeripheralsSettingsSection(
                                        gateway = runtime.dependencies.peripherals,
                                        branchName = presentation.display?.branchName,
                                        actorName = presentation.display?.actorName,
                                        onUnsavedChangesChanged = { stationHardwareDirty = it },
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = requestCloseHardware, modifier = Modifier.touchTarget()) {
                                    Text(copy(Copy.CLOSE))
                                }
                            },
                        )
                    }
                    if (confirmDiscardStationHardware) {
                        AlertDialog(
                            onDismissRequest = { confirmDiscardStationHardware = false },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = SurfaceWhite,
                            title = { Text(posText(Res.string.pos_platform_discard_hardware_title_en, Res.string.pos_platform_discard_hardware_title_ar)) },
                            text = { Text(posText(Res.string.pos_platform_discard_hardware_body_en, Res.string.pos_platform_discard_hardware_body_ar)) },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        confirmDiscardStationHardware = false
                                        stationHardwareDirty = false
                                        stationHardwareOpen = false
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) { Text(posText(Res.string.pos_platform_discard_close_en, Res.string.pos_platform_discard_close_ar)) }
                            },
                            dismissButton = {
                                TextButton(onClick = { confirmDiscardStationHardware = false }, modifier = Modifier.touchTarget()) {
                                    Text(copy(Copy.KEEP_WORKING))
                                }
                            },
                        )
                    }
                    if (updateEndpointDialogOpen && onUpdateMasterEndpoint != null) {
                        val isArabic = presentation.language == AppLanguage.ARABIC
                        val parsedPort = updateEndpointPort.trim().toIntOrNull()?.takeIf { it in 1..65535 }
                        val trimmedHost = updateEndpointHost.trim()
                        val validPrivateIpv4 = isPrivateLanIpv4Address(trimmedHost)
                        AlertDialog(
                            onDismissRequest = { updateEndpointDialogOpen = false },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = SurfaceWhite,
                            title = {
                                Text(
                                    if (isArabic) "تحديث عنوان IP ومنفذ الجهاز الرئيسي"
                                    else "Update Master IP & Port",
                                )
                            },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        if (isArabic) "أدخل عنوان IP والمنفذ الجديدين للجهاز الرئيسي لإعادة الاتصال بدون إعادة الاقتران."
                                        else "Enter the Master's new LAN IP and port to reconnect using this device's existing pairing.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    OutlinedTextField(
                                        value = updateEndpointHost,
                                        onValueChange = { updateEndpointHost = it },
                                        label = { Text(if (isArabic) "عنوان IP للجهاز الرئيسي" else "Master LAN IP") },
                                        isError = trimmedHost.isNotEmpty() && !validPrivateIpv4,
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (trimmedHost.isNotEmpty() && !validPrivateIpv4) {
                                        Text(
                                            if (isArabic) "يرجى إدخال عنوان IPv4 محلي صالح (مثل 192.168.1.5)"
                                            else "Enter a valid private LAN IPv4 address (e.g. 192.168.1.5)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                    OutlinedTextField(
                                        value = updateEndpointPort,
                                        onValueChange = { updateEndpointPort = it.filter(Char::isDigit).take(5) },
                                        label = { Text(if (isArabic) "المنفذ (1-65535)" else "Port (1-65535)") },
                                        isError = updateEndpointPort.isNotEmpty() && parsedPort == null,
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        val port = parsedPort
                                        if (validPrivateIpv4 && port != null) {
                                            updateEndpointDialogOpen = false
                                            onUpdateMasterEndpoint(trimmedHost, port)
                                        }
                                    },
                                    enabled = validPrivateIpv4 && parsedPort != null,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) {
                                    Text(if (isArabic) "إعادة الاتصال" else "Reconnect")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { updateEndpointDialogOpen = false }, modifier = Modifier.touchTarget()) {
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
