package com.ukkera.pos.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.DesktopAppHost
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.gateway.peripherals.DesktopPeripheralStationConfigStore
import com.ukkera.pos.app.gateway.peripherals.createDesktopPeripheralHardwareGateway
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.setup.LocalEntryScreen
import com.ukkera.pos.app.setup.LocalSetupConnectionPhase
import com.ukkera.pos.app.setup.LocalSetupConnectionScreen
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.setup.defaultAppLanguageForTag
import com.ukkera.pos.app.setup.toLanConnectionBannerState
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BrandTeal
import com.ukkera.pos.app.ui.CanvasBg
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosIcon
import com.ukkera.pos.app.ui.PosTheme
import com.ukkera.pos.app.ui.PrimaryEmerald
import com.ukkera.pos.app.ui.SurfaceWhite
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.UkkeraLightTokens
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.app.ui.posText
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Default remains explicitly unconfigured until trusted local composition supplies dependencies. */
fun main(args: Array<String>) {
    // Configure short owner-only AF_UNIX tmpdir before --service or interactive composition opens
    // any NIO Selector/UnixDomainSockets; no-op outside Windows (#857).
    DesktopWindowsUnixSocketTmpDir.configure()
    // Bounded packaging diagnostic; runs before any window, storage or service is opened.
    args.firstOrNull { it.startsWith(DesktopIdentityProbe.ARGUMENT) }?.let {
        kotlin.system.exitProcess(DesktopIdentityProbe.run(java.io.File(it.removePrefix(DesktopIdentityProbe.ARGUMENT))))
    }
    args.firstOrNull { it.startsWith(DesktopIdentityProbe.CLIENT_TARGET_ARGUMENT) }?.let {
        kotlin.system.exitProcess(DesktopIdentityProbe.runClientTarget(
            java.io.File(it.removePrefix(DesktopIdentityProbe.CLIENT_TARGET_ARGUMENT))))
    }
    args.firstOrNull { it.startsWith(DesktopIdentityProbe.CLIENT_JOURNAL_ARGUMENT) }?.let {
        kotlin.system.exitProcess(DesktopIdentityProbe.runClientJournal(
            java.io.File(it.removePrefix(DesktopIdentityProbe.CLIENT_JOURNAL_ARGUMENT))))
    }
    args.singleOrNull()?.takeIf { it.startsWith(DesktopMasterConsoleProbe.USER_ARGUMENT) }?.let {
        kotlin.system.exitProcess(DesktopMasterConsoleProbe.runOrdinaryUser(java.io.File(it.substringAfter('='))))
    }
    args.singleOrNull()?.takeIf { it.startsWith(DesktopMasterConsoleProbe.ARGUMENT) }?.let {
        kotlin.system.exitProcess(DesktopMasterConsoleProbe.run(java.io.File(it.substringAfter('='))))
    }
    // Started by the OS service supervisor (Windows SCM / macOS LaunchAgent / Linux systemd --user); never opens a window.
    if (args.firstOrNull() == DesktopWindowsService.ARGUMENT) {
        PosDiag.configure(role = "desktop-master-service")
        PosDiag.info("desktop.service", "service_process_entry")
        val code = try {
            when {
                com.sun.jna.Platform.isMac() -> {
                    DesktopMacProcessLimits.raiseOpenFileLimitIfNeeded()
                    DesktopMasterServiceHost.runMac()
                }
                com.sun.jna.Platform.isLinux() -> DesktopMasterServiceHost.runLinux()
                else -> DesktopWindowsService.run()
            }
        } catch (failure: Throwable) {
            PosDiag.error("desktop.service", "service_unhandled_crash", error = failure)
            System.err.println("UkkeraPOS --service crashed: ${failure::class.simpleName}: ${failure.message}")
            7
        } finally {
            runCatching { PosDiag.flushBlockingForTest() }
        }
        // Skip exitProcess() when POSIX SIGTERM/SIGINT already invoked the JVM shutdown hook,
        // avoiding a deadlock on java.lang.Shutdown.class monitor.
        if (!DesktopMasterServiceHost.isPosixShutdownInProgress()) {
            kotlin.system.exitProcess(code)
        }
        return
    }
    PosDiag.configure(role = "desktop-ui")
    PosDiag.info("desktop.ui", "app_start")
    val shutdownCoordinator = DesktopShutdownCoordinator()
    Runtime.getRuntime().addShutdownHook(
        Thread({ shutdownCoordinator.onJvmShutdown() }, "ukkera-pos-shutdown"),
    )
    // Raise macOS soft RLIMIT_NOFILE above the 256-FD LaunchServices default before interactive
    // composition opens physical journal directory handles; no-op outside macOS.
    DesktopMacProcessLimits.raiseOpenFileLimitIfNeeded()
    // Open the Desktop Compose window immediately while native composition & peripheral probes run on Dispatchers.IO.
    runUkkeraDesktopShell(
        args = args,
        initialBootstrap = null,
        loadBootstrap = { loadDesktopBootstrap() },
        shutdownCoordinator = shutdownCoordinator,
    )
    // Standalone desktop UI process: exit cleanly once the Compose window loop returns so lingering
    // AWT/Skiko/IPC threads never leave UkkeraPOS.exe stuck in Windows Task Manager. The Master
    // service runs in a separate OS process (--service) and is unaffected.
    // Skip exitProcess(0) when JVM shutdown is already in progress (SIGTERM/SIGINT), because calling
    // System.exit() while a shutdown hook is running blocks indefinitely on Shutdown.class monitor.
    if (!shutdownCoordinator.isJvmShutdownInProgress()) {
        kotlin.system.exitProcess(0)
    }
}

internal data class DesktopBootstrapResult(
    val dependencies: AppDependencies,
    val composition: DesktopClientComposition?,
)

/**
 * Loads native desktop client composition and peripheral hardware adapters off the AWT/UI thread
 * so the desktop window renders its initial frame immediately on cold start.
 */
internal suspend fun loadDesktopBootstrap(
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    observeComposition: () -> DesktopClientComposition? = { DesktopClientComposition.observe() },
    createPeripherals: () -> LocalPeripheralHardwareGateway = {
        createDesktopPeripheralHardwareGateway(
            configStore = DesktopPeripheralStationConfigStore(),
        )
    },
): DesktopBootstrapResult = withContext(dispatcher) {
    val composition = try {
        observeComposition()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        PosDiag.error("desktop.ui", "composition_observe_failed", error = failure)
        null
    }
    try {
        val livePeripherals = try {
            createPeripherals()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("desktop.ui", "peripherals_init_failed", error = failure)
            com.ukkera.pos.app.peripherals.UnavailableLocalPeripheralHardware
        }
        val dependencies = AppDependencies(
            platform = PlatformCapabilities(PlatformFamily.DESKTOP),
            peripherals = livePeripherals,
        )
        DesktopBootstrapResult(
            dependencies = composition?.let { dependencies.copy(branchGateway = it.localClient) } ?: dependencies,
            composition = composition,
        )
    } catch (failure: Throwable) {
        composition?.requestRetirement()
        throw failure
    }
}

private enum class DesktopEntryRoute { CHOICE, SETUP, MASTER, EMPLOYEE, TRAINING }

private class DesktopWindowCallbacks(
    var onCloseRequest: () -> Unit,
    var onExit: () -> Unit,
)

/**
 * Typed launcher for the actual root-composed client. Never opens/stops a master or invents a
 * peer/key/setup identity. Closing this UI must not System.exit a separately supervised cohost.
 */
fun runUkkeraDesktop(dependencies: AppDependencies, args: Array<String> = emptyArray()) = runUkkeraDesktop(dependencies, args, null)

internal fun runUkkeraDesktop(dependencies: AppDependencies, args: Array<String>, composition: DesktopClientComposition?) =
    runUkkeraDesktopShell(
        args = args,
        initialBootstrap = DesktopBootstrapResult(dependencies, composition),
        loadBootstrap = null,
    )

internal fun defaultDesktopLanguage(): AppLanguage =
    defaultAppLanguageForTag(java.util.Locale.getDefault().toLanguageTag())

private fun runUkkeraDesktopShell(
    args: Array<String>,
    initialBootstrap: DesktopBootstrapResult?,
    loadBootstrap: (suspend () -> DesktopBootstrapResult)?,
    shutdownCoordinator: DesktopShutdownCoordinator? = null,
) = try {
    application(exitProcessOnExit = false) {
        val initialLanguage = remember { defaultDesktopLanguage() }
        var bootstrap by remember { mutableStateOf(initialBootstrap) }
        var closingBeforeReady by remember { mutableStateOf(false) }
        val startupExitTriggered = remember { AtomicBoolean(false) }
        val loadScope = rememberCoroutineScope()
        var windowTitle by remember {
            mutableStateOf(
                posResolvedText(
                    initialLanguage,
                    Res.string.pos_setup_ukkera_pos_en,
                    Res.string.pos_setup_ukkera_pos_ar,
                ),
            )
        }
        val startupExit: () -> Unit = {
            if (startupExitTriggered.compareAndSet(false, true)) {
                closingBeforeReady = true
                exitApplication()
            }
        }
        val callbacks = remember {
            DesktopWindowCallbacks(
                onCloseRequest = startupExit,
                onExit = startupExit,
            )
        }
        DisposableEffect(shutdownCoordinator, loadScope) {
            shutdownCoordinator?.onShellReady(startupExit)
            onDispose {
                loadScope.cancel()
            }
        }
        if (bootstrap == null && loadBootstrap != null) {
            LaunchedEffect(loadBootstrap) {
                loadScope.launch {
                    val loaded = try {
                        loadBootstrap()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        PosDiag.error("desktop.ui", "bootstrap_load_failed", error = failure)
                        DesktopBootstrapResult(
                            dependencies = AppDependencies(platform = PlatformCapabilities(PlatformFamily.DESKTOP)),
                            composition = null,
                        )
                    }
                    if (!closingBeforeReady) {
                        bootstrap = loaded
                    } else {
                        loaded.composition?.requestRetirement()
                    }
                }
            }
        }
        val workArea = remember {
            runCatching { java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }.getOrNull()
        }
        val (initialWidthDp, initialHeightDp) = clampedDesktopWindowSize(
            availableWidthDp = workArea?.width,
            availableHeightDp = workArea?.height,
        )
        val escapeGuard = remember { DesktopEscapeRepeatGuard() }
        Window(
            title = windowTitle,
            state = rememberWindowState(
                width = initialWidthDp.dp,
                height = initialHeightDp.dp,
                position = WindowPosition.Aligned(Alignment.Center),
            ),
            onCloseRequest = { callbacks.onCloseRequest() },
            onPreviewKeyEvent = { escapeGuard.consumes(it.key == Key.Escape, it.type == KeyEventType.KeyDown) },
        ) {
            val focused = LocalWindowInfo.current.isWindowFocused
            LaunchedEffect(focused) { if (!focused) escapeGuard.reset() }
            val ready = bootstrap
            if (ready == null) {
                DesktopColdStartLoadingFrame(language = initialLanguage)
            } else {
                DesktopReadyShell(
                    dependencies = ready.dependencies,
                    composition = ready.composition,
                    initialLanguage = initialLanguage,
                    window = window,
                    callbacks = callbacks,
                    onWindowTitleChange = { windowTitle = it },
                    exitApplication = { exitApplication() },
                    shutdownCoordinator = shutdownCoordinator,
                )
            }
            // Explicit bounded local launch check; never enters training or simulates authentication.
            if ("--smoke-exit" in args) LaunchedEffect(Unit) { delay(2500); callbacks.onExit() }
        }
    }
} finally {
    shutdownCoordinator?.markShellExited()
}

@Composable
private fun DesktopColdStartLoadingFrame(language: AppLanguage = defaultDesktopLanguage()) {
    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalLayoutDirection provides language.direction,
    ) {
        PosTheme {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = CanvasBg,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(UkkeraLightTokens.spacing.space6),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.widthIn(min = 320.dp, max = 420.dp),
                        color = SurfaceWhite,
                        shape = RoundedCornerShape(UkkeraLightTokens.radius.xxl),
                        border = BorderStroke(1.dp, Outline),
                        shadowElevation = 1.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(
                                horizontal = UkkeraLightTokens.spacing.space8,
                                vertical = UkkeraLightTokens.spacing.space8,
                            ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(UkkeraLightTokens.spacing.space3),
                        ) {
                            Surface(
                                color = BrandTeal,
                                shape = RoundedCornerShape(UkkeraLightTokens.radius.xl),
                            ) {
                                PosIcon(
                                    glyph = Glyph.BAG,
                                    tint = UkkeraLightTokens.brand.actionOn,
                                    modifier = Modifier.padding(14.dp).size(28.dp),
                                )
                            }
                            Text(
                                text = posText(Res.string.brand_en, Res.string.brand_ar),
                                style = MaterialTheme.typography.headlineSmall,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = posText(Res.string.local_build_en, Res.string.local_build_ar),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Muted,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(UkkeraLightTokens.spacing.space2))
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                                color = PrimaryEmerald,
                            )
                            Text(
                                text = posText(Res.string.loading_local_en, Res.string.loading_local_ar),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopReadyShell(
    dependencies: AppDependencies,
    composition: DesktopClientComposition?,
    initialLanguage: AppLanguage = defaultDesktopLanguage(),
    window: java.awt.Frame,
    callbacks: DesktopWindowCallbacks,
    onWindowTitleChange: (String) -> Unit,
    exitApplication: () -> Unit,
    shutdownCoordinator: DesktopShutdownCoordinator? = null,
) {
    val host = remember(dependencies) {
        DesktopAppHost(dependencies).also { it.runtime.changeLanguage(initialLanguage) }
    }
    val runtime = host.runtime
    val presentation by runtime.presentation.collectAsState()
    val scope = rememberCoroutineScope()
    var route by remember { mutableStateOf(DesktopEntryRoute.CHOICE) }
    var trainingSlot by remember { mutableStateOf<LocalTrainingCompositionSlot?>(null) }
    val closing = remember { AtomicBoolean(false) }
    val hostClosed = remember { AtomicBoolean(false) }
    var masterRuntime by remember { mutableStateOf<com.ukkera.pos.app.UkkeraRuntime?>(null) }
    val choose: (DesktopEntryRoute) -> Unit = { next ->
        if (route == DesktopEntryRoute.EMPLOYEE && next != DesktopEntryRoute.EMPLOYEE) {
            runtime.lock(runtime.navigator.token())
        }
        route = next
    }
    val exit: () -> Unit = {
        if (closing.compareAndSet(false, true)) {
            scope.launch {
                try {
                    withTimeoutOrNull(3_000L) {
                        try {
                            composition?.requestRetirement()?.await()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Best-effort bounded retirement before closing window.
                        }
                    }
                    if (hostClosed.compareAndSet(false, true)) {
                        try { host.close() } catch (_: Exception) { }
                    }
                    exitApplication()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                }
            }
        }
    }
    DisposableEffect(shutdownCoordinator, host, composition) {
        shutdownCoordinator?.onShellReady { exit() }
        onDispose { }
    }
    SideEffect {
        callbacks.onCloseRequest = {
            val activeRuntime = masterRuntime ?: runtime.takeIf { route == DesktopEntryRoute.EMPLOYEE }
            if (activeRuntime != null) {
                activeRuntime.navigate(NavigationAction.CloseHost, activeRuntime.navigator.token(), exit)
            } else {
                exit()
            }
        }
        callbacks.onExit = exit
    }
    LaunchedEffect(composition) { composition?.reopenRetainedClient() }
    DisposableEffect(host, composition) { onDispose {
        composition?.requestRetirement()
        if (hostClosed.compareAndSet(false, true)) {
            host.close()
        }
    } }
    val title = posResolvedText(presentation.language, Res.string.pos_setup_ukkera_pos_en, Res.string.pos_setup_ukkera_pos_ar)
    val trainingTitle = trainingSlot?.takeIf { route == DesktopEntryRoute.MASTER }?.let { slot ->
        val number = slot.ordinal + 1
        posResolvedText(presentation.language, Res.string.pos_platform_training_en, Res.string.pos_platform_training_ar, number)
    }.orEmpty()
    val computedTitle = if (trainingTitle.isNotEmpty()) "$title $trainingTitle" else title
    LaunchedEffect(computedTitle) { onWindowTitleChange(computedTitle) }
    DisposableEffect(window, host, composition) {
        val binding = host.bind(window)
        val documents = composition?.pairingDocuments?.bind(window)
        val livenessListener = object : java.awt.event.WindowAdapter() {
            override fun windowActivated(e: java.awt.event.WindowEvent?) {
                composition?.setup()?.probeLanClientLiveness()
            }
            override fun windowDeiconified(e: java.awt.event.WindowEvent?) {
                composition?.setup()?.probeLanClientLiveness()
            }
        }
        window.addWindowListener(livenessListener)
        onDispose {
            window.removeWindowListener(livenessListener)
            binding.close()
            documents?.close()
        }
    }
    val language = presentation.language
    androidx.compose.runtime.SideEffect { com.ukkera.pos.app.ui.installPosNoticeTelemetry() }
    val changeLanguage: (AppLanguage) -> Unit = { runtime.changeLanguage(it) }
    when (route) {
        DesktopEntryRoute.CHOICE -> LocalEntryScreen(language, changeLanguage,
            onSetup = { route = DesktopEntryRoute.SETUP }, onEmployee = { route = DesktopEntryRoute.EMPLOYEE },
            clientOnlyMode = true,
            onMasterService = composition?.let { { trainingSlot = null; route = DesktopEntryRoute.MASTER } },
            onDemo = {
                trainingSlot = null
                route = DesktopEntryRoute.TRAINING
            })
        DesktopEntryRoute.TRAINING -> DesktopStandaloneDemoWorkspace(
            key = "instant-training-sandbox",
            language = language,
            onLanguageChange = changeLanguage,
            window = window,
            onRuntime = { masterRuntime = it },
            onExitRequest = { route = DesktopEntryRoute.CHOICE },
        )
        DesktopEntryRoute.MASTER -> DesktopMasterConsole(
            composition,
            language,
            changeLanguage,
            window,
            trainingSlot,
            livePeripherals = dependencies.peripherals,
            onRuntime = { masterRuntime = it },
            onOpenCounterCheckout = { choose(DesktopEntryRoute.EMPLOYEE) },
            onBack = { route = DesktopEntryRoute.CHOICE },
        )
        DesktopEntryRoute.SETUP -> if (composition == null) {
            // Unpackaged/unsigned process: no native custody exists, never a demonstration fallback.
            LocalSetupConnectionScreen(LocalSetupConnectionPhase.UNAVAILABLE, language, changeLanguage,
                onRetry = null, onBack = { route = DesktopEntryRoute.CHOICE })
        } else {
            LocalSetupScreen(remember(composition) { composition.setup() }, language, changeLanguage,
                clientOnlyMode = true, onOpenRegister = { choose(DesktopEntryRoute.EMPLOYEE) },
                onBack = { route = DesktopEntryRoute.CHOICE })
        }
        DesktopEntryRoute.EMPLOYEE -> {
            val setupController = remember(composition) { composition?.setup() }
            val desktopLan = setupController?.state?.collectAsState()?.value?.lan
            UkkeraApp(
                runtime,
                onExitRequest = { choose(DesktopEntryRoute.CHOICE) },
                onLocalSetupRequest = { choose(DesktopEntryRoute.SETUP) },
                onMasterServiceRequest = composition?.let { { trainingSlot = null; choose(DesktopEntryRoute.MASTER) } },
                lanConnectionBanner = desktopLan.toLanConnectionBannerState(),
                onRetryLanReconnect = setupController?.let { ctrl -> { ctrl.recoverLanClient() } },
                localSetupController = setupController,
            )
        }
    }
}

/**
 * Clamps the preferred desktop window size to the usable desktop work area so smaller POS displays
 * (e.g. 1024x768, 1366x768, or HiDPI-scaled screens) never place submit buttons behind the OS taskbar or dock.
 */
internal fun clampedDesktopWindowSize(
    preferredWidthDp: Int = 1320,
    preferredHeightDp: Int = 860,
    availableWidthDp: Int?,
    availableHeightDp: Int?,
): Pair<Int, Int> {
    val width = if (availableWidthDp != null && availableWidthDp > 0) {
        minOf(preferredWidthDp, availableWidthDp)
    } else {
        preferredWidthDp
    }
    val height = if (availableHeightDp != null && availableHeightDp > 0) {
        minOf(preferredHeightDp, availableHeightDp)
    } else {
        preferredHeightDp
    }
    return width to height
}
