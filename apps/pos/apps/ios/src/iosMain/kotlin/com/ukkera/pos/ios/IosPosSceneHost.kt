package com.ukkera.pos.ios

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.IosAppHost
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.peripherals.createIosPeripheralHardwareGateway
import com.ukkera.pos.app.gateway.setup.IosForegroundHostingState
import com.ukkera.pos.app.peripherals.UnavailableLocalPeripheralHardware
import com.ukkera.pos.app.gateway.setup.IosLocalSetupNativeServices
import com.ukkera.pos.app.gateway.setup.IosPairedClientInstallation
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.setup.LocalEntryScreen
import com.ukkera.pos.app.setup.LocalMasterOperatingNotice
import com.ukkera.pos.app.setup.LocalSetupConnectionPhase
import com.ukkera.pos.app.setup.LocalSetupConnectionScreen
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupLanRole
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import kotlin.concurrent.AtomicInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import platform.Foundation.NSBundle
import platform.Foundation.NSLocale
import platform.Foundation.NSThread
import platform.Foundation.preferredLanguages
import platform.UIKit.UIViewController

/**
 * Shipped iPhone/iPad scene host wiring the real local setup/Master stack and paired Client
 * publication into the Compose UI scene (E3-032 / E3-033 / E3-034, #436, #447).
 *
 * - Replaces the unconfigured zero-arg [IosAppHost] placeholder in `UkkeraPosApp.swift`.
 * - Never fabricates a company, branch, employee, Team ID, or Master authority on launch.
 * - On an unsigned build (such as the unsigned simulator smoke build), production active-app
 *   identity is absent and setup stays honestly unavailable (`LocalSetupConnectionPhase.UNAVAILABLE`)
 *   while `LocalEntryScreen` renders without crashing.
 * - On a code-signed iPhone/iPad (or via explicit [forSimulatorFixture] qualification), wires the
 *   real [IosLocalSetupNativeServices] + [LocalSetupCoordinator] (existing-only reopen on start),
 *   exposes actual foreground hosting state for SwiftUI (`UIApplication.shared.isIdleTimerDisabled`),
 *   locks private presentation on backgrounding, and requires confirmed retirement on close.
 * - Supports Client-only operation via [attachPairedClient] without ever acquiring Master Room custody.
 */
public class IosPosSceneHost private constructor(
    public val localClient: LocalClientPublication,
    public val setupServices: IosLocalSetupNativeServices?,
    public val setupCoordinator: LocalSetupCoordinator?,
    private val appHost: IosAppHost,
) {
    private enum class SceneRoute { CHOICE, SETUP, EMPLOYEE }

    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var hostingObserverJob: Job? = null
    private val hostingStateFlow = MutableStateFlow(IosForegroundHostingState.INACTIVE)
    public val hostingState: StateFlow<IosForegroundHostingState> = hostingStateFlow.asStateFlow()

    public val isHostingForeground: Boolean
        get() = hostingStateFlow.value == IosForegroundHostingState.HOSTING_FOREGROUND

    public val hostingStateName: String
        get() = hostingStateFlow.value.name

    /** Swift-friendly observer invoked whenever foreground Master hosting state changes (name of [IosForegroundHostingState]). */
    public var onHostingStateChanged: ((String) -> Unit)? = null

    private var pairedClient: IosPairedClientInstallation? = null
    private val qrScanner = IosPairingQrScanner()
    private var sceneForeground: Boolean = false
    private val closeState = AtomicInt(0) // 0 = open, 1 = closing/closed
    private val isClosedOrClosing: Boolean
        get() = closeState.value != 0

    private var route by mutableStateOf(SceneRoute.CHOICE)
    private var language by mutableStateOf(defaultDeviceLanguage())
    private var employeePolicyTarget by mutableStateOf<LocalSetupEmployeePolicyTarget?>(null)

    public val runtime: UkkeraRuntime
        get() = appHost.sharedRuntime

    /**
     * Production iPhone/iPad scene constructor used by `UkkeraPosApp.swift`.
     * Resolves expected bundle + signed AppIdentifierPrefix from `NSBundle.mainBundle`;
     * fails closed to unavailable setup when unsigned or outside a signed iOS bundle.
     */
    public constructor() : this(createProductionWiring())

    private constructor(wiring: Wiring) : this(
        localClient = wiring.localClient,
        setupServices = wiring.setupServices,
        setupCoordinator = wiring.setupCoordinator,
        appHost = wiring.appHost,
    )

    init {
        startHostingObserver()
        // Existing-only startup reopen for live Master when configured; never creates new custody.
        setupCoordinator?.reopenRetainedMaster()
    }

    /** Creates the Compose UIViewController bound to this scene host and real local routes. */
    public fun makeViewController(): UIViewController {
        check(NSThread.isMainThread && !isClosedOrClosing) { "IosPosSceneHost must create view controller on Main while open" }
        sceneForeground = true
        setupServices?.setSceneForeground(true)
        refreshHostingProjection()
        return appHost.makeViewController { activeRuntime ->
            val localRole by localClient.role.collectAsState(initial = null)
            val coordinator = setupCoordinator
            val setupView = coordinator?.state?.collectAsState()?.value
            val lan = setupView?.lan
            val hosting = hostingState.collectAsState().value == IosForegroundHostingState.HOSTING_FOREGROUND ||
                localRole == LocalClientRole.MASTER ||
                (lan?.role == LocalSetupLanRole.HOST && lan.status == LocalSetupLanStatus.LISTENING)
            when (route) {
                SceneRoute.CHOICE -> LocalEntryScreen(
                    language = language,
                    onLanguageChange = ::updateLanguage,
                    onSetup = { choose(SceneRoute.SETUP) },
                    onEmployee = { choose(SceneRoute.EMPLOYEE) },
                )
                SceneRoute.SETUP -> {
                    if (coordinator == null) {
                        LocalSetupConnectionScreen(
                            phase = LocalSetupConnectionPhase.UNAVAILABLE,
                            language = language,
                            onLanguageChange = ::updateLanguage,
                            onRetry = null,
                            onBack = { choose(SceneRoute.CHOICE) },
                        )
                    } else {
                        LocalSetupScreen(
                            controller = coordinator,
                            language = language,
                            onLanguageChange = ::updateLanguage,
                            onBack = { choose(SceneRoute.CHOICE) },
                            employeePolicyTarget = employeePolicyTarget,
                            onEmployeePolicyTargetCleared = { employeePolicyTarget = null },
                            onScanPairingQr = { onScanned ->
                                if (sceneForeground && !isClosedOrClosing) {
                                    qrScanner.startScan(language, onScanned)
                                }
                            },
                        )
                    }
                }
                SceneRoute.EMPLOYEE -> {
                    val activePresentation by activeRuntime.presentation.collectAsState()
                    LaunchedEffect(activePresentation.language) {
                        if (activePresentation.language != language) {
                            updateLanguage(activePresentation.language)
                        }
                    }
                    UkkeraApp(
                        runtime = activeRuntime,
                        onExitRequest = { choose(SceneRoute.CHOICE) },
                        onLocalSetupRequest = { choose(SceneRoute.SETUP) },
                        onEmployeePolicyRequest = if (localRole == LocalClientRole.MASTER && coordinator != null) ({ target ->
                            choose(SceneRoute.SETUP)
                            employeePolicyTarget = target
                        }) else null,
                    )
                }
            }
            LocalMasterOperatingNotice(hosting, language, iosForegroundOnly = true)
        }.also { controller ->
            qrScanner.bind(controller)
        }
    }

    /** Scene returned to foreground; rebinds file adapters and updates hosting visibility without auto-unlocking sessions. */
    public fun resumeForForeground() {
        check(NSThread.isMainThread) { "resumeForForeground must run on Main" }
        if (isClosedOrClosing) return
        sceneForeground = true
        setupServices?.setSceneForeground(true)
        appHost.resumeForForeground()
        refreshHostingProjection()
    }

    /**
     * Scene left foreground; locks private presentation, hides setup reviews, withdraws file
     * bindings, and marks foreground hosting paused (never a claimed Master logout or journal wipe).
     */
    public fun lockForBackground() {
        check(NSThread.isMainThread) { "lockForBackground must run on Main" }
        if (isClosedOrClosing) return
        employeePolicyTarget = null
        sceneForeground = false
        qrScanner.dismiss()
        setupServices?.setSceneForeground(false)
        setupCoordinator?.lockPresentation()
        appHost.lockForBackground()
        refreshHostingProjection()
    }

    public fun releaseViewController(retiring: UIViewController) {
        check(NSThread.isMainThread) { "releaseViewController must run on Main" }
        sceneForeground = false
        qrScanner.unbind(retiring)
        setupServices?.setSceneForeground(false)
        setupCoordinator?.lockPresentation()
        appHost.releaseViewController(retiring)
        refreshHostingProjection()
    }

    /**
     * Attaches a Client-only [IosPairedClientInstallation] to this scene (E3-033 / #436).
     * Refuses attachment if this scene is currently hosting a Master role.
     */
    public fun attachPairedClient(client: IosPairedClientInstallation) {
        check(!isClosedOrClosing) { "IosPosSceneHost is closed" }
        val currentRole = localClient.currentRole
        check(currentRole != LocalClientRole.MASTER) {
            "Cannot attach Client-only installation while Master role is active"
        }
        check(client.localClient === localClient) {
            "Paired Client installation must publish into this scene's LocalClientPublication"
        }
        pairedClient = client
        setupServices?.setPairedClientArchivePruner(client.asClientArchivePruner())
        refreshHostingProjection()
    }

    /** Confirmed async close of paired Client, setup coordinator / Master Room, and UI host. */
    public suspend fun closeConfirmed() = withContext(NonCancellable) {
        if (!closeState.compareAndSet(0, 1)) return@withContext
        sceneForeground = false
        setupServices?.setSceneForeground(false)
        hostingObserverJob?.cancel()
        hostingObserverJob = null
        val clientToClose = pairedClient
        pairedClient = null
        setupServices?.setPairedClientArchivePruner(null)
        var firstError: Throwable? = null
        fun record(t: Throwable) {
            val existing = firstError
            if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
        }
        try { clientToClose?.close() } catch (t: Throwable) { record(t) }
        try { setupCoordinator?.requestRetirement()?.await() } catch (t: Throwable) { record(t) }
        val closeUiOnMain: () -> Unit = {
            runCatching { qrScanner.close() }
            try { appHost.close() } catch (t: Throwable) { record(t) }
            hostingStateFlow.value = IosForegroundHostingState.INACTIVE
            onHostingStateChanged?.invoke(IosForegroundHostingState.INACTIVE.name)
            observerScope.cancel()
        }
        if (NSThread.isMainThread) {
            closeUiOnMain()
        } else {
            withContext(Dispatchers.Main.immediate) { closeUiOnMain() }
        }
        firstError?.let { throw it }
    }

    /**
     * Non-blocking teardown entry point for Swift `deinit` / scene disposal: never blocks UIKit
     * Main Thread with `runBlocking` (avoiding Main-thread deadlocks and iOS watchdog kills),
     * while keeping Main-confined [IosAppHost] / [UkkeraRuntime] teardown strictly on Main.
     */
    public fun closeAsync() {
        if (!closeState.compareAndSet(0, 1)) return
        sceneForeground = false
        setupServices?.setSceneForeground(false)
        hostingObserverJob?.cancel()
        hostingObserverJob = null
        val clientToClose = pairedClient
        pairedClient = null
        setupServices?.setPairedClientArchivePruner(null)
        val coordinator = setupCoordinator
        if (NSThread.isMainThread) {
            runCatching { qrScanner.close() }
            runCatching { appHost.close() }
            hostingStateFlow.value = IosForegroundHostingState.INACTIVE
            onHostingStateChanged?.invoke(IosForegroundHostingState.INACTIVE.name)
            observerScope.cancel()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { clientToClose?.close() }
                runCatching { coordinator?.requestRetirement()?.await() }
            }
        } else {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { clientToClose?.close() }
                runCatching { coordinator?.requestRetirement()?.await() }
                withContext(Dispatchers.Main.immediate) {
                    runCatching { qrScanner.close() }
                    runCatching { appHost.close() }
                    hostingStateFlow.value = IosForegroundHostingState.INACTIVE
                    onHostingStateChanged?.invoke(IosForegroundHostingState.INACTIVE.name)
                    observerScope.cancel()
                }
            }
        }
    }

    /** Teardown entry point; avoids blocking Main Thread if invoked from UIKit Main. */
    public fun close() {
        if (NSThread.isMainThread) {
            closeAsync()
        } else {
            runBlocking { closeConfirmed() }
        }
    }

    private fun startHostingObserver() {
        val svc = setupServices ?: return
        hostingObserverJob = observerScope.launch {
            combine(svc.hostingState, localClient.role) { state, _ -> state }.collect { state ->
                if (hostingStateFlow.value != state) {
                    hostingStateFlow.value = state
                    onHostingStateChanged?.invoke(state.name)
                }
            }
        }
    }

    private fun refreshHostingProjection() {
        setupServices?.refreshHostingState()
        val next = setupServices?.hostingState?.value ?: IosForegroundHostingState.INACTIVE
        if (hostingStateFlow.value != next) {
            hostingStateFlow.value = next
            onHostingStateChanged?.invoke(next.name)
        }
    }

    private fun updateLanguage(next: AppLanguage) {
        language = next
        runtime.changeLanguage(next)
    }

    private fun choose(next: SceneRoute) {
        qrScanner.dismiss()
        employeePolicyTarget = null
        if (route == SceneRoute.SETUP && next != SceneRoute.SETUP) {
            setupCoordinator?.lockPresentation()
        }
        if (route == SceneRoute.EMPLOYEE && next != SceneRoute.EMPLOYEE) {
            val runtimeLanguage = runtime.presentation.value.language
            if (runtimeLanguage != language) updateLanguage(runtimeLanguage)
            runtime.lock(runtime.navigator.token())
        }
        if (next == SceneRoute.EMPLOYEE) {
            runtime.changeLanguage(language)
        }
        route = next
    }

    private class Wiring(
        val localClient: LocalClientPublication,
        val setupServices: IosLocalSetupNativeServices?,
        val setupCoordinator: LocalSetupCoordinator?,
        val appHost: IosAppHost,
    )

    public companion object {
        private fun defaultDeviceLanguage(): AppLanguage {
            val preferred = (NSLocale.preferredLanguages.firstOrNull() as? String).orEmpty()
            return if (preferred.startsWith("ar", ignoreCase = true)) AppLanguage.ARABIC else AppLanguage.ENGLISH
        }

        internal fun resolveExpectedProductionTarget(): SelfOwnedIosActiveAppIdentityV2? {
            val bundle = NSBundle.mainBundle
            val bundleId = bundle.bundleIdentifier?.trim().orEmpty()
            val rawPrefix = (bundle.objectForInfoDictionaryKey("UkkeraAppIdentifierPrefix") as? String)
                ?.trim()
                ?.trimEnd('.')
                .orEmpty()
            if (bundleId.isEmpty() || rawPrefix.isEmpty()) return null
            val appIdGroup = "$rawPrefix.$bundleId"
            return try {
                SelfOwnedIosActiveAppIdentityV2(bundleId, appIdGroup)
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun createProductionWiring(): Wiring {
            val localClient = LocalClientPublication()
            val appHost = IosAppHost(
                AppDependencies(
                    branchGateway = localClient,
                    platform = PlatformCapabilities(PlatformFamily.IOS),
                    peripherals = createIosPeripheralHardwareGateway(),
                ),
            )
            val expectedTarget = resolveExpectedProductionTarget()
            val services = expectedTarget?.let { target ->
                IosLocalSetupNativeServices.production(
                    composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.LIVE, null),
                    expectedTarget = target,
                    localClient = localClient,
                )
            }
            val coordinator = services?.createCoordinator()
            return Wiring(localClient, services, coordinator, appHost)
        }

        /**
         * Simulator-fixture scene host wiring the exact same [IosPosSceneHost] state machine to a
         * synthetic Master container or Client-only mode (E3-032 / E3-033 / E3-034, #436, #447).
         */
        public fun forSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String?,
            pauseBeforeExplicitAck: Boolean = false,
            localClient: LocalClientPublication = LocalClientPublication(),
        ): IosPosSceneHost {
            val appHost = IosAppHost(
                AppDependencies(
                    branchGateway = localClient,
                    platform = PlatformCapabilities(PlatformFamily.IOS),
                    peripherals = if (composition.mode == LocalSetupCompositionMode.LIVE) {
                        createIosPeripheralHardwareGateway()
                    } else {
                        UnavailableLocalPeripheralHardware
                    },
                ),
            )
            val services = containerBase?.let { base ->
                IosLocalSetupNativeServices.forSimulatorFixture(
                    composition = composition,
                    expectedTarget = expectedTarget,
                    containerBase = base,
                    pauseBeforeExplicitAck = pauseBeforeExplicitAck,
                    localClient = localClient,
                )
            }
            val coordinator = services?.createCoordinator()
            return IosPosSceneHost(localClient, services, coordinator, appHost)
        }
    }
}
