package com.ukkera.pos.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.sun.jna.Platform
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.DesktopAppHost
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.gateway.setup.ipc.DesktopRemoteSetupController
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcConnection
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupUnixIpc
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.UnavailableLocalPeripheralHardware
import com.ukkera.pos.app.setup.LocalSetupConnectionPhase
import com.ukkera.pos.app.setup.LocalSetupConnectionScreen
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.SurfaceWhite
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posLocalText
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.app.ui.posText
import org.jetbrains.compose.resources.StringResource

/**
 * Master console from the UI process: setup and existing employee administration screens over
 * the service-owned coordinator and exact native employee session.
 * Nothing here holds Master authority; an unreachable or unverified service stays UNAVAILABLE.
 */
@Composable
internal fun DesktopMasterConsole(
    composition: DesktopClientComposition?,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    window: java.awt.Window,
    slot: LocalTrainingCompositionSlot?,
    livePeripherals: LocalPeripheralHardwareGateway,
    onRuntime: (UkkeraRuntime?) -> Unit,
    onOpenCounterCheckout: () -> Unit,
    onBack: () -> Unit,
) {
    if (slot != null) {
        // Instant 100% locally simulated Training Mode — bypasses Desktop IPC & real Master boot.
        DesktopStandaloneDemoWorkspace(
            key = slot,
            language = language,
            onLanguageChange = onLanguageChange,
            window = window,
            onRuntime = onRuntime,
            onExitRequest = onBack,
        )
        return
    }
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var controller by remember { mutableStateOf<DesktopRemoteSetupController?>(null) }
    var unavailable by remember { mutableStateOf(false) }
    var disconnectedMidSession by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf<com.ukkera.pos.app.setup.LocalMasterStartupDiagnostics?>(null) }
    var serviceAgentMessage by remember { mutableStateOf<com.ukkera.pos.app.LocalText?>(null) }
    var fixJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var employee by remember { mutableStateOf(false) }
    var pairThisPc by remember(controller) { mutableStateOf(false) }
    var preferredAdminArea by remember { mutableStateOf<AppArea?>(null) }
    var policyTarget by remember(controller) { mutableStateOf<LocalSetupEmployeePolicyTarget?>(null) }
    LaunchedEffect(attempt, slot) {
        fixJob?.cancel()
        fixJob = null
        employee = false
        pairThisPc = false
        preferredAdminArea = null
        unavailable = false
        disconnectedMidSession = false
        diagnostics = null
        controller?.close()
        controller = null
        controller = if (composition == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val profile = slot?.let(::LocalTrainingSdkProfileV1) ?: LocalMasterSdkProfileV1
                    DesktopRemoteSetupController.connectMaster(openMasterConsole(slot), composition.pairingDocuments, scope, profile)
                }.onFailure { failure ->
                    if (failure is kotlinx.coroutines.CancellationException) throw failure
                    if (isExpectedMasterServiceNotRunning(failure)) {
                        PosDiag.info(
                            component = "desktop.master_console",
                            event = "connect_service_not_running",
                            fields = mapOf(
                                "slot" to (slot?.name ?: "LIVE"),
                                "reason" to (failure::class.simpleName ?: "IOException"),
                            ),
                        )
                    } else {
                        PosDiag.warn(
                            component = "desktop.master_console",
                            event = "connect_failed",
                            fields = mapOf("slot" to (slot?.name ?: "LIVE")),
                            error = failure,
                        )
                    }
                }.getOrNull()
            }
        }
        unavailable = controller == null
        if (unavailable && slot == null) {
            diagnostics = withContext(Dispatchers.IO) {
                runCatching { DesktopMasterDiagnostics.probe() }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    .getOrNull()
            }
        }
    }
    DisposableEffect(Unit) { onDispose { controller?.close() } }
    val current = controller
    if (current == null) {
        if (unavailable && slot != null && !disconnectedMidSession) {
            // Desktop client-only PC without a local Master service: launch the standalone
            // in-memory TrainingWorkspace instead of stranding Demo Mode on UNAVAILABLE.
            // Never swap to an in-memory demo on mid-session disconnect of an active training Master.
            DesktopStandaloneDemoWorkspace(
                key = slot,
                language = language,
                onLanguageChange = onLanguageChange,
                window = window,
                onRuntime = onRuntime,
                onExitRequest = onBack,
            )
            return
        }
        CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
            PosTheme {
                Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                    Column(Modifier.fillMaxSize()) {
                        androidx.compose.runtime.SideEffect { com.ukkera.pos.app.ui.installPosNoticeTelemetry() }
                        serviceAgentMessage?.let { status ->
                            Surface(color = SurfaceWhite) {
                                Text(
                                    text = if (language == AppLanguage.ARABIC) status.arabic else status.english,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            LocalSetupConnectionScreen(
                                phase = if (unavailable) LocalSetupConnectionPhase.UNAVAILABLE else LocalSetupConnectionPhase.CONNECTING,
                                language = language,
                                onLanguageChange = onLanguageChange,
                                onRetry = { attempt++ },
                                onBack = onBack,
                                diagnostics = diagnostics,
                                onRunAutoFix = if (diagnostics != null) ({
                                    val currentDiag = diagnostics
                                    if (currentDiag != null && !currentDiag.fixInProgress && fixJob?.isActive != true) {
                                        diagnostics = currentDiag.copy(fixInProgress = true, lastFixMessage = null)
                                        fixJob = scope.launch {
                                            val fixFailure = withContext(Dispatchers.IO) {
                                                DesktopMasterDiagnostics.runAutoFix().exceptionOrNull()
                                            }
                                            if (fixFailure is kotlinx.coroutines.CancellationException) throw fixFailure
                                            if (fixFailure != null) {
                                                PosDiag.warn("desktop.master_console", "auto_fix_failed", error = fixFailure)
                                            }
                                            val fixErr = if (fixFailure != null) {
                                                posResolvedText(
                                                    language,
                                                    Res.string.pos_diag_fix_autostart_failed_en,
                                                    Res.string.pos_diag_fix_autostart_failed_ar,
                                                )
                                            } else null
                                            if (fixErr == null) {
                                                // Give the newly started Master service up to 5s to bind its IPC channel.
                                                repeat(10) {
                                                    delay(500)
                                                    val ready = withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            openMasterConsole(slot).close()
                                                            true
                                                        }.onFailure {
                                                            if (it is kotlinx.coroutines.CancellationException) throw it
                                                        }.getOrDefault(false)
                                                    }
                                                    if (ready) {
                                                        attempt++
                                                        return@launch
                                                    }
                                                }
                                            }
                                            val refreshed = withContext(Dispatchers.IO) {
                                                runCatching { DesktopMasterDiagnostics.probe() }
                                                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                                                    .getOrNull()
                                            }
                                            diagnostics = (refreshed ?: currentDiag).copy(
                                                fixInProgress = false,
                                                lastFixMessage = fixErr,
                                            )
                                            if (fixErr == null) attempt++
                                        }
                                    }
                                }) else null,
                            )
                        }
                    }
                }
            }
        }
    } else {
        val connected by current.connected.collectAsState()
        if (!connected) {
            // Immediately release the disconnected pipe handle and transition into the unified
            // unavailable + diagnostics + 1-click Start/Restart Master Service recovery path so
            // no lingering client handle can block Windows FILE_FLAG_FIRST_PIPE_INSTANCE on restart.
            LaunchedEffect(current) {
                PosDiag.warn(
                    component = "desktop.master_console",
                    event = "live_session_disconnected",
                    fields = mapOf("slot" to (slot?.name ?: "LIVE")),
                )
                current.close()
                // Probe diagnostics BEFORE clearing controller so exiting this branch cannot
                // cancel the probe and leave the Start/Restart recovery action hidden.
                if (slot == null) {
                    diagnostics = withContext(Dispatchers.IO) {
                        runCatching { DesktopMasterDiagnostics.probe() }
                            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                            .getOrNull()
                    }
                }
                disconnectedMidSession = true
                controller = null
                unavailable = true
            }
            LocalSetupConnectionScreen(
                LocalSetupConnectionPhase.UNAVAILABLE,
                language,
                onLanguageChange,
                onRetry = { current.close(); controller = null; attempt++ },
                onBack = onBack,
                diagnostics = diagnostics,
            )
        } else {
            if (employee) {
                val mode = if (slot == null) LocalSetupCompositionMode.LIVE else LocalSetupCompositionMode.TRAINING
                val host = remember(current, mode) {
                    DesktopAppHost(
                        AppDependencies(
                            platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                            branchGateway = current.employeeGateway,
                            centralServicesEnabled = false,
                            compositionMode = mode,
                            peripherals = if (slot == null) livePeripherals else UnavailableLocalPeripheralHardware,
                        ),
                    ).also { it.runtime.changeLanguage(language) }
                }
                DisposableEffect(host, window) {
                    val binding = host.bind(window)
                    onRuntime(host.runtime)
                    onDispose { onRuntime(null); binding.close(); host.close() }
                }
                val hostPresentation by host.runtime.presentation.collectAsState()
                LaunchedEffect(language, host) { host.runtime.changeLanguage(language) }
                LaunchedEffect(hostPresentation.language) {
                    if (hostPresentation.language != language) onLanguageChange(hostPresentation.language)
                }
                UkkeraApp(
                    host.runtime,
                    onExitRequest = { preferredAdminArea = null; employee = false },
                    onLocalSetupRequest = { preferredAdminArea = null; employee = false },
                    onEmployeePolicyRequest = { target ->
                        policyTarget = target
                        preferredAdminArea = null
                        employee = false
                    },
                    preferredInitialArea = preferredAdminArea,
                    onPreferredInitialAreaConsumed = { preferredAdminArea = null },
                    localSetupController = current,
                )
            } else {
                val view by current.state.collectAsState()
                CompositionLocalProvider(LocalAppLanguage provides language, LocalLayoutDirection provides language.direction) {
                    PosTheme {
                        Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                            Column(Modifier.fillMaxSize()) {
                                if (!current.employeeConsoleSupported && view.localClientConnected && !view.locked && view.work == null &&
                                    view.phase == com.ukkera.pos.app.setup.LocalSetupPhase.INSTALLATION_RETAINED
                                ) Surface(color = SurfaceWhite) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                posText(Res.string.pos_platform_restart_the_master_service_after_upd_en, Res.string.pos_platform_restart_the_master_service_after_upd_ar),
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                            val serviceAgentOps = when {
                                                Platform.isMac() -> DesktopServiceAgentSpec(
                                                    diagPrefix = "mac_service",
                                                    installLabelEn = Res.string.pos_platform_install_master_service_en,
                                                    installLabelAr = Res.string.pos_platform_install_master_service_ar,
                                                    uninstallLabelEn = Res.string.pos_platform_remove_master_service_en,
                                                    uninstallLabelAr = Res.string.pos_platform_remove_master_service_ar,
                                                    installFailedEn = Res.string.pos_diag_fix_autostart_failed_en,
                                                    installFailedAr = Res.string.pos_diag_fix_autostart_failed_ar,
                                                    uninstallFailedEn = Res.string.pos_diag_fix_autostart_uninstall_failed_en,
                                                    uninstallFailedAr = Res.string.pos_diag_fix_autostart_uninstall_failed_ar,
                                                    isInstalled = DesktopMacServiceAgent::isInstalled,
                                                    install = DesktopMacServiceAgent::install,
                                                    uninstall = DesktopMacServiceAgent::uninstall,
                                                )
                                                Platform.isLinux() -> DesktopServiceAgentSpec(
                                                    diagPrefix = "linux_service",
                                                    installLabelEn = Res.string.pos_platform_install_start_master_service_en,
                                                    installLabelAr = Res.string.pos_platform_install_start_master_service_ar,
                                                    uninstallLabelEn = Res.string.pos_platform_stop_remove_master_service_en,
                                                    uninstallLabelAr = Res.string.pos_platform_stop_remove_master_service_ar,
                                                    installFailedEn = Res.string.pos_diag_fix_autostart_failed_en,
                                                    installFailedAr = Res.string.pos_diag_fix_autostart_failed_ar,
                                                    uninstallFailedEn = Res.string.pos_diag_fix_autostart_uninstall_failed_en,
                                                    uninstallFailedAr = Res.string.pos_diag_fix_autostart_uninstall_failed_ar,
                                                    isInstalled = DesktopLinuxServiceAgent::isInstalled,
                                                    install = DesktopLinuxServiceAgent::install,
                                                    uninstall = DesktopLinuxServiceAgent::uninstall,
                                                )
                                                else -> null
                                            }
                                            if (serviceAgentOps != null) DesktopServiceAgentActions(
                                                spec = serviceAgentOps,
                                                language = language,
                                                actionScope = scope,
                                                statusMessage = serviceAgentMessage,
                                                onStatusMessage = { serviceAgentMessage = it },
                                                onBeforeChange = {
                                                    serviceAgentMessage = null
                                                    current.close(); controller = null; employee = false
                                                },
                                            ) { attempt++ }
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    }
                                }
                                Row(Modifier.weight(1f).fillMaxWidth()) {
                                    val localClientRole = composition?.localClient?.role?.collectAsState(initial = null)?.value
                                    val openCounterRegister: (() -> Unit)? = when {
                                        slot != null -> if (current.employeeConsoleSupported) ({
                                            preferredAdminArea = null
                                            employee = true
                                        }) else null
                                        localClientRole != null -> ({ pairThisPc = false; onOpenCounterCheckout() })
                                        else -> null
                                    }
                                    Box(Modifier.weight(1f).fillMaxHeight()) {
                                        LocalSetupScreen(
                                            current,
                                            language,
                                            onLanguageChange,
                                            onBack = { if (pairThisPc) pairThisPc = false else onBack() },
                                            masterOnlyMode = true,
                                            employeePolicyTarget = policyTarget,
                                            onEmployeePolicyTargetCleared = { policyTarget = null },
                                            onOpenRegister = openCounterRegister,
                                            onOpenMasterAdmin = if (current.employeeConsoleSupported && !pairThisPc) ({
                                                preferredAdminArea = null
                                                employee = true
                                            }) else null,
                                            onPairCounterRegister = if (slot == null && composition != null && localClientRole == null && !pairThisPc) ({
                                                pairThisPc = true
                                            }) else null,
                                            onOpenPeoplePermissions = if (current.employeeConsoleSupported && !pairThisPc) ({
                                                preferredAdminArea = AppArea.PEOPLE
                                                employee = true
                                            }) else null,
                                            compositionMode = if (slot == null) LocalSetupCompositionMode.LIVE else LocalSetupCompositionMode.TRAINING,
                                            autoStartMasterPairing = pairThisPc && slot == null,
                                        )
                                    }
                                    if (pairThisPc && slot == null && composition != null) {
                                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        Box(Modifier.weight(1f).fillMaxHeight()) {
                                            val clientSetupController = remember(composition) { composition.setup() }
                                            LocalSetupScreen(
                                                clientSetupController,
                                                language,
                                                onLanguageChange,
                                                onBack = { pairThisPc = false },
                                                clientOnlyMode = true,
                                                onOpenRegister = {
                                                    pairThisPc = false
                                                    onOpenCounterCheckout()
                                                },
                                                compositionMode = LocalSetupCompositionMode.LIVE,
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
    }
}

@Composable
internal fun DesktopStandaloneDemoWorkspace(
    key: Any?,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    window: java.awt.Window,
    onRuntime: (UkkeraRuntime?) -> Unit,
    onExitRequest: () -> Unit,
) {
    val host = remember(key) {
        TrainingWorkspace.setDisplayLanguage(language)
        DesktopAppHost(
            AppDependencies(
                platform = PlatformCapabilities(PlatformFamily.DESKTOP),
                centralServicesEnabled = false,
                compositionMode = LocalSetupCompositionMode.TRAINING,
                peripherals = UnavailableLocalPeripheralHardware,
            ),
        ).also {
            it.runtime.changeLanguage(language)
            it.runtime.openTraining(company = false, token = it.runtime.navigator.token())
        }
    }
    DisposableEffect(host, window) {
        val binding = host.bind(window)
        onRuntime(host.runtime)
        onDispose { onRuntime(null); binding.close(); host.close() }
    }
    val hostPresentation by host.runtime.presentation.collectAsState()
    val hostNav by host.runtime.navigator.state.collectAsState()
    LaunchedEffect(language, host) { host.runtime.changeLanguage(language) }
    LaunchedEffect(hostPresentation.language) {
        if (hostPresentation.language != language) onLanguageChange(hostPresentation.language)
    }
    LaunchedEffect(hostNav.root, hostNav.rootGeneration) {
        if (hostNav.root == com.ukkera.pos.app.navigation.SecurityRoot.BOOTSTRAP) {
            onExitRequest()
        }
    }
    UkkeraApp(
        host.runtime,
        onExitRequest = onExitRequest,
    )
}

private class DesktopServiceAgentSpec(
    val diagPrefix: String,
    val installLabelEn: StringResource,
    val installLabelAr: StringResource,
    val uninstallLabelEn: StringResource,
    val uninstallLabelAr: StringResource,
    val installFailedEn: StringResource,
    val installFailedAr: StringResource,
    val uninstallFailedEn: StringResource,
    val uninstallFailedAr: StringResource,
    val isInstalled: () -> Boolean,
    val install: () -> Result<Unit>,
    val uninstall: () -> Result<Unit>,
)

/** Shared POSIX (macOS LaunchAgent / Linux systemd/background) Master service action row. */
@Composable
private fun DesktopServiceAgentActions(
    spec: DesktopServiceAgentSpec,
    language: AppLanguage,
    actionScope: kotlinx.coroutines.CoroutineScope,
    statusMessage: com.ukkera.pos.app.LocalText?,
    onStatusMessage: (com.ukkera.pos.app.LocalText?) -> Unit,
    onBeforeChange: () -> Unit = {},
    onChanged: () -> Unit,
) {
    val arabic = language == AppLanguage.ARABIC
    var installed by remember(spec.diagPrefix) { mutableStateOf<Boolean?>(null) }
    var busy by remember(spec.diagPrefix) { mutableStateOf(true) }
    LaunchedEffect(spec.diagPrefix) {
        installed = withContext(Dispatchers.IO) { spec.isInstalled() }
        busy = false
    }
    fun runServiceAction(
        actionName: String,
        failedEn: StringResource,
        failedAr: StringResource,
        operation: () -> Result<Unit>,
    ) {
        if (busy) return
        busy = true
        // Launch on parent actionScope so disposing this composable inside onBeforeChange()
        // never cancels the install/uninstall coroutine mid-flight.
        actionScope.launch {
            onBeforeChange()
            val outcome = withContext(Dispatchers.IO) {
                val error = operation().exceptionOrNull()
                if (error is kotlinx.coroutines.CancellationException) throw error
                error to spec.isInstalled()
            }
            val failure = outcome.first
            if (failure != null) {
                PosDiag.warn("desktop.master_console", "${spec.diagPrefix}_${actionName}_failed", error = failure)
                onStatusMessage(
                    posLocalText(
                        failedEn,
                        failedAr,
                    ),
                )
            } else {
                onStatusMessage(null)
            }
            installed = outcome.second
            busy = false
            onChanged()
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (installed != true) {
            Button(
                enabled = !busy && installed != null,
                shape = RoundedCornerShape(10.dp),
                onClick = { runServiceAction("install", spec.installFailedEn, spec.installFailedAr, spec.install) },
            ) { Text(posText(spec.installLabelEn, spec.installLabelAr)) }
        } else {
            OutlinedButton(
                enabled = !busy,
                shape = RoundedCornerShape(10.dp),
                onClick = { runServiceAction("uninstall", spec.uninstallFailedEn, spec.uninstallFailedAr, spec.uninstall) },
            ) { Text(posText(spec.uninstallLabelEn, spec.uninstallLabelAr)) }
        }
        statusMessage?.let {
            Text(if (arabic) it.arabic else it.english, style = MaterialTheme.typography.bodySmall)
        }
    }
}

internal fun isExpectedMasterServiceNotRunning(failure: Throwable): Boolean {
    var cursor: Throwable? = failure
    var depth = 0
    while (cursor != null && depth < 4) {
        if (cursor is java.nio.file.NoSuchFileException || cursor is java.net.ConnectException) {
            return true
        }
        cursor = cursor.cause
        depth++
    }
    return false
}

private fun openMasterConsole(slot: LocalTrainingCompositionSlot?): DesktopSetupIpcConnection = when {
    Platform.isWindows() -> DesktopSetupWindowsPipe.connect(DesktopWindowsPackageIdentity.current().target().packageFamilyName, slot)
    Platform.isMac() -> DesktopSetupUnixIpc.connect(DesktopMasterServiceHost.macConsoleDirectory(slot))
    Platform.isLinux() -> DesktopSetupUnixIpc.connect(DesktopMasterServiceHost.linuxConsoleDirectory(slot))
    else -> error("No desktop Master service on this platform")
}
