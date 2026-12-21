package com.ukkera.pos.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ukkera.pos.app.setup.LocalEntryScreen
import com.ukkera.pos.app.setup.LocalSetupConnectionPhase
import com.ukkera.pos.app.setup.LocalSetupConnectionScreen
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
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
import com.ukkera.pos.app.ui.AppLanguage
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posResolvedText

/** Default remains explicitly unconfigured until trusted local composition supplies dependencies. */
fun main(args: Array<String>) {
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
        val code = when {
            com.sun.jna.Platform.isMac() -> {
                DesktopMacProcessLimits.raiseOpenFileLimitIfNeeded()
                DesktopMasterServiceHost.runMac()
            }
            com.sun.jna.Platform.isLinux() -> DesktopMasterServiceHost.runLinux()
            else -> DesktopWindowsService.run()
        }
        kotlin.system.exitProcess(code)
    }
    // Raise macOS soft RLIMIT_NOFILE above the 256-FD LaunchServices default before interactive
    // composition opens physical journal directory handles; no-op outside macOS.
    DesktopMacProcessLimits.raiseOpenFileLimitIfNeeded()
    // Configure short owner-only AF_UNIX tmpdir before interactive composition opens any
    // Selector/UnixDomainSockets (read-only probes and --service mode remain untouched above).
    DesktopWindowsUnixSocketTmpDir.configure()
    val composition = DesktopClientComposition.observe()
    val livePeripherals = createDesktopPeripheralHardwareGateway(
        configStore = DesktopPeripheralStationConfigStore(),
    )
    val dependencies = AppDependencies(
        platform = PlatformCapabilities(PlatformFamily.DESKTOP),
        peripherals = livePeripherals,
    )
    runUkkeraDesktop(composition?.let { dependencies.copy(branchGateway = it.localClient) } ?: dependencies, args, composition)
    // Standalone desktop UI process: exit cleanly once the Compose window loop returns so lingering
    // AWT/Skiko/IPC threads never leave UkkeraPOS.exe stuck in Windows Task Manager. The Master
    // service runs in a separate OS process (--service) and is unaffected.
    kotlin.system.exitProcess(0)
}

private enum class DesktopEntryRoute { CHOICE, SETUP, MASTER, EMPLOYEE }

/**
 * Typed launcher for the actual root-composed client. Never opens/stops a master or invents a
 * peer/key/setup identity. Closing this UI must not System.exit a separately supervised cohost.
 */
fun runUkkeraDesktop(dependencies: AppDependencies, args: Array<String> = emptyArray()) = runUkkeraDesktop(dependencies, args, null)

internal fun runUkkeraDesktop(dependencies: AppDependencies, args: Array<String>, composition: DesktopClientComposition?) =
    application(exitProcessOnExit = false) {
    val host = remember { DesktopAppHost(dependencies) }
    val runtime = host.runtime
    val presentation by runtime.presentation.collectAsState()
    val scope = rememberCoroutineScope()
    var route by remember { mutableStateOf(DesktopEntryRoute.CHOICE) }
    var trainingSlot by remember { mutableStateOf<LocalTrainingCompositionSlot?>(null) }
    var closing by remember { mutableStateOf(false) }
    var hostClosed by remember { mutableStateOf(false) }
    var masterRuntime by remember { mutableStateOf<com.ukkera.pos.app.UkkeraRuntime?>(null) }
    val choose: (DesktopEntryRoute) -> Unit = { next ->
        if (route == DesktopEntryRoute.EMPLOYEE && next != DesktopEntryRoute.EMPLOYEE) {
            runtime.lock(runtime.navigator.token())
        }
        route = next
    }
    val exit: () -> Unit = {
        if (!closing) {
            closing = true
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
                    if (!hostClosed) {
                        hostClosed = true
                        try { host.close() } catch (_: Exception) { }
                    }
                    exitApplication()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } finally { closing = false }
            }
        }
    }
    LaunchedEffect(composition) { composition?.reopenRetainedClient() }
    DisposableEffect(host, composition) { onDispose {
        composition?.requestRetirement()
        if (!hostClosed) {
            hostClosed = true
            host.close()
        }
    } }
    val arabic = presentation.language == AppLanguage.ARABIC
    val title = posResolvedText(presentation.language, Res.string.pos_setup_ukkera_pos_en, Res.string.pos_setup_ukkera_pos_ar)
    val trainingTitle = trainingSlot?.takeIf { route == DesktopEntryRoute.MASTER }?.let { slot ->
        val number = slot.ordinal + 1
        posResolvedText(presentation.language, Res.string.pos_platform_training_en, Res.string.pos_platform_training_ar, number)
    }.orEmpty()
    val workArea = remember {
        runCatching { java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }.getOrNull()
    }
    val (initialWidthDp, initialHeightDp) = clampedDesktopWindowSize(
        availableWidthDp = workArea?.width,
        availableHeightDp = workArea?.height,
    )
    Window(
        title = title + trainingTitle,
        state = rememberWindowState(
            width = initialWidthDp.dp,
            height = initialHeightDp.dp,
            position = WindowPosition.Aligned(Alignment.Center),
        ),
        onCloseRequest = {
            val activeRuntime = masterRuntime ?: runtime.takeIf { route == DesktopEntryRoute.EMPLOYEE }
            if (activeRuntime != null) {
                activeRuntime.navigate(NavigationAction.CloseHost, activeRuntime.navigator.token(), exit)
            } else {
                exit()
            }
        },
    ) {
        DisposableEffect(window, host) {
            val binding = host.bind(window)
            val documents = composition?.pairingDocuments?.bind(window)
            onDispose { binding.close(); documents?.close() }
        }
        val language = presentation.language
        val changeLanguage: (AppLanguage) -> Unit = { runtime.changeLanguage(it) }
        when (route) {
            DesktopEntryRoute.CHOICE -> LocalEntryScreen(language, changeLanguage,
                onSetup = { route = DesktopEntryRoute.SETUP }, onEmployee = { route = DesktopEntryRoute.EMPLOYEE },
                clientOnlyMode = true,
                onMasterService = composition?.let { { trainingSlot = null; route = DesktopEntryRoute.MASTER } },
                onDemo = composition?.let { {
                    trainingSlot = LocalTrainingCompositionSlot.entries.first()
                    route = DesktopEntryRoute.MASTER
                } })
            DesktopEntryRoute.MASTER -> DesktopMasterConsole(
                composition!!,
                language,
                changeLanguage,
                window,
                trainingSlot,
                livePeripherals = dependencies.peripherals,
                onRuntime = { masterRuntime = it },
                onOpenCounterCheckout = { choose(DesktopEntryRoute.EMPLOYEE) },
                onPairCounterRegister = { choose(DesktopEntryRoute.SETUP) },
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
            DesktopEntryRoute.EMPLOYEE -> UkkeraApp(
                runtime,
                onExitRequest = { choose(DesktopEntryRoute.CHOICE) },
                onLocalSetupRequest = { choose(DesktopEntryRoute.SETUP) },
                onMasterServiceRequest = composition?.let { { trainingSlot = null; choose(DesktopEntryRoute.MASTER) } },
            )
        }
        // Explicit bounded local launch check; never enters training or simulates authentication.
        if ("--smoke-exit" in args) LaunchedEffect(Unit) { delay(2500); exit() }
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
