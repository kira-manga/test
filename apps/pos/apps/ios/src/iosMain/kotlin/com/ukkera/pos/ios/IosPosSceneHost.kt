package com.ukkera.pos.ios

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.IosAppHost
import com.ukkera.pos.app.LocalLanConnectionBannerState
import com.ukkera.pos.app.LocalLanConnectionBannerStatus
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.peripherals.IosPeripheralStationConfigStore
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
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanRole
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import kotlin.concurrent.AtomicInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSBundle
import platform.Foundation.NSLocale
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSThread
import platform.Foundation.preferredLanguages
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState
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
    private val appHost: IosAppHost,
    public val trainingLocalClient: LocalClientPublication,
    private val trainingAppHost: IosAppHost,
    private val trainingServicesFactory: ((LocalTrainingCompositionSlot) -> IosLocalSetupNativeServices)?,
) {
    private enum class SceneRoute { CHOICE, SETUP, TRAINING_SETUP, EMPLOYEE, TRAINING_EMPLOYEE }

    private class TrainingOwner(
        val slot: LocalTrainingCompositionSlot,
        val services: IosLocalSetupNativeServices,
        val coordinator: LocalSetupCoordinator,
        val hostingJob: Job,
    )

    private val coordinatorLock = NSRecursiveLock()
    private val setupCoordinatorFlow = MutableStateFlow<LocalSetupCoordinator?>(null)
    public val setupCoordinator: LocalSetupCoordinator?
        get() = setupCoordinatorFlow.value
    private var initialReopenAttempted: Boolean = false
    private var inactiveRetryCompleted: Boolean = false
    private var pendingInactiveRetryCoordinator: LocalSetupCoordinator? = null

    private val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var hostingObserverJob: Job? = null
    private var maintenanceObserverJob: Job? = null
    private val hostingStateFlow = MutableStateFlow(IosForegroundHostingState.INACTIVE)
    public val hostingState: StateFlow<IosForegroundHostingState> = hostingStateFlow.asStateFlow()

    private inline fun <T> withCoordinatorLock(block: () -> T): T {
        coordinatorLock.lock()
        return try {
            block()
        } finally {
            coordinatorLock.unlock()
        }
    }

    public val isHostingForeground: Boolean
        get() = hostingStateFlow.value == IosForegroundHostingState.HOSTING_FOREGROUND

    public val hostingStateName: String
        get() = hostingStateFlow.value.name

    /** Swift-friendly observer invoked whenever foreground Master hosting state changes (name of [IosForegroundHostingState]). */
    public var onHostingStateChanged: ((String) -> Unit)? = null

    private var pairedClient: IosPairedClientInstallation? = null
    private var activeViewController: UIViewController? = null
    @kotlin.concurrent.Volatile
    private var sceneForeground: Boolean = false
    private val closeState = AtomicInt(0) // 0 = open, 1 = closing/closed
    private val isClosedOrClosing: Boolean
        get() = closeState.value != 0

    private var route by mutableStateOf(SceneRoute.CHOICE)
    private var language by mutableStateOf(defaultDeviceLanguage())
    private var employeePolicyTarget by mutableStateOf<LocalSetupEmployeePolicyTarget?>(null)
    private var trainingEmployeePolicyTarget by mutableStateOf<LocalSetupEmployeePolicyTarget?>(null)
    private var preferredLiveArea by mutableStateOf<AppArea?>(null)
    private var preferredTrainingArea by mutableStateOf<AppArea?>(null)
    private var activeTrainingSlot by mutableStateOf<LocalTrainingCompositionSlot?>(null)
    private var activeTrainingOwner by mutableStateOf<TrainingOwner?>(null)
    private var trainingSwitching by mutableStateOf(false)
    private val trainingLock = NSRecursiveLock()
    private val trainingOwners = mutableMapOf<LocalTrainingCompositionSlot, TrainingOwner>()

    private inline fun <T> withTrainingLock(block: () -> T): T {
        trainingLock.lock()
        return try {
            block()
        } finally {
            trainingLock.unlock()
        }
    }

    public val runtime: UkkeraRuntime
        get() = appHost.sharedRuntime

    public val trainingRuntime: UkkeraRuntime
        get() = trainingAppHost.sharedRuntime

    /**
     * Production iPhone/iPad scene constructor used by `UkkeraPosApp.swift`.
     * Resolves expected bundle + signed AppIdentifierPrefix from `NSBundle.mainBundle`;
     * fails closed to unavailable setup when unsigned or outside a signed iOS bundle.
     */
    public constructor() : this(createProductionWiring())

    private constructor(wiring: Wiring) : this(
        localClient = wiring.localClient,
        setupServices = wiring.setupServices,
        appHost = wiring.appHost,
        trainingLocalClient = wiring.trainingLocalClient,
        trainingAppHost = wiring.trainingAppHost,
        trainingServicesFactory = wiring.trainingServicesFactory,
    )

    init {
        PosDiag.configure(role = "ios-app")
        setupServices?.let { services ->
            setupCoordinatorFlow.value = createLiveCoordinator(services)
        }
        PosDiag.info("ios.scene", "scene_host_init", fields = mapOf("hasCoordinator" to (setupCoordinator != null).toString()))
        startHostingObserver()
        startScheduledMaintenanceObserver()
        // Existing-only startup reopen for live Master when configured and app is already active;
        // during cold launch (.inactive -> .active), defer to resumeForForeground() so
        // IosInstalledApplicationIdentity does not refuse with UNSUPPORTED_PLATFORM (#856).
        if (isApplicationActive()) {
            withCoordinatorLock { initialReopenAttempted = true }
            setupCoordinator?.reopenRetainedMaster()
        }
    }

    private fun isApplicationActive(): Boolean {
        if (!NSThread.isMainThread) return false
        return UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive
    }

    private fun createLiveCoordinator(services: IosLocalSetupNativeServices): LocalSetupCoordinator =
        services.createCoordinator(
            onBeforeRetirement = { retiringCoordinator, completion ->
                observeLiveRetirement(retiringCoordinator, completion)
            },
            onBeforeClientHosting = {
                refreshHostingProjection()
            },
        )

    /** Non-blocking background flush of buffered diagnostic logs (safe on inactive/background transitions). */
    public fun flushDiagnostics() {
        PosDiag.flushNow()
    }

    /** Creates the Compose UIViewController bound to this scene host and real local routes. */
    public fun makeViewController(): UIViewController {
        check(NSThread.isMainThread && !isClosedOrClosing) { "IosPosSceneHost must create view controller on Main while open" }
        sceneForeground = true
        setupServices?.setSceneForeground(true)
        withTrainingLock { trainingOwners.values.toList() }.forEach { it.services.setSceneForeground(true) }
        refreshHostingProjection()
        return appHost.makeViewController { activeRuntime ->
            val localRole by localClient.role.collectAsState(initial = null)
            val trainingRole by trainingLocalClient.role.collectAsState(initial = null)
            val coordinator by setupCoordinatorFlow.collectAsState()
            androidx.compose.runtime.SideEffect { com.ukkera.pos.app.ui.installPosNoticeTelemetry() }
            val setupView = coordinator?.state?.collectAsState()?.value
            val lan = setupView?.lan
            val trainingLan = activeTrainingOwner?.coordinator?.state?.collectAsState()?.value?.lan
            val hosting = hostingState.collectAsState().value == IosForegroundHostingState.HOSTING_FOREGROUND ||
                localRole == LocalClientRole.MASTER ||
                trainingRole == LocalClientRole.MASTER ||
                (lan?.role == LocalSetupLanRole.HOST && lan.status == LocalSetupLanStatus.LISTENING) ||
                (trainingLan?.role == LocalSetupLanRole.HOST && trainingLan.status == LocalSetupLanStatus.LISTENING)
            when (route) {
                SceneRoute.CHOICE -> LocalEntryScreen(
                    language = language,
                    onLanguageChange = ::updateLanguage,
                    onSetup = { choose(SceneRoute.SETUP) },
                    onEmployee = { choose(SceneRoute.EMPLOYEE) },
                    onDemo = { selectTraining(LocalTrainingCompositionSlot.entries.first()) },
                    onTrainingEmployee = trainingRole?.let { { choose(SceneRoute.TRAINING_EMPLOYEE) } },
                )
                SceneRoute.SETUP -> {
                    val activeCoordinator = coordinator
                    if (activeCoordinator == null) {
                        LocalSetupConnectionScreen(
                            phase = LocalSetupConnectionPhase.UNAVAILABLE,
                            language = language,
                            onLanguageChange = ::updateLanguage,
                            onRetry = null,
                            onBack = { choose(SceneRoute.CHOICE) },
                        )
                    } else {
                        LocalSetupScreen(
                            controller = activeCoordinator,
                            language = language,
                            onLanguageChange = ::updateLanguage,
                            onBack = { choose(SceneRoute.CHOICE) },
                            onOpenRegister = {
                                preferredLiveArea = null
                                choose(SceneRoute.EMPLOYEE)
                            },
                            onOpenPeoplePermissions = {
                                preferredLiveArea = AppArea.PEOPLE
                                choose(SceneRoute.EMPLOYEE)
                            },
                            employeePolicyTarget = employeePolicyTarget,
                            onEmployeePolicyTargetCleared = { employeePolicyTarget = null },
                        )
                    }
                }
                SceneRoute.TRAINING_SETUP -> {
                    val trainingOwner = activeTrainingOwner
                    if (trainingSwitching) {
                        LocalSetupConnectionScreen(
                            phase = LocalSetupConnectionPhase.CONNECTING,
                            language = language,
                            onLanguageChange = ::updateLanguage,
                            onRetry = null,
                            onBack = { choose(SceneRoute.CHOICE) },
                        )
                    } else if (trainingOwner == null) {
                        LocalSetupConnectionScreen(
                            phase = LocalSetupConnectionPhase.UNAVAILABLE,
                            language = language,
                            onLanguageChange = ::updateLanguage,
                            onRetry = null,
                            onBack = { choose(SceneRoute.CHOICE) },
                        )
                    } else {
                        LocalSetupScreen(
                            controller = trainingOwner.coordinator,
                            language = language,
                            onLanguageChange = ::updateLanguage,
                            onBack = {
                                trainingOwner.coordinator.lockPresentation()
                                choose(SceneRoute.CHOICE)
                            },
                            compositionMode = LocalSetupCompositionMode.TRAINING,
                            onOpenRegister = {
                                preferredTrainingArea = null
                                choose(SceneRoute.TRAINING_EMPLOYEE)
                            },
                            onOpenPeoplePermissions = {
                                preferredTrainingArea = AppArea.PEOPLE
                                choose(SceneRoute.TRAINING_EMPLOYEE)
                            },
                            employeePolicyTarget = trainingEmployeePolicyTarget,
                            onEmployeePolicyTargetCleared = { trainingEmployeePolicyTarget = null },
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
                    val clientBanner = when {
                        lan?.role != LocalSetupLanRole.CLIENT -> LocalLanConnectionBannerState()
                        lan.status == LocalSetupLanStatus.CONNECTING -> LocalLanConnectionBannerState(
                            LocalLanConnectionBannerStatus.RECONNECTING, lan.endpoint?.address, lan.endpoint?.port)
                        lan.status == LocalSetupLanStatus.UNAVAILABLE -> LocalLanConnectionBannerState(
                            LocalLanConnectionBannerStatus.OFFLINE, lan.endpoint?.address, lan.endpoint?.port)
                        else -> LocalLanConnectionBannerState()
                    }
                    UkkeraApp(
                        runtime = activeRuntime,
                        onExitRequest = { choose(SceneRoute.CHOICE) },
                        onLocalSetupRequest = { choose(SceneRoute.SETUP) },
                        onEmployeePolicyRequest = if (localRole == LocalClientRole.MASTER && coordinator != null) ({ target ->
                            choose(SceneRoute.SETUP)
                            employeePolicyTarget = target
                        }) else null,
                        preferredInitialArea = preferredLiveArea,
                        onPreferredInitialAreaConsumed = { preferredLiveArea = null },
                        lanConnectionBanner = clientBanner,
                        onRetryLanReconnect = coordinator?.let { ctrl -> { ctrl.recoverLanClient() } },
                        onUpdateMasterEndpoint = coordinator?.let { ctrl ->
                            { host, port -> ctrl.recoverLanClientWithEndpoint(LocalSetupLanEndpoint(host, port)) }
                        },
                    )
                }
                SceneRoute.TRAINING_EMPLOYEE -> {
                    val activeTrainingRuntime = trainingAppHost.sharedRuntime
                    val activePresentation by activeTrainingRuntime.presentation.collectAsState()
                    LaunchedEffect(activePresentation.language) {
                        if (activePresentation.language != language) {
                            updateLanguage(activePresentation.language)
                        }
                    }
                    UkkeraApp(
                        runtime = activeTrainingRuntime,
                        onExitRequest = { choose(SceneRoute.CHOICE) },
                        onLocalSetupRequest = { choose(SceneRoute.TRAINING_SETUP) },
                        onEmployeePolicyRequest = if (trainingRole == LocalClientRole.MASTER && activeTrainingOwner != null) ({ target ->
                            choose(SceneRoute.TRAINING_SETUP)
                            trainingEmployeePolicyTarget = target
                        }) else null,
                        preferredInitialArea = preferredTrainingArea,
                        onPreferredInitialAreaConsumed = { preferredTrainingArea = null },
                    )
                }
            }
            LocalMasterOperatingNotice(hosting, language, iosForegroundOnly = true)
        }.also { controller ->
            activeViewController = controller
            trainingAppHost.bindViewController(controller)
        }
    }

    /** Scene returned to foreground; rebinds file adapters and updates hosting visibility without auto-unlocking sessions. */
    public fun resumeForForeground() {
        check(NSThread.isMainThread) { "resumeForForeground must run on Main" }
        if (isClosedOrClosing) return
        sceneForeground = true
        setupServices?.setSceneForeground(true)
        withTrainingLock { trainingOwners.values.toList() }.forEach { it.services.setSceneForeground(true) }
        var firstError: Throwable? = null
        fun record(t: Throwable) {
            val existing = firstError
            if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
        }
        try { appHost.resumeForForeground() } catch (t: Throwable) { record(t) }
        try { trainingAppHost.resumeForForeground() } catch (t: Throwable) { record(t) }
        triggerOrRetryActiveReopen()
        setupCoordinator?.probeLanClientLiveness()
        refreshHostingProjection()
        PosDiag.info("ios.scene", "resume_for_foreground")
        firstError?.let { throw it }
    }

    private fun triggerOrRetryActiveReopen() {
        if (isClosedOrClosing || !isApplicationActive()) return
        if (setupServices == null) return
        var coordinatorToReopen: LocalSetupCoordinator? = null
        var coordinatorToRetireForRetry: LocalSetupCoordinator? = null
        withCoordinatorLock {
            val current = setupCoordinatorFlow.value
            if (current == null) {
                coordinatorToReopen = null
                coordinatorToRetireForRetry = null
            } else if (!initialReopenAttempted) {
                initialReopenAttempted = true
                coordinatorToReopen = current
                coordinatorToRetireForRetry = null
            } else {
                val view = current.state.value
                val failedInactiveLaunch = view.work == null &&
                    (view.problem == LocalSetupProblem.UNSUPPORTED_PLATFORM ||
                        view.nativeProblem == LocalSetupProblem.UNSUPPORTED_PLATFORM) &&
                    (view.phase == LocalSetupPhase.CHOOSE_ROUTE || view.phase == LocalSetupPhase.ORIGINAL_UNRESOLVED)
                if (failedInactiveLaunch && !inactiveRetryCompleted && pendingInactiveRetryCoordinator == null) {
                    inactiveRetryCompleted = true
                    pendingInactiveRetryCoordinator = current
                    coordinatorToReopen = null
                    coordinatorToRetireForRetry = current
                } else {
                    coordinatorToReopen = null
                    coordinatorToRetireForRetry = null
                }
            }
        }
        if (coordinatorToReopen != null) {
            PosDiag.info("ios.scene", "foreground_initial_reopen")
            coordinatorToReopen.reopenRetainedMaster()
        } else if (coordinatorToRetireForRetry != null) {
            PosDiag.info("ios.scene", "foreground_retry_after_inactive_launch")
            coordinatorToRetireForRetry.requestRetirement()
        }
    }

    /**
     * Scene left foreground; locks private presentation, hides setup reviews, withdraws file
     * bindings, and marks foreground hosting paused (never a claimed Master logout or journal wipe).
     */
    public fun lockForBackground() {
        check(NSThread.isMainThread) { "lockForBackground must run on Main" }
        if (isClosedOrClosing) return
        employeePolicyTarget = null
        trainingEmployeePolicyTarget = null
        preferredLiveArea = null
        preferredTrainingArea = null
        sceneForeground = false
        setupServices?.setSceneForeground(false)
        setupCoordinator?.lockPresentation()
        withTrainingLock { trainingOwners.values.toList() }.forEach { owner ->
            owner.services.setSceneForeground(false)
            owner.coordinator.lockPresentation()
        }
        var firstError: Throwable? = null
        fun record(t: Throwable) {
            val existing = firstError
            if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
        }
        try { appHost.lockForBackground() } catch (t: Throwable) { record(t) }
        try { trainingAppHost.lockForBackground() } catch (t: Throwable) { record(t) }
        refreshHostingProjection()
        PosDiag.info("ios.scene", "lock_for_background")
        PosDiag.flushNow()
        firstError?.let { throw it }
    }

    public fun releaseViewController(retiring: UIViewController) {
        check(NSThread.isMainThread) { "releaseViewController must run on Main" }
        val wasActiveController = activeViewController == null || activeViewController === retiring
        if (activeViewController === retiring) {
            activeViewController = null
        }
        if (wasActiveController) {
            sceneForeground = false
            setupServices?.setSceneForeground(false)
            setupCoordinator?.lockPresentation()
            withTrainingLock { trainingOwners.values.toList() }.forEach { owner ->
                owner.services.setSceneForeground(false)
                owner.coordinator.lockPresentation()
            }
        }
        var firstError: Throwable? = null
        fun record(t: Throwable) {
            val existing = firstError
            if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
        }
        try { appHost.releaseViewController(retiring) } catch (t: Throwable) { record(t) }
        try { trainingAppHost.releaseViewController(retiring) } catch (t: Throwable) { record(t) }
        refreshHostingProjection()
        PosDiag.info("ios.scene", "release_view_controller")
        PosDiag.flushNow()
        firstError?.let { throw it }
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

    /** Confirmed async close of paired Client, setup coordinator / Master Room, training owners, and UI hosts. */
    public suspend fun closeConfirmed() = withContext(NonCancellable) {
        if (!closeState.compareAndSet(0, 1)) return@withContext
        clearSharedHostIfMatches(this@IosPosSceneHost)
        sceneForeground = false
        setupServices?.setSceneForeground(false)
        hostingObserverJob?.cancel()
        hostingObserverJob = null
        val maintenanceJob = withCoordinatorLock {
            maintenanceObserverJob.also { maintenanceObserverJob = null }
        }
        maintenanceJob?.cancelAndJoin()
        val clientToClose = pairedClient
        pairedClient = null
        setupServices?.setPairedClientArchivePruner(null)
        val coordinatorToClose = withCoordinatorLock { setupCoordinatorFlow.value }
        val trainingToClose = withTrainingLock {
            trainingOwners.values.toList().also { owners ->
                owners.forEach { owner ->
                    owner.hostingJob.cancel()
                    owner.services.setSceneForeground(false)
                }
            }
        }
        var firstError: Throwable? = null
        fun record(t: Throwable) {
            val existing = firstError
            if (existing == null) firstError = t else if (existing !== t) existing.addSuppressed(t)
        }
        try { clientToClose?.close() } catch (t: Throwable) { record(t) }
        try { coordinatorToClose?.requestRetirement()?.await() } catch (t: Throwable) { record(t) }
        val retiredTrainingOwners = mutableListOf<TrainingOwner>()
        for (owner in trainingToClose) {
            try {
                owner.coordinator.requestRetirement().await()
                retiredTrainingOwners += owner
            } catch (t: Throwable) {
                record(t)
            }
        }
        withTrainingLock {
            retiredTrainingOwners.forEach { owner ->
                if (trainingOwners[owner.slot] === owner) trainingOwners.remove(owner.slot)
            }
        }
        val closeUiOnMain: () -> Unit = {
            activeTrainingOwner = null
            activeTrainingSlot = null
            trainingSwitching = false
            try { trainingAppHost.close() } catch (t: Throwable) { record(t) }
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
     * while awaiting coordinator/training retirement BEFORE closing Main-confined [IosAppHost] /
     * [UkkeraRuntime] and cancelling [observerScope] (matching [closeConfirmed]'s safe drain order).
     */
    public fun closeAsync() {
        if (!closeState.compareAndSet(0, 1)) return
        clearSharedHostIfMatches(this)
        sceneForeground = false
        setupServices?.setSceneForeground(false)
        hostingObserverJob?.cancel()
        hostingObserverJob = null
        val maintenanceJob = withCoordinatorLock {
            maintenanceObserverJob.also { maintenanceObserverJob = null }
        }
        maintenanceJob?.cancel()
        val clientToClose = pairedClient
        pairedClient = null
        setupServices?.setPairedClientArchivePruner(null)
        val coordinator = withCoordinatorLock { setupCoordinatorFlow.value }
        val trainingToClose = withTrainingLock {
            trainingOwners.values.toList().also { owners ->
                owners.forEach { owner ->
                    owner.hostingJob.cancel()
                    owner.services.setSceneForeground(false)
                }
            }
        }
        val teardownScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        teardownScope.launch {
            try {
                withContext(NonCancellable) {
                    runCatching { maintenanceJob?.cancelAndJoin() }
                    runCatching { clientToClose?.close() }
                    runCatching { coordinator?.requestRetirement()?.await() }
                    trainingToClose.forEach { owner ->
                        if (runCatching { owner.coordinator.requestRetirement().await() }.isSuccess) {
                            withTrainingLock {
                                if (trainingOwners[owner.slot] === owner) trainingOwners.remove(owner.slot)
                            }
                        }
                    }
                    withContext(Dispatchers.Main.immediate) {
                        activeTrainingOwner = null
                        activeTrainingSlot = null
                        trainingSwitching = false
                        runCatching { trainingAppHost.close() }
                        runCatching { appHost.close() }
                        hostingStateFlow.value = IosForegroundHostingState.INACTIVE
                        onHostingStateChanged?.invoke(IosForegroundHostingState.INACTIVE.name)
                        observerScope.cancel()
                    }
                }
            } finally {
                teardownScope.cancel()
            }
        }
    }

    /** Non-blocking teardown entry point; avoids Main-thread blocking and cross-thread AB-BA deadlocks. */
    public fun close() {
        closeAsync()
    }

    private fun startHostingObserver() {
        val svc = setupServices ?: return
        hostingObserverJob = observerScope.launch {
            combine(svc.hostingState, localClient.role) { _, _ -> Unit }.collect {
                refreshHostingProjection()
            }
        }
    }

    private fun publishHostingState(next: IosForegroundHostingState) {
        val previous = hostingStateFlow.getAndUpdate { next }
        if (previous != next) {
            val callback = onHostingStateChanged ?: return
            if (NSThread.isMainThread) {
                callback(next.name)
            } else {
                observerScope.launch(Dispatchers.Main.immediate) {
                    callback(hostingStateFlow.value.name)
                }
            }
        }
    }

    private fun refreshHostingProjection() {
        if (isClosedOrClosing) return
        setupServices?.refreshHostingState()
        val owners = withTrainingLock { trainingOwners.values.toList() }
        owners.forEach { it.services.refreshHostingState() }
        val states = buildList {
            setupServices?.hostingState?.value?.let(::add)
            owners.forEach { add(it.services.hostingState.value) }
        }
        val next = when {
            IosForegroundHostingState.HOSTING_FOREGROUND in states -> IosForegroundHostingState.HOSTING_FOREGROUND
            IosForegroundHostingState.LOCKED_BACKGROUND in states -> IosForegroundHostingState.LOCKED_BACKGROUND
            IosForegroundHostingState.STOPPED_BY_LIFECYCLE in states -> IosForegroundHostingState.STOPPED_BY_LIFECYCLE
            else -> IosForegroundHostingState.INACTIVE
        }
        publishHostingState(next)
    }

    private fun startScheduledMaintenanceObserver() {
        if (isClosedOrClosing || setupCoordinatorFlow.value == null) return
        withCoordinatorLock {
            maintenanceObserverJob?.cancel()
            maintenanceObserverJob = observerScope.launch(Dispatchers.IO) {
                while (isActive && !isClosedOrClosing) {
                    delay(SCHEDULE_CHECK_MILLIS)
                    if (!sceneForeground || isClosedOrClosing) continue
                    val backupCoordinator = setupCoordinatorFlow.value ?: continue
                    try { backupCoordinator.runScheduledMasterBackup() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        PosDiag.warn("ios.scene.scheduler", "scheduled_backup_failed", error = failure)
                    }
                    if (!sceneForeground || isClosedOrClosing) continue
                    val maintenanceCoordinator = setupCoordinatorFlow.value ?: continue
                    try { maintenanceCoordinator.runScheduledStorageMaintenance() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) {
                        PosDiag.warn("ios.scene.scheduler", "scheduled_maintenance_failed", error = failure)
                    }
                }
            }
        }
    }

    private fun observeLiveRetirement(
        coordinator: LocalSetupCoordinator,
        completion: kotlinx.coroutines.Deferred<Unit>,
    ) {
        val matchesCurrent = withCoordinatorLock {
            if (setupCoordinatorFlow.value !== coordinator) {
                false
            } else {
                maintenanceObserverJob?.cancel()
                maintenanceObserverJob = null
                true
            }
        }
        if (!matchesCurrent) return
        PosDiag.info("ios.scene", "live_coordinator_retiring")
        runCatching { refreshHostingProjection() }
        completion.invokeOnCompletion { failure ->
            if (failure != null) {
                withCoordinatorLock {
                    if (pendingInactiveRetryCoordinator === coordinator) {
                        pendingInactiveRetryCoordinator = null
                    }
                }
                PosDiag.warn("ios.scene", "live_coordinator_retirement_unconfirmed", error = failure)
            } else {
                val services = setupServices
                val shouldReplace = withCoordinatorLock {
                    val wasInactiveRetry = pendingInactiveRetryCoordinator === coordinator
                    if (wasInactiveRetry) pendingInactiveRetryCoordinator = null
                    !isClosedOrClosing &&
                        services != null &&
                        setupCoordinatorFlow.value === coordinator &&
                        (wasInactiveRetry ||
                            services.launchRecord.read() == com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord.Read.Stopped)
                }
                if (shouldReplace && services != null) {
                    val replacement = runCatching { createLiveCoordinator(services) }.onFailure { err ->
                        PosDiag.warn("ios.scene", "live_coordinator_replacement_failed", error = err)
                    }.getOrNull()
                    if (replacement != null) {
                        val installed = withCoordinatorLock {
                            if (!isClosedOrClosing && setupCoordinatorFlow.value === coordinator) {
                                setupCoordinatorFlow.value = replacement
                                initialReopenAttempted = true
                                true
                            } else {
                                false
                            }
                        }
                        if (installed) {
                            PosDiag.info("ios.scene", "live_coordinator_replaced_after_retirement")
                            replacement.reopenRetainedMaster()
                            startScheduledMaintenanceObserver()
                        } else {
                            runCatching { replacement.requestRetirement() }
                        }
                    }
                }
            }
            runCatching {
                setupServices?.refreshHostingState()
                refreshHostingProjection()
            }
            PosDiag.flushNow()
        }
    }

    private fun observeTrainingRetirement(
        slot: LocalTrainingCompositionSlot,
        coordinator: LocalSetupCoordinator,
        completion: kotlinx.coroutines.Deferred<Unit>,
    ) {
        completion.invokeOnCompletion { failure ->
            if (failure == null) {
                val evicted = withTrainingLock {
                    val current = trainingOwners[slot]
                    if (current != null && current.coordinator === coordinator) {
                        current.hostingJob.cancel()
                        trainingOwners.remove(slot)
                        current
                    } else {
                        null
                    }
                }
                if (evicted != null) {
                    refreshHostingProjection()
                    if (NSThread.isMainThread) {
                        if (activeTrainingOwner === evicted) activeTrainingOwner = null
                    } else {
                        observerScope.launch(Dispatchers.Main.immediate) {
                            if (activeTrainingOwner === evicted) activeTrainingOwner = null
                        }
                    }
                }
            }
        }
    }

    private fun createTrainingOwner(
        slot: LocalTrainingCompositionSlot,
        factory: (LocalTrainingCompositionSlot) -> IosLocalSetupNativeServices,
    ): TrainingOwner {
        val trainingServices = factory(slot)
        val trainingCoordinator = trainingServices.createCoordinator(
            onBeforeRetirement = { coordinator, completion ->
                observeTrainingRetirement(slot, coordinator, completion)
            },
            onBeforeClientHosting = { refreshHostingProjection() },
        )
        val job = observerScope.launch {
            combine(trainingServices.hostingState, trainingLocalClient.role) { _, _ -> Unit }.collect {
                refreshHostingProjection()
            }
        }
        return TrainingOwner(slot, trainingServices, trainingCoordinator, job)
    }

    private fun updateLanguage(next: AppLanguage) {
        language = next
        runtime.changeLanguage(next)
        trainingAppHost.sharedRuntime.changeLanguage(next)
    }

    internal fun selectTrainingSlotForTest(slot: LocalTrainingCompositionSlot) = selectTraining(slot)

    internal fun activeTrainingCoordinatorForTest(): LocalSetupCoordinator? =
        activeTrainingSlot?.let { slot -> withTrainingLock { trainingOwners[slot]?.coordinator } }

    private fun selectTraining(slot: LocalTrainingCompositionSlot) {
        check(NSThread.isMainThread) { "selectTraining must run on Main" }
        if (isClosedOrClosing || trainingSwitching) return
        val factory = trainingServicesFactory
        if (factory == null) {
            activeTrainingSlot = slot
            activeTrainingOwner = null
            trainingSwitching = false
            choose(SceneRoute.TRAINING_SETUP)
            return
        }
        val otherOwners = withTrainingLock { trainingOwners.filterKeys { it != slot }.values.toList() }
        if (otherOwners.isEmpty()) {
            val owner = runCatching {
                withTrainingLock {
                    trainingOwners.getOrPut(slot) { createTrainingOwner(slot, factory) }
                }
            }.getOrNull()
            activeTrainingSlot = slot
            activeTrainingOwner = owner
            trainingSwitching = false
            if (owner != null) {
                owner.services.setSceneForeground(sceneForeground)
                owner.coordinator.reopenRetainedMaster()
                refreshHostingProjection()
            }
            choose(SceneRoute.TRAINING_SETUP)
            return
        }
        otherOwners.forEach { it.coordinator.lockPresentation() }
        trainingAppHost.sharedRuntime.lock(trainingAppHost.sharedRuntime.navigator.token())
        activeTrainingSlot = slot
        activeTrainingOwner = null
        trainingSwitching = true
        choose(SceneRoute.TRAINING_SETUP)
        observerScope.launch {
            val retired = mutableListOf<TrainingOwner>()
            var failed = false
            try {
                for (other in otherOwners) {
                    try {
                        other.coordinator.requestRetirement().await()
                        retired += other
                    } catch (cancelled: CancellationException) {
                        failed = true
                        throw cancelled
                    } catch (_: Throwable) {
                        failed = true
                    }
                }
            } finally {
                withTrainingLock {
                    retired.forEach { owner ->
                        if (trainingOwners[owner.slot] === owner) {
                            owner.hostingJob.cancel()
                            trainingOwners.remove(owner.slot)
                        }
                    }
                }
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    try {
                        if (!isClosedOrClosing && activeTrainingSlot == slot && !failed &&
                            withTrainingLock { trainingOwners.keys.none { it != slot } }
                        ) {
                            val owner = runCatching {
                                withTrainingLock {
                                    trainingOwners.getOrPut(slot) { createTrainingOwner(slot, factory) }
                                }
                            }.getOrNull()
                            activeTrainingOwner = owner
                            if (owner != null) {
                                owner.services.setSceneForeground(sceneForeground)
                                owner.coordinator.reopenRetainedMaster()
                            }
                        } else if (activeTrainingSlot == slot) {
                            activeTrainingOwner = null
                        }
                        refreshHostingProjection()
                    } finally {
                        trainingSwitching = false
                    }
                }
            }
        }
    }

    private fun choose(next: SceneRoute) {
        employeePolicyTarget = null
        trainingEmployeePolicyTarget = null
        if (next != SceneRoute.EMPLOYEE) preferredLiveArea = null
        if (next != SceneRoute.TRAINING_EMPLOYEE) preferredTrainingArea = null
        if (route == SceneRoute.SETUP && next != SceneRoute.SETUP) {
            setupCoordinator?.lockPresentation()
        }
        if (route == SceneRoute.TRAINING_SETUP && next != SceneRoute.TRAINING_SETUP) {
            activeTrainingOwner?.coordinator?.lockPresentation()
        }
        if (route == SceneRoute.EMPLOYEE && next != SceneRoute.EMPLOYEE) {
            val runtimeLanguage = runtime.presentation.value.language
            if (runtimeLanguage != language) updateLanguage(runtimeLanguage)
            runtime.lock(runtime.navigator.token())
        }
        if (route == SceneRoute.TRAINING_EMPLOYEE && next != SceneRoute.TRAINING_EMPLOYEE) {
            val trainingLanguage = trainingAppHost.sharedRuntime.presentation.value.language
            if (trainingLanguage != language) updateLanguage(trainingLanguage)
            trainingAppHost.sharedRuntime.lock(trainingAppHost.sharedRuntime.navigator.token())
        }
        if (next == SceneRoute.EMPLOYEE) {
            runtime.changeLanguage(language)
        }
        if (next == SceneRoute.TRAINING_EMPLOYEE) {
            trainingAppHost.sharedRuntime.changeLanguage(language)
        }
        route = next
    }

    private class Wiring(
        val localClient: LocalClientPublication,
        val setupServices: IosLocalSetupNativeServices?,
        val appHost: IosAppHost,
        val trainingLocalClient: LocalClientPublication,
        val trainingAppHost: IosAppHost,
        val trainingServicesFactory: ((LocalTrainingCompositionSlot) -> IosLocalSetupNativeServices)?,
    )

    public companion object {
        private const val SCHEDULE_CHECK_MILLIS = 15L * 60 * 1000L
        private const val SIMULATOR_QUALIFICATION_BUNDLE_ID = "com.ukkera.pos.local"
        private const val SIMULATOR_QUALIFICATION_APP_ID_GROUP = "TEAM123456.com.ukkera.pos.local"
        private val sharedHostLock = NSRecursiveLock()
        private var sharedProductionHost: IosPosSceneHost? = null
        private var sharedSimulatorQualificationHost: IosPosSceneHost? = null
        private var sharedSimulatorQualificationBase: String? = null

        private inline fun <T> withSharedHostLock(block: () -> T): T {
            sharedHostLock.lock()
            return try {
                block()
            } finally {
                sharedHostLock.unlock()
            }
        }

        private fun clearSharedHostIfMatches(host: IosPosSceneHost) {
            withSharedHostLock {
                if (sharedProductionHost === host) {
                    sharedProductionHost = null
                }
                if (sharedSimulatorQualificationHost === host) {
                    sharedSimulatorQualificationHost = null
                    sharedSimulatorQualificationBase = null
                }
            }
        }

        /**
         * Process-wide shared production [IosPosSceneHost] owner so iPadOS multi-scene (Split View /
         * Stage Manager) never spawns competing Master Room DB / Keychain / LAN Host instances.
         */
        public fun sharedProduction(): IosPosSceneHost = withSharedHostLock {
            val existing = sharedProductionHost
            if (existing != null && !existing.isClosedOrClosing) {
                existing
            } else {
                IosPosSceneHost().also { sharedProductionHost = it }
            }
        }

        /**
         * Process-wide shared simulator-qualification [IosPosSceneHost] owner matching
         * [sharedProduction] single-owner semantics for iPadOS multi-scene runs.
         */
        public fun sharedSimulatorQualification(containerBase: String): IosPosSceneHost = withSharedHostLock {
            val existing = sharedSimulatorQualificationHost
            if (existing != null && !existing.isClosedOrClosing && sharedSimulatorQualificationBase == containerBase) {
                existing
            } else {
                forSimulatorQualification(containerBase).also {
                    sharedSimulatorQualificationHost = it
                    sharedSimulatorQualificationBase = containerBase
                }
            }
        }

        private fun defaultDeviceLanguage(): AppLanguage {
            val preferred = (NSLocale.preferredLanguages.firstOrNull() as? String).orEmpty()
            return if (preferred.startsWith("ar", ignoreCase = true)) AppLanguage.ARABIC else AppLanguage.ENGLISH
        }

        private fun createTrainingAppHost(trainingLocalClient: LocalClientPublication): IosAppHost =
            IosAppHost(
                AppDependencies(
                    branchGateway = trainingLocalClient,
                    platform = PlatformCapabilities(PlatformFamily.IOS),
                    compositionMode = LocalSetupCompositionMode.TRAINING,
                    peripherals = UnavailableLocalPeripheralHardware,
                ),
            )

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
                    peripherals = createIosPeripheralHardwareGateway(
                        configStore = IosPeripheralStationConfigStore(),
                    ),
                ),
            )
            val trainingLocalClient = LocalClientPublication()
            val trainingAppHost = createTrainingAppHost(trainingLocalClient)
            val expectedTarget = resolveExpectedProductionTarget()
            val services = expectedTarget?.let { target ->
                IosLocalSetupNativeServices.production(
                    composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.LIVE, null),
                    expectedTarget = target,
                    localClient = localClient,
                )
            }
            val trainingServicesFactory: ((LocalTrainingCompositionSlot) -> IosLocalSetupNativeServices)? = expectedTarget?.let { target ->
                { slot ->
                    IosLocalSetupNativeServices.production(
                        composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.TRAINING, slot),
                        expectedTarget = target,
                        localClient = trainingLocalClient,
                    )
                }
            }
            return Wiring(
                localClient = localClient,
                setupServices = services,
                appHost = appHost,
                trainingLocalClient = trainingLocalClient,
                trainingAppHost = trainingAppHost,
                trainingServicesFactory = trainingServicesFactory,
            )
        }

        /**
         * Explicit iOS Simulator qualification factory invoked ONLY from `#if targetEnvironment(simulator)`
         * in `UkkeraPosApp.swift` when the simulator E2E harness explicitly opts in via launch environment.
         * Refused outside an iOS Simulator environment and refused at runtime on physical `iosArm64` builds.
         */
        public fun forSimulatorQualification(containerBase: String): IosPosSceneHost {
            check(!iosPhysicalDeviceTarget) {
                "Simulator qualification scene host is refused on physical iOS targets"
            }
            val env = NSProcessInfo.processInfo.environment
            val hasSimEnv = listOf("SIMULATOR_UDID", "SIMULATOR_ROOT", "SIMULATOR_DEVICE_NAME").any { key ->
                !(env[key] as? String).isNullOrBlank()
            }
            val hasPlistOptIn = (NSBundle.mainBundle.objectForInfoDictionaryKey("UkkeraSimulatorQualificationE2E") as? Boolean) == true
            check(hasSimEnv || hasPlistOptIn) {
                "Simulator qualification scene host is refused outside an iOS Simulator environment"
            }
            require(containerBase.isNotBlank()) { "Simulator qualification container path must not be blank" }
            return forSimulatorFixture(
                composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.LIVE, null),
                expectedTarget = SelfOwnedIosActiveAppIdentityV2(
                    bundleIdentifier = SIMULATOR_QUALIFICATION_BUNDLE_ID,
                    appIdGroup = SIMULATOR_QUALIFICATION_APP_ID_GROUP,
                ),
                containerBase = containerBase,
            )
        }

        /**
         * Simulator-fixture scene host wiring the exact same [IosPosSceneHost] state machine to a
         * synthetic Master container or Client-only mode (E3-032 / E3-033 / E3-034, #436, #447).
         * Refused on physical `iosArm64` builds.
         */
        public fun forSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String?,
            pauseBeforeExplicitAck: Boolean = false,
            localClient: LocalClientPublication = LocalClientPublication(),
        ): IosPosSceneHost {
            check(!iosPhysicalDeviceTarget) {
                "Simulator fixture scene host is refused on physical iOS targets"
            }
            val appHost = IosAppHost(
                AppDependencies(
                    branchGateway = localClient,
                    platform = PlatformCapabilities(PlatformFamily.IOS),
                    compositionMode = composition.mode,
                    peripherals = if (composition.mode == LocalSetupCompositionMode.LIVE) {
                        createIosPeripheralHardwareGateway(
                            configStore = IosPeripheralStationConfigStore(),
                        )
                    } else {
                        UnavailableLocalPeripheralHardware
                    },
                ),
            )
            val trainingLocalClient = LocalClientPublication()
            val trainingAppHost = createTrainingAppHost(trainingLocalClient)
            val services = containerBase?.let { base ->
                IosLocalSetupNativeServices.forSimulatorFixture(
                    composition = composition,
                    expectedTarget = expectedTarget,
                    containerBase = base,
                    pauseBeforeExplicitAck = pauseBeforeExplicitAck,
                    localClient = localClient,
                )
            }
            val trainingServicesFactory: ((LocalTrainingCompositionSlot) -> IosLocalSetupNativeServices)? = containerBase?.let { base ->
                { slot ->
                    IosLocalSetupNativeServices.forSimulatorFixture(
                        composition = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.TRAINING, slot),
                        expectedTarget = expectedTarget,
                        containerBase = base,
                        pauseBeforeExplicitAck = pauseBeforeExplicitAck,
                        localClient = trainingLocalClient,
                    )
                }
            }
            return IosPosSceneHost(
                localClient = localClient,
                setupServices = services,
                appHost = appHost,
                trainingLocalClient = trainingLocalClient,
                trainingAppHost = trainingAppHost,
                trainingServicesFactory = trainingServicesFactory,
            )
        }
    }
}
