package com.ukkera.pos.desktop

import com.sun.jna.Platform
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopMasterBackups
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopSetupStorages
import com.ukkera.pos.app.gateway.setup.LocalDeviceAdmissionIntents
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalFreshDevicePairingIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalLanLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalMasterMaintenanceScheduler
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.gateway.setup.SwappableLocalSetupController
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcDocuments
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcEndpoint
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcServer
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupUnixIpc
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.DesktopMasterBackupCustody
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopMasterServiceDirectories
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.LinuxDesktopFiles
import com.ukkera.pos.security.LinuxSecureIdentityStore
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.MacMasterKeychainSelection
import com.ukkera.pos.security.SelfOwnedInstalledIdentityTargetV2
import com.ukkera.pos.security.WindowsDpapiSecureIdentityStore
import dev.p2pkit.core.security.JvmSecureIdentityStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Observed retirement outcome reported to the Windows SCM / macOS LaunchAgent supervisor. */
internal sealed interface DesktopMasterStopOutcome {
    val serviceExitCode: Int

    data object Confirmed : DesktopMasterStopOutcome {
        override val serviceExitCode: Int = 0
    }

    data class TimedOut(val remainingConsoles: Int) : DesktopMasterStopOutcome {
        override val serviceExitCode: Int = 5
    }

    data class Failed(val detail: String) : DesktopMasterStopOutcome {
        override val serviceExitCode: Int = 6
    }
}

internal class DesktopStopConsoleTarget(
    val lockPresentation: () -> Unit,
    val closeAndJoinIpc: suspend () -> Unit,
    val requestRetirement: () -> Deferred<Unit>,
)

internal suspend fun stopDesktopConsoles(
    consoles: List<DesktopStopConsoleTarget>,
    timeoutMillis: Long,
): DesktopMasterStopOutcome {
    val failures = mutableListOf<String>()
    for ((index, console) in consoles.withIndex()) {
        try {
            console.lockPresentation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            failures += "lock#$index:${failure::class.simpleName}"
        }
    }
    val deadlineNanos = System.nanoTime() + (timeoutMillis.coerceAtLeast(1L) * 1_000_000L)
    var remainingIpc = consoles.size
    val ipcFinished = withTimeoutOrNull(timeoutMillis.coerceAtLeast(1L)) {
        for ((index, console) in consoles.withIndex()) {
            try {
                console.closeAndJoinIpc()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                failures += "ipc#$index:${failure::class.simpleName}"
            } finally {
                remainingIpc--
            }
        }
        true
    }
    val remainingMillis = ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(1L)
    val retirementOutcome = awaitDesktopConsoleRetirements(
        requestRetirements = consoles.map { console -> console.requestRetirement },
        timeoutMillis = remainingMillis,
    )
    return when {
        ipcFinished == null -> DesktopMasterStopOutcome.TimedOut(
            remainingIpc.coerceAtLeast(1) + ((retirementOutcome as? DesktopMasterStopOutcome.TimedOut)?.remainingConsoles ?: 0),
        )
        retirementOutcome !is DesktopMasterStopOutcome.Confirmed -> retirementOutcome
        failures.isNotEmpty() -> DesktopMasterStopOutcome.Failed(failures.joinToString(","))
        else -> DesktopMasterStopOutcome.Confirmed
    }
}

internal suspend fun awaitDesktopConsoleRetirements(
    requestRetirements: List<() -> Deferred<Unit>>,
    timeoutMillis: Long,
): DesktopMasterStopOutcome {
    val failures = mutableListOf<String>()
    val pending = mutableListOf<Deferred<Unit>>()
    for ((index, request) in requestRetirements.withIndex()) {
        try {
            pending += request()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            failures += "console#$index:${failure::class.simpleName}"
        }
    }
    var remaining = pending.size
    val finished = withTimeoutOrNull(timeoutMillis) {
        for ((index, deferred) in pending.withIndex()) {
            try {
                deferred.await()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                failures += "await#$index:${failure::class.simpleName}"
            } finally {
                remaining--
            }
        }
        true
    }
    return when {
        finished == null -> DesktopMasterStopOutcome.TimedOut(remaining.coerceAtLeast(1))
        failures.isNotEmpty() -> DesktopMasterStopOutcome.Failed(failures.joinToString(","))
        else -> DesktopMasterStopOutcome.Confirmed
    }
}

/**
 * The OS-supervised Master service serves this package's independently rooted Live and
 * training consoles. Live reopens at service startup. Each training slot reopens when
 * its own console is selected from the installed UI.
 */
internal class DesktopMasterServiceHost private constructor(
    private val service: SelfOwnedInstalledIdentityTargetV2,
    private val identityStore: () -> JvmSecureIdentityStore,
    private val endpoint: (LocalTrainingCompositionSlot?) -> DesktopSetupIpcEndpoint,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var maintenanceScheduler: LocalMasterMaintenanceScheduler? = null

    private class Console(
        val slot: LocalTrainingCompositionSlot?,
        val controller: SwappableLocalSetupController<LocalSetupCoordinator>,
        val server: DesktopSetupIpcServer,
    )
    private val consolesLock = Any()
    private val consoles = mutableListOf<Console>()
    @Volatile
    private var stopping: Boolean = false

    private fun observeConsoleRetirement(
        slot: LocalTrainingCompositionSlot?,
        coordinator: LocalSetupCoordinator,
        launchRecord: LocalMasterLaunchRecord,
        controllerRef: AtomicReference<SwappableLocalSetupController<LocalSetupCoordinator>?>,
        createReplacement: () -> LocalSetupCoordinator,
        serverRef: AtomicReference<DesktopSetupIpcServer?>,
        completion: Deferred<Unit>,
    ) {
        val label = slot?.name ?: "LIVE"
        PosDiag.info(
            component = "desktop.service",
            event = "console_retiring",
            fields = mapOf("slot" to label),
        )
        completion.invokeOnCompletion { failure ->
            if (stopping) {
                if (failure == null) {
                    synchronized(consolesLock) {
                        consoles.removeAll { it.controller.current === coordinator }
                    }
                } else {
                    DesktopSelfOwnedMasterDiagnostics.warn(
                        "Desktop setup console retirement unconfirmed during service stop for $label: ${failure::class.simpleName}",
                    )
                }
                return@invokeOnCompletion
            }
            if (failure != null) {
                DesktopSelfOwnedMasterDiagnostics.warn(
                    "Desktop setup console retirement unconfirmed for $label: ${failure::class.simpleName}",
                )
                return@invokeOnCompletion
            }
            val proxy = controllerRef.get()
            val stoppedByLifecycle = runCatching {
                launchRecord.read() == LocalMasterLaunchRecord.Read.Stopped
            }.onFailure { err ->
                DesktopSelfOwnedMasterDiagnostics.warn(
                    "Failed reading launch record during retirement for $label: ${err::class.simpleName}",
                )
            }.getOrDefault(false)
            if (proxy != null && stoppedByLifecycle) {
                // Authenticated STOP completed cleanly: keep the IPC endpoint alive and hot-swap
                // a fresh stopped-state coordinator so the Desktop UI immediately shows
                // lifecycleStopped = true with Restore and Resume actions (#858 F-03).
                val replacement = runCatching { createReplacement() }.onFailure { err ->
                    DesktopSelfOwnedMasterDiagnostics.warn(
                        "Failed creating stopped-state replacement coordinator for $label: ${err::class.simpleName}",
                    )
                }.getOrNull()
                if (replacement != null) {
                    val installed = synchronized(consolesLock) {
                        if (!stopping && consoles.any { it.controller === proxy }) {
                            proxy.swap(expected = coordinator, replacement = replacement)
                        } else {
                            false
                        }
                    }
                    if (installed) {
                        PosDiag.info(
                            component = "desktop.service",
                            event = "console_replaced_after_stop",
                            fields = mapOf("slot" to label),
                        )
                        replacement.reopenRetainedMaster()
                        return@invokeOnCompletion
                    } else {
                        runCatching { replacement.requestRetirement() }
                        return@invokeOnCompletion
                    }
                }
            }
            val srv = serverRef.get()
            if (srv != null) {
                runCatching { srv.close() }
                scope.launch(Dispatchers.IO) {
                    try {
                        srv.closeAndJoin()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DesktopSelfOwnedMasterDiagnostics.warn(
                            "Failed closing desktop setup IPC server for $label: ${failure::class.simpleName}",
                        )
                    }
                }
            }
            synchronized(consolesLock) {
                consoles.removeAll { it.controller === proxy || it.controller.current === coordinator }
            }
        }
    }

    private fun startConsole(slot: LocalTrainingCompositionSlot?): Console {
        val documents = DesktopSetupIpcDocuments()
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val root = if (slot == null) DesktopMasterServiceDirectories.setup(service)
            else DesktopMasterServiceDirectories.setupTraining(service, slot)
        val storages = DesktopSetupStorages(root)
        val headCustody = com.ukkera.pos.app.gateway.setup.FileLocalMasterHeadCustody(
            root.resolve("master-head-custody.dat").toFile(),
        )
        val services = DesktopMasterSetupNativeServices(DesktopMasterSetupPlatform(
            openProvisioner = { originalOnly ->
                when {
                    slot != null && originalOnly -> DesktopSelfOwnedEnrollmentSource.openTrainingOriginal(service, slot)
                    slot != null -> DesktopSelfOwnedEnrollmentSource.openTraining(service, slot)
                    originalOnly -> DesktopSelfOwnedEnrollmentSource.openOriginal(service)
                    else -> DesktopSelfOwnedEnrollmentSource.open(service)
                }
            },
            openTarget = { preparation ->
                when {
                    slot != null && preparation -> DesktopSelfOwnedInstallationOwner.prepareTraining(service, slot)
                    slot != null -> DesktopSelfOwnedInstallationOwner.openTraining(service, slot)
                    preparation -> DesktopSelfOwnedInstallationOwner.prepareOriginal(service)
                    else -> DesktopSelfOwnedInstallationOwner.openOriginal(service)
                }
            },
            factory = factory,
            identityStore = identityStore,
            // Same-device original Client over the service's own custody (never the UI-process stores).
            clientJournals = {
                val custody = if (slot == null) DesktopMasterClientJournalCustody.open(service)
                    else DesktopMasterClientJournalCustody.openTraining(service, slot)
                DesktopClientJournalStorages.masterService(custody)
            },
            // Encrypted full-state archives in the service's own owner-only custody and OS recovery key.
            masterBackups = {
                val custody = if (slot == null) DesktopMasterBackupCustody.open(service)
                    else DesktopMasterBackupCustody.openTraining(service, slot)
                DesktopMasterBackups.open(custody)
            },
            inspectRoleState = {
                val diskState = DesktopSelfOwnedInstallationOwner.inspectLocalMasterDiskState(service, slot)
                when {
                    diskState == DesktopSelfOwnedInstallationOwner.LocalMasterDiskState.ACTIVE_MASTER ||
                        runCatching { headCustody.hasHeadCustody() }.getOrDefault(false) ->
                        com.ukkera.pos.app.setup.LocalSetupExistingRoleState.ACTIVE_MASTER
                    diskState == DesktopSelfOwnedInstallationOwner.LocalMasterDiskState.INCOMPLETE_MASTER ->
                        com.ukkera.pos.app.setup.LocalSetupExistingRoleState.INCOMPLETE_MASTER
                    else -> com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE
                }
            },
            resetRole = { allowActive ->
                if (!allowActive && runCatching { headCustody.hasHeadCustody() }.getOrDefault(false)) {
                    false
                } else {
                    val diskReset = DesktopSelfOwnedInstallationOwner.resetLocalMasterDiskState(service, slot, allowActive)
                    if (diskReset) {
                        runCatching { headCustody.clear() }
                        listOf(
                            "ukkera.employee-enrollment-setup-ui.v1",
                            "ukkera.original-device-admission-setup-ui.v1",
                            "ukkera.fresh-device-pairing-target-setup-ui.v1",
                            "ukkera.fresh-device-pairing-master-setup-ui.v1",
                            "ukkera.local-master-launch.v1",
                            "ukkera.local-lan-launch.v1",
                            "ukkera.local-master-lifecycle-intent.v1",
                            "ukkera.local-master-stop-binding.v1",
                            "master-head-custody.dat",
                        ).forEach { name ->
                            runCatching { root.resolve(name).toFile().deleteRecursively() }
                        }
                    }
                    diskReset
                }
            },
        ), slot, headCustody)
        val launchRecord = LocalMasterLaunchRecord(storages.launch)
        val serverRef = AtomicReference<DesktopSetupIpcServer?>(null)
        val controllerRef = AtomicReference<SwappableLocalSetupController<LocalSetupCoordinator>?>(null)
        fun createCoordinator(): LocalSetupCoordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = launchRecord,
            lanLaunchRecord = LocalLanLaunchRecord(storages.lanLaunch),
            execution = DesktopLocalSetupExecution(),
            beforeRetirement = { retiringCoordinator, completion ->
                observeConsoleRetirement(
                    slot = slot,
                    coordinator = retiringCoordinator,
                    launchRecord = launchRecord,
                    controllerRef = controllerRef,
                    createReplacement = ::createCoordinator,
                    serverRef = serverRef,
                    completion = completion,
                )
            },
            beforeClientHosting = {},
            deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
            freshDevicePairingIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster),
            pairingDocuments = documents,
            lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
            stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
            headCustody = headCustody,
        )
        val controllerProxy = SwappableLocalSetupController(createCoordinator(), scope)
        controllerRef.set(controllerProxy)
        val server = DesktopSetupIpcServer(
            controller = controllerProxy,
            documents = documents,
            scope = scope,
            employeeGateway = services.localClient,
            onUnexpectedSessionFailure = { failure ->
                DesktopSelfOwnedMasterDiagnostics.warn("Desktop setup IPC session failed: ${failure::class.simpleName}")
            },
        )
        serverRef.set(server)
        val listener = endpoint(slot)
        // An authenticated peer reaches the training endpoint only after explicitly
        // selecting this slot. Trigger its existing-only reopen on that connection.
        val selected = if (slot == null) listener else object : DesktopSetupIpcEndpoint by listener {
            override fun accept() = listener.accept().also { connection ->
                try { controllerProxy.current.reopenRetainedMaster() }
                catch (failure: Throwable) { connection.close(); throw failure }
            }
        }
        server.serve(selected)
        return Console(slot, controllerProxy, server).also { console ->
            synchronized(consolesLock) { consoles += console }
        }
    }

    @Synchronized fun start() {
        check(synchronized(consolesLock) { consoles.isEmpty() })
        try {
            val live = startConsole(null)
            live.controller.current.reopenRetainedMaster()
            for (slot in LocalTrainingCompositionSlot.entries) {
                runCatching { startConsole(slot) }.onFailure {
                    DesktopSelfOwnedMasterDiagnostics.warn("Training setup console unavailable for ${slot.name}")
                }
            }
            // Scheduled backups & idle 90-day storage maintenance: due checks only via operational Master.
            maintenanceScheduler = LocalMasterMaintenanceScheduler(
                scope = scope,
                diagComponent = "desktop.master.scheduler",
                shouldRun = {
                    !stopping && synchronized(consolesLock) { consoles.any { it.slot == null } }
                },
                runBackup = {
                    synchronized(consolesLock) { consoles.firstOrNull { it.slot == null } }
                        ?.controller?.current?.runScheduledMasterBackup()
                },
                runMaintenance = {
                    synchronized(consolesLock) { consoles.firstOrNull { it.slot == null } }
                        ?.controller?.current?.runScheduledStorageMaintenance()
                },
            ).also { it.start() }
        } catch (failure: Throwable) {
            runCatching { stop(timeoutMillis = 5_000L) }
                .onFailure { PosDiag.warn("desktop.service", "partial_start_cleanup_failed", error = it) }
            throw failure
        }
    }

    /** Ordinary service stop: unintentional retirement (never an authenticated product STOP). */
    @Synchronized fun stop(timeoutMillis: Long = 25_000L): DesktopMasterStopOutcome {
        maintenanceScheduler?.stop()
        maintenanceScheduler = null
        val activeConsoles = synchronized(consolesLock) {
            stopping = true
            consoles.toList()
        }
        return try {
            val targets = activeConsoles.map { console ->
                DesktopStopConsoleTarget(
                    lockPresentation = { console.controller.current.lockPresentation() },
                    closeAndJoinIpc = { console.server.closeAndJoin() },
                    requestRetirement = { console.controller.current.requestRetirement() },
                )
            }
            val finalOutcome = runBlocking {
                stopDesktopConsoles(targets, timeoutMillis = timeoutMillis)
            }
            if (finalOutcome !is DesktopMasterStopOutcome.Confirmed) {
                DesktopSelfOwnedMasterDiagnostics.warn("Desktop Master retirement did not confirm cleanly: $finalOutcome")
            }
            finalOutcome
        } finally {
            activeConsoles.forEach { it.controller.stopForwarding() }
            scope.cancel()
        }
    }

    companion object {
        /** Fails closed (throws) unless this process is the packaged service with observed identity. */
        fun windows(): DesktopMasterServiceHost {
            val identity = DesktopWindowsServiceIdentity.current().target()
            DesktopWindowsConsolePeerAccess.grant(identity)
            val family = identity.packageFamilyName
            return DesktopMasterServiceHost(identity,
                identityStore = { WindowsDpapiSecureIdentityStore.open() },
                endpoint = { slot -> DesktopSetupWindowsPipe.listen(expectedClientFamily = family, slot = slot) })
        }

        /** macOS: the same signed app launched by its per-user LaunchAgent. */
        fun mac(): DesktopMasterServiceHost {
            // Expected identity from the signing build; the running signature must match it exactly.
            val identity = DesktopMacServiceIdentity.configured().getOrThrow()
            return DesktopMasterServiceHost(identity,
                identityStore = { MacMasterKeychainSelection.openIdentityStore() },
                endpoint = { slot -> DesktopSetupUnixIpc.listen(macConsoleDirectory(slot)) })
        }

        /**
         * The per-user console directory both the LaunchAgent and the UI resolve (owner-only 0700).
         * Kept short under `~/Library/Caches/ukkera-pos-ipc/m<suffix>` so `setup.sock` stays well
         * under Darwin's 104-byte `sockaddr_un.sun_path` limit even for long macOS usernames.
         */
        fun macConsoleDirectory(slot: LocalTrainingCompositionSlot? = null): Path =
            Path.of(checkNotNull(System.getProperty("user.home")), "Library", "Caches", "ukkera-pos-ipc",
                "m" + desktopMasterConsoleSuffix(slot)).toAbsolutePath().normalize()

        /** Runs the macOS service mode until the LaunchAgent terminates the process. */
        fun runMac(): Int {
            if (!Platform.isMac()) return 3
            val host = runCatching { mac() }.getOrElse { failure ->
                com.ukkera.pos.diagnostics.PosDiag.error("desktop.service", "mac_host_init_failed", error = failure)
                return 4
            }
            return runPosixHost(host)
        }

        /** Linux: the per-user Master service launched by `systemd --user` or background supervisor. */
        fun linux(): DesktopMasterServiceHost {
            val identity = LinuxDesktopFiles.observeOwnServiceIdentity()
            return DesktopMasterServiceHost(identity,
                identityStore = { LinuxSecureIdentityStore.openMaster() },
                endpoint = { slot -> DesktopSetupUnixIpc.listen(linuxConsoleDirectory(slot)) })
        }

        /** The per-user console directory both the Linux Master service and UI resolve (prefers `$XDG_RUNTIME_DIR`). */
        fun linuxConsoleDirectory(slot: LocalTrainingCompositionSlot? = null): Path =
            LinuxDesktopFiles.runtimeDirectory().resolve("master-console" + desktopMasterConsoleSuffix(slot))

        /** Runs the Linux service mode until SIGTERM/SIGINT terminates the process. */
        fun runLinux(): Int {
            if (!Platform.isLinux()) return 3
            val host = runCatching { linux() }.getOrElse { failure ->
                com.ukkera.pos.diagnostics.PosDiag.error("desktop.service", "linux_host_init_failed", error = failure)
                return 4
            }
            return runPosixHost(host)
        }

        private val posixShutdownInProgress = AtomicBoolean(false)

        internal fun isPosixShutdownInProgress(): Boolean = posixShutdownInProgress.get()

        private fun runPosixHost(host: DesktopMasterServiceHost): Int {
            val stopped = java.util.concurrent.CountDownLatch(1)
            val outcome = AtomicReference<DesktopMasterStopOutcome?>(null)
            host.start()
            val shutdownHook = Thread({
                posixShutdownInProgress.set(true)
                val stopOutcome = runCatching { host.stop() }.getOrElse {
                    DesktopMasterStopOutcome.Failed(it::class.simpleName ?: "StopException")
                }
                DesktopLinuxServiceAgent.clearCurrentServicePidIfMatching()
                outcome.set(stopOutcome)
                stopped.countDown()
                runCatching { PosDiag.flushBlockingForTest() }
                if (stopOutcome !is DesktopMasterStopOutcome.Confirmed) {
                    runCatching {
                        PosDiag.flushFatalBeforeHalt(
                            message = "POSIX Master service stop unconfirmed: $stopOutcome",
                            component = "desktop.service",
                            event = "posix_stop_halt",
                            fields = mapOf("exitCode" to stopOutcome.serviceExitCode.toString()),
                        )
                    }
                    runCatching { System.err.flush() }
                    runCatching { System.out.flush() }
                    Runtime.getRuntime().halt(stopOutcome.serviceExitCode)
                }
            }, "ukkera-pos-service-shutdown")
            try {
                Runtime.getRuntime().addShutdownHook(shutdownHook)
            } catch (_: IllegalStateException) {
                // JVM shutdown already began between host.start() and hook registration.
                posixShutdownInProgress.set(true)
                val stopOutcome = runCatching { host.stop() }.getOrElse {
                    DesktopMasterStopOutcome.Failed(it::class.simpleName ?: "StopException")
                }
                DesktopLinuxServiceAgent.clearCurrentServicePidIfMatching()
                runCatching { PosDiag.flushBlockingForTest() }
                return stopOutcome.serviceExitCode
            }
            DesktopLinuxServiceAgent.recordCurrentServicePidIfDirectFallback()
            stopped.await()
            return outcome.get()?.serviceExitCode ?: 0
        }
    }
}

internal fun desktopMasterConsoleSuffix(slot: LocalTrainingCompositionSlot?): String = when (slot) {
    null -> ""
    LocalTrainingCompositionSlot.TRAINING_1 -> ".t1"
    LocalTrainingCompositionSlot.TRAINING_2 -> ".t2"
}
