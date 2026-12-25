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
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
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
import com.ukkera.pos.security.MacDesktopFiles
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path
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
    private class Console(
        val slot: LocalTrainingCompositionSlot?,
        val coordinator: LocalSetupCoordinator,
        val server: DesktopSetupIpcServer,
    )
    private val consolesLock = Any()
    private val consoles = mutableListOf<Console>()

    private fun observeConsoleRetirement(
        slot: LocalTrainingCompositionSlot?,
        coordinator: LocalSetupCoordinator,
        serverRef: AtomicReference<DesktopSetupIpcServer?>,
        completion: Deferred<Unit>,
    ) {
        val label = slot?.name ?: "LIVE"
        com.ukkera.pos.diagnostics.PosDiag.info(
            component = "desktop.service",
            event = "console_retiring",
            fields = mapOf("slot" to label),
        )
        completion.invokeOnCompletion { failure ->
            val srv = serverRef.get()
            if (srv != null) {
                runCatching { srv.close() }
                scope.launch(Dispatchers.IO) { runCatching { srv.closeAndJoin() } }
            }
            if (failure == null) {
                synchronized(consolesLock) {
                    consoles.removeAll { it.coordinator === coordinator }
                }
            } else {
                DesktopSelfOwnedMasterDiagnostics.warn(
                    "Desktop setup console retirement unconfirmed for $label: ${failure::class.simpleName}",
                )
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
        ), slot, headCustody)
        val serverRef = AtomicReference<DesktopSetupIpcServer?>(null)
        val coordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = LocalMasterLaunchRecord(storages.launch),
            lanLaunchRecord = LocalLanLaunchRecord(storages.lanLaunch),
            execution = DesktopLocalSetupExecution(),
            beforeRetirement = { retiringCoordinator, completion ->
                observeConsoleRetirement(slot, retiringCoordinator, serverRef, completion)
            },
            beforeClientHosting = {},
            deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
            freshDevicePairingIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster),
            pairingDocuments = documents,
            lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
            stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
            headCustody = headCustody,
        )
        val server = DesktopSetupIpcServer(
            controller = coordinator,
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
                try { coordinator.reopenRetainedMaster() }
                catch (failure: Throwable) { connection.close(); throw failure }
            }
        }
        server.serve(selected)
        return Console(slot, coordinator, server).also { console ->
            synchronized(consolesLock) { consoles += console }
        }
    }

    @Synchronized fun start() {
        check(synchronized(consolesLock) { consoles.isEmpty() })
        val live = startConsole(null)
        live.coordinator.reopenRetainedMaster()
        for (slot in LocalTrainingCompositionSlot.entries) {
            runCatching { startConsole(slot) }.onFailure {
                DesktopSelfOwnedMasterDiagnostics.warn("Training setup console unavailable for ${slot.name}")
            }
        }
        // Scheduled backups & idle 90-day storage maintenance: due checks only via operational Master.
        scope.launch {
            while (isActive) {
                delay(SCHEDULE_CHECK_MILLIS)
                val currentLive = synchronized(consolesLock) { consoles.firstOrNull { it.slot == null } } ?: break
                runCatching { currentLive.coordinator.runScheduledMasterBackup() }
                    .onFailure { failure ->
                        if (failure is CancellationException) throw failure
                        PosDiag.warn("desktop.master.scheduler", "scheduled_backup_failed", error = failure)
                    }
                runCatching { currentLive.coordinator.runScheduledStorageMaintenance() }
                    .onFailure { failure ->
                        if (failure is CancellationException) throw failure
                        PosDiag.warn("desktop.master.scheduler", "scheduled_maintenance_failed", error = failure)
                    }
            }
        }
    }

    /** Ordinary service stop: unintentional retirement (never an authenticated product STOP). */
    @Synchronized fun stop(timeoutMillis: Long = 25_000L): DesktopMasterStopOutcome {
        return try {
            val activeConsoles = synchronized(consolesLock) { consoles.toList() }
            val targets = activeConsoles.map { console ->
                DesktopStopConsoleTarget(
                    lockPresentation = { console.coordinator.lockPresentation() },
                    closeAndJoinIpc = { console.server.closeAndJoin() },
                    requestRetirement = { console.coordinator.requestRetirement() },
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
            scope.cancel()
        }
    }

    companion object {
        private const val SCHEDULE_CHECK_MILLIS = 15L * 60 * 1000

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

        private fun runPosixHost(host: DesktopMasterServiceHost): Int {
            val stopped = java.util.concurrent.CountDownLatch(1)
            val outcome = AtomicReference<DesktopMasterStopOutcome?>(null)
            Runtime.getRuntime().addShutdownHook(Thread {
                val stopOutcome = runCatching { host.stop() }.getOrElse {
                    DesktopMasterStopOutcome.Failed(it::class.simpleName ?: "StopException")
                }
                outcome.set(stopOutcome)
                stopped.countDown()
                if (stopOutcome !is DesktopMasterStopOutcome.Confirmed) {
                    runCatching { System.err.flush() }
                    runCatching { System.out.flush() }
                    Runtime.getRuntime().halt(stopOutcome.serviceExitCode)
                }
            })
            host.start()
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
