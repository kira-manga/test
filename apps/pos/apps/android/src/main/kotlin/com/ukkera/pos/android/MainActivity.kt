package com.ukkera.pos.android

import android.Manifest
import android.app.Application
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagAndroidBootstrap
import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.LocalLanConnectionBannerState
import com.ukkera.pos.app.LocalLanConnectionBannerStatus
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.UkkeraApp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.files.AndroidLocalBranchReportFiles
import com.ukkera.pos.app.files.AndroidLocalBranchReportStorageV1
import com.ukkera.pos.app.files.AndroidLocalPurchasingDocumentFiles
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.peripherals.AndroidPeripheralPermissionBridge
import com.ukkera.pos.app.gateway.peripherals.AndroidPeripheralPermissionRequester
import com.ukkera.pos.app.gateway.peripherals.AndroidPeripheralStationConfigStore
import com.ukkera.pos.app.gateway.peripherals.createAndroidPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.LocalPeripheralHardwareGateway
import com.ukkera.pos.app.peripherals.UnavailableLocalPeripheralHardware
import com.ukkera.pos.app.setup.LocalEntryScreen
import com.ukkera.pos.app.setup.LocalMasterOperatingNotice
import com.ukkera.pos.app.setup.LocalSetupConnectionScreen
import com.ukkera.pos.app.setup.LocalSetupConnectionPhase
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupScreen
import com.ukkera.pos.app.setup.LocalSetupLanRole
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Default local entry; only the retained native service may publish the cohost client. */
open class PosApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // BundledSQLiteDriver runs PRAGMA temp_store = FILE (required by AndroidSelfOwnedRoomDriver)
        // and VACUUM main INTO ? needs a writable private directory because Android has no /tmp.
        val sqliteTmpReady = runCatching {
            val sqliteTmp = java.io.File(noBackupFilesDir, "ukkera-sqlite-tmp").apply { mkdirs() }
            if (sqliteTmp.isDirectory) {
                android.system.Os.chmod(sqliteTmp.absolutePath, 0b111_000_000)
                android.system.Os.setenv("SQLITE_TMPDIR", sqliteTmp.canonicalPath, true)
                android.system.Os.setenv("TMPDIR", sqliteTmp.canonicalPath, true)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        PosDiagAndroidBootstrap.initialize(this)
        PosDiag.configure(role = "android-app")
        installUncaughtCrashCapture()
        com.ukkera.pos.app.gateway.setup.LocalLanDiscoveryPlatformHooks.registerMulticastLockAcquirer {
            runCatching {
                val wifi = applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                val lock = wifi?.createMulticastLock("ukkera-pos-lan-discovery")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
                AutoCloseable {
                    runCatching {
                        if (lock != null && lock.isHeld) lock.release()
                    }
                }
            }.getOrNull()
        }
        PosDiag.info(
            component = "android.app",
            event = "application_create",
            fields = mapOf(
                "sdkInt" to Build.VERSION.SDK_INT.toString(),
                "model" to Build.MODEL.orEmpty(),
                "sqliteTmpReady" to sqliteTmpReady.toString(),
            ),
        )
    }

    /**
     * Installs a chaining uncaught-exception handler that records a redacted crash snapshot to
     * `noBackupFilesDir/ukkera-last-crash.log` and `Log.e("UkkeraPOS", ...)` before delegating to
     * the system default handler, so real-device crashes are never lost when logcat rotates.
     */
    private val crashWriteLock = Any()

    private fun installUncaughtCrashCapture() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val safeThreadName = com.ukkera.pos.diagnostics.PosDiagRedactor.redactText(thread.name, 128)
                val redactedStack = com.ukkera.pos.diagnostics.PosDiagRedactor.redactStackTrace(throwable)
                val summary = buildString {
                    append("tsMs=").append(System.currentTimeMillis()).append('\n')
                    append("sdkInt=").append(Build.VERSION.SDK_INT).append('\n')
                    append("model=").append(Build.MODEL.orEmpty()).append('\n')
                    append("thread=").append(safeThreadName).append('\n')
                    append("stack=\n").append(redactedStack).append('\n')
                }
                android.util.Log.e("UkkeraPOS", "[android.crash.uncaught_exception] thread=$safeThreadName\n$redactedStack")
                PosDiag.record(
                    level = com.ukkera.pos.diagnostics.PosDiagLevel.FATAL,
                    component = "android.crash",
                    event = "uncaught_exception",
                    message = "Uncaught exception on thread $safeThreadName",
                    fields = mapOf(
                        "sdkInt" to Build.VERSION.SDK_INT.toString(),
                        "model" to Build.MODEL.orEmpty(),
                        "thread" to safeThreadName,
                    ),
                    throwable = throwable,
                )
                synchronized(crashWriteLock) {
                    val tmpFile = java.io.File(noBackupFilesDir, "ukkera-last-crash.log.tmp")
                    val crashFile = java.io.File(noBackupFilesDir, "ukkera-last-crash.log")
                    tmpFile.writeText(summary, Charsets.UTF_8)
                    runCatching { android.system.Os.chmod(tmpFile.absolutePath, 0b110_000_000) }
                    if (!tmpFile.renameTo(crashFile)) {
                        crashFile.writeText(summary, Charsets.UTF_8)
                        runCatching { android.system.Os.chmod(crashFile.absolutePath, 0b110_000_000) }
                        runCatching { tmpFile.delete() }
                    }
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
    val reportFiles: AndroidLocalBranchReportFiles by lazy { AndroidLocalBranchReportFiles(this) }
    val trainingReportFiles: AndroidLocalBranchReportFiles by lazy {
        AndroidLocalBranchReportFiles(this, AndroidLocalBranchReportStorageV1.TRAINING)
    }
    val documentFiles: AndroidLocalPurchasingDocumentFiles by lazy { AndroidLocalPurchasingDocumentFiles(this) }
    val trainingDocumentFiles: AndroidLocalPurchasingDocumentFiles by lazy {
        AndroidLocalPurchasingDocumentFiles(this)
    }
    internal val peripheralPermissions: AndroidPeripheralPermissionBridge = AndroidPeripheralPermissionBridge()
    val peripherals: LocalPeripheralHardwareGateway by lazy {
        createAndroidPeripheralHardwareGateway(
            this,
            permissionBridge = peripheralPermissions,
            configStore = AndroidPeripheralStationConfigStore(this),
        )
    }
    internal val pairingDocuments: AndroidLocalSetupPairingDocuments by lazy { AndroidLocalSetupPairingDocuments(this) }
    internal val localClient = LocalClientPublication()
    internal val trainingLocalClient = LocalClientPublication()
    private val baseDependencies: AppDependencies by lazy {
        val dependencies = clientDependencies()
        require(dependencies.platform.family == PlatformFamily.ANDROID)
        dependencies
    }
    private val trainingOwners = mutableMapOf<LocalTrainingCompositionSlot, AndroidLocalTrainingSetupOwner>()
    /** No default account or synthetic service. Publication requires explicit native setup. */
    protected open fun clientDependencies(): AppDependencies = AppDependencies(branchGateway = localClient,
        platform = PlatformCapabilities(PlatformFamily.ANDROID))
    private val routeCheckpointStore: AndroidPrivateRouteCheckpointStore by lazy {
        AndroidPrivateRouteCheckpointStore(this)
    }
    private val runtimeDelegate = lazy {
        UkkeraRuntime(baseDependencies.copy(
            branchReportFiles = reportFiles,
            documentFiles = documentFiles,
            routeCheckpointStore = routeCheckpointStore,
            mediaLoader = baseDependencies.mediaLoader,
            peripherals = peripherals,
        ))
    }
    val runtime: UkkeraRuntime by runtimeDelegate
    /** Separate publication/runtime for a production-stack training composition. */
    private val trainingRuntimeDelegate = lazy {
        UkkeraRuntime(baseDependencies.copy(branchGateway = trainingLocalClient,
            branchReportFiles = trainingReportFiles,
            documentFiles = trainingDocumentFiles,
            mediaLoader = baseDependencies.mediaLoader,
            peripherals = UnavailableLocalPeripheralHardware,
            // Training never inherits a live hosting/peripheral qualification or central route.
            platform = baseDependencies.platform.copy(liveBranchHostingQualified = false,
                physicalPeripheralsQualified = false),
            centralServicesEnabled = false,
            compositionMode = LocalSetupCompositionMode.TRAINING))
    }
    val trainingRuntime: UkkeraRuntime by trainingRuntimeDelegate

    internal fun syncLanguageIfInitialized(language: AppLanguage) {
        if (runtimeDelegate.isInitialized()) runtimeDelegate.value.changeLanguage(language)
        if (trainingRuntimeDelegate.isInitialized()) trainingRuntimeDelegate.value.changeLanguage(language)
    }
    internal fun trainingSetup(slot: LocalTrainingCompositionSlot): AndroidLocalTrainingSetupOwner =
        synchronized(trainingOwners) {
            trainingOwners.getOrPut(slot) { AndroidLocalTrainingSetupOwner(this, slot) }
        }

    internal fun existingTrainingSetup(slot: LocalTrainingCompositionSlot): AndroidLocalTrainingSetupOwner? =
        synchronized(trainingOwners) { trainingOwners[slot] }

    /** Presentation teardown must not create an owner after a confirmed retirement. */
    internal fun lockTrainingPresentation(slot: LocalTrainingCompositionSlot) {
        synchronized(trainingOwners) { trainingOwners[slot] }?.lockPresentation()
    }

    /** Close any other training setup owner before switching slots; never touches live roots. */
    internal fun retireTrainingSetups(except: LocalTrainingCompositionSlot?): List<Deferred<Unit>> {
        val owners = synchronized(trainingOwners) {
            trainingOwners.filterKeys { it != except }.values.toList()
        }
        return owners.map(::retireTrainingOwner)
    }

    /** Retire exactly the retained owner; late close cannot remove a newer slot incarnation. */
    internal fun retireTrainingOwner(owner: AndroidLocalTrainingSetupOwner): Deferred<Unit> =
        owner.requestRetirement()

    internal fun observeTrainingRetirement(owner: AndroidLocalTrainingSetupOwner, completion: Deferred<Unit>) {
        completion.invokeOnCompletion { failure ->
            if (failure == null) synchronized(trainingOwners) {
                if (trainingOwners[owner.slot] === owner) trainingOwners.remove(owner.slot)
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val runtime: UkkeraRuntime get() = (application as PosApplication).runtime
    private var reportFileHost: AutoCloseable? = null
    private var trainingReportFileHost: AutoCloseable? = null
    private var documentFileHost: AndroidLocalPurchasingDocumentFiles.Binding? = null
    private var trainingDocumentFileHost: AndroidLocalPurchasingDocumentFiles.Binding? = null
    private val documentPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val app = application as PosApplication
        when (activeCompositionMode()) {
            LocalSetupCompositionMode.LIVE ->
                app.documentFiles.onActivityResult(this, result.resultCode, result.data)
            LocalSetupCompositionMode.TRAINING ->
                app.trainingDocumentFiles.onActivityResult(this, result.resultCode, result.data)
        }
    }
    private fun activeCompositionMode(): LocalSetupCompositionMode = when (route) {
        EntryRoute.TRAINING_SETUP, EntryRoute.TRAINING_EMPLOYEE -> LocalSetupCompositionMode.TRAINING
        EntryRoute.CHOICE, EntryRoute.SETUP, EntryRoute.EMPLOYEE -> LocalSetupCompositionMode.LIVE
    }
    private var pairingDocumentHost: AndroidLocalSetupPairingDocuments.Binding? = null
    private val pairingDocumentPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        (application as PosApplication).pairingDocuments.onActivityResult(this, result.resultCode, result.data)
    }
    private lateinit var setup: AndroidSetupConnection
    private val trainingScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lanPermissionGranted by mutableStateOf(false)
    private val lanPermissionRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Observe current OS state; a callback is never branch/device authority.
        lanPermissionGranted = AndroidLocalNetworkPermission.isGranted(this)
    }
    private val bluetoothConnectPermissionRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Observe actual OS permission state on the next hardware action; callback never grants POS authority.
    }
    private var peripheralPermissionHost: AutoCloseable? = null
    private fun requestLanPermission() {
        if (!visible) return
        lanPermissionGranted = AndroidLocalNetworkPermission.isGranted(this)
        if (!lanPermissionGranted) lanPermissionRequest.launch(AndroidLocalNetworkPermission.NAME)
    }
    private var visible = false
    private var route by mutableStateOf(EntryRoute.CHOICE)
    private var language by mutableStateOf(AppLanguage.ENGLISH)
    // Explicit selection DATA only; never saved in Bundle, journal, Intent or logs.
    private var liveEmployeePolicyTarget by mutableStateOf<LocalSetupEmployeePolicyTarget?>(null)
    private var trainingEmployeePolicyTarget by mutableStateOf<LocalSetupEmployeePolicyTarget?>(null)
    private var preferredLiveArea by mutableStateOf<AppArea?>(null)
    private var preferredTrainingArea by mutableStateOf<AppArea?>(null)
    private var trainingSlot by mutableStateOf<LocalTrainingCompositionSlot?>(null)
    private var trainingSwitching = false

    private enum class EntryRoute { CHOICE, SETUP, TRAINING_SETUP, EMPLOYEE, TRAINING_EMPLOYEE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidColdStartPrewarmer.scheduleOnce()
        setup = AndroidSetupConnection(this)
        lanPermissionGranted = AndroidLocalNetworkPermission.isGranted(this)
        // Only non-sensitive route/language are restored. No controller, native action,
        // credential, readiness flag or private review enters Android saved state.
        route = EntryRoute.entries.firstOrNull { it.name == savedInstanceState?.getString("local.entry.route") }
            ?: EntryRoute.CHOICE
        trainingSlot = LocalTrainingCompositionSlot.entries.firstOrNull {
            it.name == savedInstanceState?.getString("local.entry.training.slot")
        }
        language = AppLanguage.entries.firstOrNull { it.name == savedInstanceState?.getString("local.entry.language") }
            ?: if (resources.configuration.locales[0]?.language == "ar") AppLanguage.ARABIC else AppLanguage.ENGLISH
        syncLanguageForRoute(route, language)
        // Preserve FLAG_SECURE for all production builds; only the isolated `.testing` variant
        // allows automated UI screenshot capture on Android emulators for visual verification.
        if (!packageName.endsWith(".testing")) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            val localRole by (application as PosApplication).localClient.role.collectAsState(initial = null)
            val trainingRole by (application as PosApplication).trainingLocalClient.role.collectAsState(initial = null)
            val setupController by setup.controller.collectAsState()
            val lanFlow = remember(setupController) {
                setupController?.state?.map { it.lan }?.distinctUntilChanged()
            }
            val lan = lanFlow?.collectAsState(initial = setupController?.state?.value?.lan)?.value
            val activeTrainingOwner = remember(trainingSlot, route) {
                trainingSlot?.let { slot ->
                    val app = application as PosApplication
                    if (route == EntryRoute.TRAINING_SETUP) app.trainingSetup(slot)
                    else app.existingTrainingSetup(slot)
                }
            }
            val trainingLanFlow = remember(activeTrainingOwner) {
                activeTrainingOwner?.controller?.state?.map { it.lan }?.distinctUntilChanged()
            }
            val trainingLan = trainingLanFlow?.collectAsState(initial = activeTrainingOwner?.controller?.state?.value?.lan)?.value
            androidx.compose.runtime.SideEffect { com.ukkera.pos.app.ui.installPosNoticeTelemetry() }
            val hosting = localRole == LocalClientRole.MASTER || trainingRole == LocalClientRole.MASTER ||
                (lan?.role == LocalSetupLanRole.HOST && lan.status == LocalSetupLanStatus.LISTENING) ||
                (trainingLan?.role == LocalSetupLanRole.HOST && trainingLan.status == LocalSetupLanStatus.LISTENING)
            DisposableEffect(hosting) {
                if (hosting) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            when (route) {
                EntryRoute.CHOICE -> LocalEntryScreen(language, ::updateLanguage,
                    onSetup = { choose(EntryRoute.SETUP) }, onEmployee = { choose(EntryRoute.EMPLOYEE) },
                    onDemo = { selectTraining(LocalTrainingCompositionSlot.entries.first()) },
                    onTrainingEmployee = trainingRole?.let { { choose(EntryRoute.TRAINING_EMPLOYEE) } })
                EntryRoute.TRAINING_SETUP -> {
                    val slot = trainingSlot
                    if (slot == null) {
                        LocalSetupConnectionScreen(LocalSetupConnectionPhase.UNAVAILABLE, language, ::updateLanguage,
                            onRetry = { selectTraining(LocalTrainingCompositionSlot.entries.first()) },
                            onBack = { choose(EntryRoute.CHOICE) })
                    } else {
                        val owner = remember(slot) { (application as PosApplication).trainingSetup(slot) }
                        DisposableEffect(owner) {
                            owner.reopenRetainedMaster()
                            onDispose { owner.lockPresentation() }
                        }
                        LocalSetupScreen(owner.controller, language, ::updateLanguage,
                            onBack = { owner.lockPresentation(); choose(EntryRoute.CHOICE) },
                            compositionMode = LocalSetupCompositionMode.TRAINING,
                            onOpenRegister = {
                                preferredTrainingArea = null
                                choose(EntryRoute.TRAINING_EMPLOYEE)
                            },
                            onOpenPeoplePermissions = {
                                preferredTrainingArea = AppArea.PEOPLE
                                choose(EntryRoute.TRAINING_EMPLOYEE)
                            },
                            employeePolicyTarget = trainingEmployeePolicyTarget,
                            onEmployeePolicyTargetCleared = { trainingEmployeePolicyTarget = null },
                            lanPermissionGranted = lanPermissionGranted, onRequestLanPermission = ::requestLanPermission)
                        BackHandler { owner.lockPresentation(); choose(EntryRoute.CHOICE) }
                    }
                }
                EntryRoute.SETUP -> {
                    val phase by setup.phase.collectAsState()
                    val actual = setupController
                    if (actual == null) LocalSetupConnectionScreen(phase, language, ::updateLanguage,
                        onRetry = { if (visible) { setup.disconnect(); setup.connect() } },
                        onBack = { choose(EntryRoute.CHOICE) })
                    else LocalSetupScreen(actual, language, ::updateLanguage,
                        onBack = { choose(EntryRoute.CHOICE) },
                        onOpenRegister = {
                            preferredLiveArea = null
                            choose(EntryRoute.EMPLOYEE)
                        },
                        onOpenPeoplePermissions = {
                            preferredLiveArea = AppArea.PEOPLE
                            choose(EntryRoute.EMPLOYEE)
                        },
                        employeePolicyTarget = liveEmployeePolicyTarget,
                        onEmployeePolicyTargetCleared = { liveEmployeePolicyTarget = null },
                        lanPermissionGranted = lanPermissionGranted, onRequestLanPermission = ::requestLanPermission)
                    BackHandler {
                        val currentView = actual?.state?.value
                        val enabled = currentView != null && !currentView.locked &&
                            currentView.work == null && currentView.localClientConnected
                        when {
                            actual != null && enabled &&
                                currentView.phase == com.ukkera.pos.app.setup.LocalSetupPhase.DEVICE_ADMISSION -> {
                                val selected = currentView.deviceAdmission
                                val canReturn = currentView.deviceAdmissions?.unresolvedActionId == null &&
                                    (selected == null ||
                                        (!selected.headAttempted && !selected.admissionAttempted) ||
                                        (selected.stage == com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionStage.APPROVED && !selected.admissionAttempted) ||
                                        selected.stage in setOf(
                                            com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionStage.APPLIED,
                                            com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionStage.KNOWN_NO_EFFECT,
                                        ))
                                if (canReturn) actual.closeDeviceAdmissions() else choose(EntryRoute.CHOICE)
                            }
                            actual != null && enabled &&
                                currentView.phase == com.ukkera.pos.app.setup.LocalSetupPhase.EMPLOYEE_ENROLLMENT -> {
                                val selected = currentView.employeeEnrollment
                                if (selected != null && selected.stage in setOf(
                                        com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage.JOURNAL_OPENED,
                                        com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage.REJECTED,
                                    )
                                ) {
                                    actual.finishEmployeeEnrollment(selected.reviewId)
                                } else {
                                    actual.closeEmployeeEnrollment()
                                }
                            }
                            actual != null && enabled &&
                                currentView.phase == com.ukkera.pos.app.setup.LocalSetupPhase.EMPLOYEE_POLICY -> {
                                val selected = currentView.employeePolicy
                                when {
                                    selected == null -> actual.closeEmployeePolicies()
                                    selected.stage in setOf(
                                        com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage.DEFINITION,
                                        com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage.APPLIED,
                                        com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage.NOT_RECORDED,
                                    ) -> actual.finishEmployeePolicy(selected.reviewId)
                                    else -> choose(EntryRoute.CHOICE)
                                }
                            }
                            actual != null && currentView != null && !currentView.locked && currentView.work == null &&
                                currentView.phase == com.ukkera.pos.app.setup.LocalSetupPhase.FRESH_DEVICE_PAIRING &&
                                currentView.lan.role != LocalSetupLanRole.CLIENT &&
                                currentView.freshDevicePairing != null &&
                                currentView.freshDevicePairing?.readmission == null &&
                                currentView.freshDevicePairing?.retirement == null &&
                                currentView.freshDevicePairing?.stage in setOf(
                                    com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT,
                                    com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage.TARGET_INPUT,
                                ) -> actual.closeFreshDevicePairing()
                            else -> choose(EntryRoute.CHOICE)
                        }
                    }
                }
                EntryRoute.EMPLOYEE -> {
                    val activePresentation by runtime.presentation.collectAsState()
                    LaunchedEffect(activePresentation.language) {
                        if (activePresentation.language != language) updateLanguage(activePresentation.language)
                    }
                    val clientBanner = when {
                        lan?.role != LocalSetupLanRole.CLIENT -> LocalLanConnectionBannerState()
                        lan.status == LocalSetupLanStatus.CONNECTING -> LocalLanConnectionBannerState(
                            LocalLanConnectionBannerStatus.RECONNECTING, lan.endpoint?.address, lan.endpoint?.port)
                        lan.status == LocalSetupLanStatus.UNAVAILABLE -> LocalLanConnectionBannerState(
                            LocalLanConnectionBannerStatus.OFFLINE, lan.endpoint?.address, lan.endpoint?.port)
                        else -> LocalLanConnectionBannerState()
                    }
                    UkkeraApp(runtime, onExitRequest = { choose(EntryRoute.CHOICE) },
                        onLocalSetupRequest = { choose(EntryRoute.SETUP) },
                        onEmployeePolicyRequest = if (localRole == LocalClientRole.MASTER) ({ target ->
                            choose(EntryRoute.SETUP)
                            liveEmployeePolicyTarget = target
                        }) else null,
                        preferredInitialArea = preferredLiveArea,
                        onPreferredInitialAreaConsumed = { preferredLiveArea = null },
                        lanConnectionBanner = clientBanner,
                        onRetryLanReconnect = setupController?.let { ctrl -> { ctrl.recoverLanClient() } },
                        onUpdateMasterEndpoint = setupController?.let { ctrl ->
                            { host, port -> ctrl.recoverLanClientWithEndpoint(LocalSetupLanEndpoint(host, port)) }
                        })
                }
                EntryRoute.TRAINING_EMPLOYEE -> {
                    val trainingRuntime = (application as PosApplication).trainingRuntime
                    val activePresentation by trainingRuntime.presentation.collectAsState()
                    LaunchedEffect(activePresentation.language) {
                        if (activePresentation.language != language) updateLanguage(activePresentation.language)
                    }
                    UkkeraApp(trainingRuntime,
                        onExitRequest = { choose(EntryRoute.CHOICE) },
                        onLocalSetupRequest = { choose(EntryRoute.TRAINING_SETUP) },
                        onEmployeePolicyRequest = if (trainingRole == LocalClientRole.MASTER && trainingSlot != null) ({ target ->
                            choose(EntryRoute.TRAINING_SETUP)
                            trainingEmployeePolicyTarget = target
                        }) else null,
                        preferredInitialArea = preferredTrainingArea,
                        onPreferredInitialAreaConsumed = { preferredTrainingArea = null })
                }
            }
            LocalMasterOperatingNotice(hosting, language)
        }
    }

    override fun onStart() {
        super.onStart()
        visible = true
        if (route != EntryRoute.TRAINING_SETUP && route != EntryRoute.TRAINING_EMPLOYEE) {
            setup.connect() // Existing-only shared startup for the live path.
        }
        reportFileHost = (application as PosApplication).reportFiles.bind(this)
        trainingReportFileHost = (application as PosApplication).trainingReportFiles.bind(this)
        peripheralPermissionHost = (application as PosApplication).peripheralPermissions.bind(
            object : AndroidPeripheralPermissionRequester {
                override fun requestBluetoothConnect() {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        runOnUiThread {
                            if (visible) bluetoothConnectPermissionRequest.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    }
                }
                override fun requestUsbPermission(usbManager: UsbManager, device: UsbDevice) {
                    runOnUiThread {
                        if (visible) {
                            usbManager.requestPermission(
                                device,
                                AndroidPeripheralPermissionBridge.buildUsbPermissionPendingIntent(this@MainActivity),
                            )
                        }
                    }
                }
            },
        )
        if (documentFileHost == null) {
            documentFileHost = (application as PosApplication).documentFiles.bind(this,
                launch = { documentPicker.launch(it) }, onInvalidated = {
                    documentFileHost = null
                    if (route == EntryRoute.EMPLOYEE) runtime.lock(runtime.navigator.token())
                })
        }
        if (trainingDocumentFileHost == null) {
            trainingDocumentFileHost = (application as PosApplication).trainingDocumentFiles.bind(this,
                launch = { documentPicker.launch(it) }, onInvalidated = {
                    trainingDocumentFileHost = null
                    if (route == EntryRoute.TRAINING_EMPLOYEE) {
                        val training = (application as PosApplication).trainingRuntime
                        training.lock(training.navigator.token())
                    }
                })
        }
        if (pairingDocumentHost == null) {
            pairingDocumentHost = (application as PosApplication).pairingDocuments.bind(this,
                launch = { pairingDocumentPicker.launch(it) }, onInvalidated = {
                    pairingDocumentHost = null
                    setup.controller.value?.lockPresentation()
                })
        }
    }

    override fun onResume() {
        super.onResume()
        lanPermissionGranted = AndroidLocalNetworkPermission.isGranted(this)
        setup.controller.value?.probeLanClientLiveness()
        documentFileHost?.onResume()
        trainingDocumentFileHost?.onResume()
        pairingDocumentHost?.onResume()
    }

    override fun onPause() {
        documentFileHost?.onPause()
        trainingDocumentFileHost?.onPause()
        pairingDocumentHost?.onPause()
        PosDiag.flushNow()
        super.onPause()
    }

    override fun onUserLeaveHint() {
        documentFileHost?.onUserLeaving()
        trainingDocumentFileHost?.onUserLeaving()
        pairingDocumentHost?.onUserLeaving()
        super.onUserLeaveHint()
    }

    override fun onStop() {
        val changingConfigurations = isChangingConfigurations
        if (!changingConfigurations) {
            liveEmployeePolicyTarget = null
            trainingEmployeePolicyTarget = null
            preferredLiveArea = null
            preferredTrainingArea = null
        }
        visible = false
        if (!changingConfigurations) {
            setup.disconnect() // presentation/client attachment only, not the native setup lifetime
        }
        reportFileHost?.close()
        reportFileHost = null
        trainingReportFileHost?.close()
        trainingReportFileHost = null
        peripheralPermissionHost?.close()
        peripheralPermissionHost = null
        // Only one actually launched native document picker can suspend this Activity's
        // presentation. No protected native read/write occurs until it is resumed and the
        // exact original shared session is current; unrelated stops retain the lock rule.
        val returningFromDocumentPicker = documentFileHost?.stopForPicker() == true
        val returningFromTrainingDocumentPicker = trainingDocumentFileHost?.stopForPicker() == true
        if (!returningFromDocumentPicker) {
            documentFileHost?.close()
            documentFileHost = null
        }
        if (!returningFromTrainingDocumentPicker) {
            trainingDocumentFileHost?.close()
            trainingDocumentFileHost = null
        }
        // Setup remains locked/detached above. Only the matching picker binding survives;
        // its resumed DATA result still requires explicit shared review and later action.
        if (pairingDocumentHost?.stopForPicker() != true) {
            pairingDocumentHost?.close()
            pairingDocumentHost = null
        }
        // Hide private UI on leaving the foreground (never on configuration changes such as
        // rotation or plugging in a USB/BT HID barcode scanner); no branch service lifetime is tied to this.
        // Retained credentials are revocation-only after detach; backgrounding is not a claimed
        // master logout and never deletes the separate durable pending business journal.
        if (!changingConfigurations) {
            if (route == EntryRoute.EMPLOYEE && !returningFromDocumentPicker) runtime.lock(runtime.navigator.token())
            if (route == EntryRoute.TRAINING_SETUP) {
                trainingSlot?.let { (application as PosApplication).lockTrainingPresentation(it) }
            }
            if (route == EntryRoute.TRAINING_EMPLOYEE && !returningFromTrainingDocumentPicker) {
                val training = (application as PosApplication).trainingRuntime
                training.lock(training.navigator.token())
            }
        }
        PosDiag.info(
            component = "android.activity",
            event = "activity_stop",
            fields = mapOf("route" to route.name, "changingConfigurations" to changingConfigurations.toString()),
        )
        PosDiag.flushNow()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("local.entry.route", route.name)
        outState.putString("local.entry.language", language.name)
        outState.putString("local.entry.training.slot", trainingSlot?.name)
        super.onSaveInstanceState(outState)
    }

    private fun selectTraining(slot: LocalTrainingCompositionSlot) {
        if (trainingSwitching) return
        trainingSwitching = true
        trainingScope.launch {
            try {
                val pending: List<Deferred<Unit>> =
                    (application as PosApplication).retireTrainingSetups(except = slot)
                var confirmed = true
                pending.forEach { deferred ->
                    val awaited = runCatching { deferred.await() }
                    val error = awaited.exceptionOrNull()
                    if (error is CancellationException) throw error
                    if (error != null) confirmed = false
                }
                if (!confirmed) { choose(EntryRoute.CHOICE); return@launch }
                trainingSlot = slot
                choose(EntryRoute.TRAINING_SETUP)
            } finally {
                trainingSwitching = false
            }
        }
    }

    private fun updateLanguage(next: AppLanguage) {
        language = next
        (application as PosApplication).syncLanguageIfInitialized(next)
    }

    private fun syncLanguageForRoute(targetRoute: EntryRoute, targetLanguage: AppLanguage) {
        val app = application as PosApplication
        app.syncLanguageIfInitialized(targetLanguage)
        when (targetRoute) {
            EntryRoute.EMPLOYEE -> app.runtime.changeLanguage(targetLanguage)
            EntryRoute.TRAINING_EMPLOYEE -> app.trainingRuntime.changeLanguage(targetLanguage)
            else -> Unit
        }
    }

    private fun choose(next: EntryRoute) {
        liveEmployeePolicyTarget = null
        trainingEmployeePolicyTarget = null
        if (next != EntryRoute.EMPLOYEE) preferredLiveArea = null
        if (next != EntryRoute.TRAINING_EMPLOYEE) preferredTrainingArea = null
        if (route == EntryRoute.SETUP && next != EntryRoute.SETUP) setup.controller.value?.lockPresentation()
        if (route == EntryRoute.TRAINING_SETUP && next != EntryRoute.TRAINING_SETUP) {
            trainingSlot?.let { (application as PosApplication).lockTrainingPresentation(it) }
        }
        if (route == EntryRoute.EMPLOYEE && next != EntryRoute.EMPLOYEE) {
            val runtimeLanguage = runtime.presentation.value.language
            if (runtimeLanguage != language) updateLanguage(runtimeLanguage)
            runtime.lock(runtime.navigator.token())
        }
        if (route == EntryRoute.TRAINING_EMPLOYEE && next != EntryRoute.TRAINING_EMPLOYEE) {
            val trainingRuntime = (application as PosApplication).trainingRuntime
            val runtimeLanguage = trainingRuntime.presentation.value.language
            if (runtimeLanguage != language) updateLanguage(runtimeLanguage)
            trainingRuntime.lock(trainingRuntime.navigator.token())
        }
        syncLanguageForRoute(next, language)
        PosDiag.info(
            component = "android.activity",
            event = "route_changed",
            fields = mapOf("from" to route.name, "to" to next.name),
        )
        route = next
        if (visible) {
            if (next == EntryRoute.TRAINING_SETUP || next == EntryRoute.TRAINING_EMPLOYEE) setup.disconnect()
            else setup.connect()
        }
    }

    override fun onDestroy() {
        reportFileHost?.close()
        reportFileHost = null
        trainingReportFileHost?.close()
        trainingReportFileHost = null
        peripheralPermissionHost?.close()
        peripheralPermissionHost = null
        documentFileHost?.close()
        documentFileHost = null
        trainingDocumentFileHost?.close()
        trainingDocumentFileHost = null
        pairingDocumentHost?.close()
        pairingDocumentHost = null
        setup.close()
        trainingScope.cancel()
        super.onDestroy()
    }
}
