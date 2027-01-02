package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalEmployeeEnrollmentPhase
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterLifecycleAction
import com.ukkera.pos.security.LocalMasterLifecycleDenial
import com.ukkera.pos.security.LocalMasterLifecycleIntent
import com.ukkera.pos.security.LocalMasterLifecycleReceipt
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalMasterLifecycleResult
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Owns Master authenticated STOP/RESUME lifecycle transitions, durable STOP binding & intent
 * reconciliation, retained Master/LAN Client reopen, cohost original-client attachment,
 * employee cohost journal reopening, and launch refusal for [LocalSetupCoordinator].
 */
internal class SetupMasterLifecycleCoordinator(private val host: SetupCoordinatorHost) {

    private class UnsupportedStopBinding : RuntimeException()

    /**
     * Explicit current-authority intentional STOP. The protected lifecycle audit commits before
     * the existing STOP hint/close path is entered; a denied/unavailable action changes no
     * launch hint and closes nothing. The single cached physical retirement remains in
     * [LocalSetupCoordinator.requestRetirement].
     */
    fun authenticateAndStopLocalMaster(login: String, password: CharArray) {
        try {
            host.start(LocalSetupWork.AUTHENTICATING_LOCAL_MASTER_STOP, SetupCoordinatorConstants.STOP_LIFECYCLE_PHASES) {
                if (host.view.lifecycleStopPending) {
                    val owned = password.copyOf()
                    return@start setupOperation(clear = { owned.fill('\u0000') }) {
                        recoverRetainedStop(LocalLoginIdentifier(login), owned)
                    }
                }
                val target = host.ownership.requireTarget()
                val master = target.master ?: throw SetupOriginalRequired()
                requireOriginal(master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
                val coordinates = target.context.materialAtOpen.coordinates
                val owned = password.copyOf()
                setupOperation(clear = { owned.fill('\u0000') }) {
                    val store = host.lifecycleIntents
                    if (store == null) { host.change { it.copy(problem = LocalSetupProblem.NATIVE_UNAVAILABLE) }; return@setupOperation }
                    val intent = try { retainedLifecycleIntent(coordinates, LocalMasterLifecycleAction.STOP) }
                    catch (_: Throwable) { host.fail(LocalSetupProblem.STATE_UNCERTAIN); return@setupOperation }
                    when (val result = master.authenticateAndApplyLifecycle(LocalLoginIdentifier(login), owned, intent.request)) {
                        is LocalMasterLifecycleResult.Committed -> {
                            if (!matchesLifecycleReceipt(result.receipt, intent, coordinates)) {
                                host.change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }; return@setupOperation
                            }
                            // The exact original/receipt binding must be forced before STOP.
                            try { retainStopBinding(coordinates, intent) } catch (_: Throwable) {
                                host.change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }; return@setupOperation
                            }
                            // An ordinary disposal may already be draining this admitted job.
                            // Its cached close must still retain this committed STOP projection.
                            host.beginRetirement(authenticatedStop = intent)
                            // STOP is the terminal projection. Retire the request identity only
                            // after that durable record is actually observed.
                            if (host.launchRecord.read() == LocalMasterLaunchRecord.Read.Stopped) clearLifecycleIntent(store, intent)
                        }
                        is LocalMasterLifecycleResult.Denied -> host.change { it.copy(problem = lifecycleProblem(result.reason)) }
                        LocalMasterLifecycleResult.Busy -> host.change { it.copy(problem = LocalSetupProblem.BUSY) }
                        LocalMasterLifecycleResult.Unavailable -> host.change { it.copy(problem = LocalSetupProblem.NATIVE_UNAVAILABLE) }
                        LocalMasterLifecycleResult.StorageUncertain -> host.change { it.copy(problem = LocalSetupProblem.STATE_UNCERTAIN) }
                    }
                }
            }
        } finally { password.fill('\u0000') }
    }

    /**
     * Explicit same-original RESUME from a durable STOP. It opens the real installation-only
     * native+Room owner, authenticates the current employee through that same protected
     * security, and commits the lifecycle audit before any RUN clear. Only a confirmed close
     * of that pre-start owner, a forced RUN write/readback and the normal all-coordinate native
     * checks may open the operational endpoint and publish its client.
     */
    fun authenticateAndResumeLocalMaster(login: String, password: CharArray) {
        try {
            host.start(LocalSetupWork.AUTHENTICATING_LOCAL_MASTER_RESUME, SetupCoordinatorConstants.RESUME_LIFECYCLE_PHASES) {
                val owned = password.copyOf()
                setupOperation(clear = { owned.fill('\u0000') }) {
                    if (host.launchRecord.read() != LocalMasterLaunchRecord.Read.Stopped) {
                        host.fail(LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE); return@setupOperation
                    }
                    val owner = host.ownership.acquireTarget(preparation = false) ?: return@setupOperation
                    if (!host.continueWork() || !host.provisioning.readNative(owner)) return@setupOperation
                    val coordinates = owner.context.materialAtOpen.coordinates
                    val stopBinding = try { verifiedStopBinding(coordinates) }
                    catch (_: UnsupportedStopBinding) {
                        host.ownership.closeNativeOwner(owner)
                        if (host.continueWork()) lifecycleResumeFailure(LocalSetupProblem.STOP_BINDING_UNSUPPORTED)
                        return@setupOperation
                    } catch (_: Throwable) {
                        host.ownership.closeNativeOwner(owner)
                        if (host.continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN)
                        return@setupOperation
                    }
                    val intent = if (host.lifecycleIntents == null) null else try {
                        retainedLifecycleIntent(coordinates, LocalMasterLifecycleAction.RESUME)
                    } catch (_: Throwable) { null }
                    if (intent == null) {
                        host.ownership.closeNativeOwner(owner)
                        if (host.continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN)
                        return@setupOperation
                    }
                    // Durable request identity/action/original binding is retained BEFORE the
                    // pre-start owner or authentication can produce any lifecycle side effect.
                    val opened = try { host.services.openInstalledLifecycle(owner.context) }
                    catch (failure: Throwable) { withSetupLock(host.gate) { owner.settleFailedLifecycleAttachment() }; throw failure }
                    when (opened) {
                        is LocalSetupLifecycleOpenResult.Opened -> { owner.attachLifecycle(opened.lifecycle); host.ownership.retainNative(owner) }
                        is LocalSetupLifecycleOpenResult.Unresolved -> {
                            withSetupLock(host.gate) { owner.settleFailedLifecycleAttachment() }
                            host.acquisitionFailure(opened.reason); return@setupOperation
                        }
                    }
                    if (!host.continueWork()) return@setupOperation
                    val result = checkNotNull(owner.lifecycle).authenticateAndApplyLifecycle(LocalLoginIdentifier(login), owned, intent.request)
                    when (result) {
                        is LocalMasterLifecycleResult.Committed -> {
                            if (!matchesLifecycleReceipt(result.receipt, intent, coordinates) ||
                                host.launchRecord.read() != LocalMasterLaunchRecord.Read.Stopped) {
                                host.ownership.closeNativeOwner(owner)
                                if (host.continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN)
                                return@setupOperation
                            }
                            // The pre-start owner must really close before RUN/operational start.
                            host.ownership.closeNativeOwner(owner)
                            if (!host.continueWork()) return@setupOperation
                            try { host.launchRecord.retainRunning(coordinates) } catch (_: Exception) {
                                lifecycleResumeFailure(LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE); return@setupOperation
                            }
                            val running = host.launchRecord.read()
                            if (running !is LocalMasterLaunchRecord.Read.Running || !running.matches(coordinates)) {
                                lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN); return@setupOperation
                            }
                            // Clear the retained intent only after the forced RUN readback.
                            clearLifecycleIntent(host.lifecycleIntents, intent)
                            clearLifecycleIntent(host.stopBindingIntents, stopBinding)
                            host.change { it.copy(lifecycleStopped = false) }
                            if (!host.continueWork()) return@setupOperation
                            host.provisioning.openOriginalInstallation(keepPendingOwner = false, expectedLaunch = running)
                            if (!host.continueWork()) return@setupOperation
                            val target = withSetupLock(host.gate) { host.native as? Target } ?: return@setupOperation
                            val master = target.master ?: return@setupOperation
                            val current = host.launchRecord.read()
                            if (master.mode.value != LocalMasterLifecycleMode.OPERATIONAL || target.localClient != null ||
                                current !is LocalMasterLaunchRecord.Read.Running || !current.matches(target.context.materialAtOpen.coordinates)) {
                                host.change { it.copy(problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD) }; return@setupOperation
                            }
                            host.beforeClientHosting()
                            attachOriginalClient(target, master, LocalOriginalClientJournalAction.REOPEN_EXISTING, automatic = true)
                        }
                        is LocalMasterLifecycleResult.Denied -> { host.ownership.closeNativeOwner(owner); if (host.continueWork()) lifecycleResumeFailure(lifecycleProblem(result.reason)) }
                        LocalMasterLifecycleResult.Busy -> { host.ownership.closeNativeOwner(owner); if (host.continueWork()) lifecycleResumeFailure(LocalSetupProblem.BUSY) }
                        LocalMasterLifecycleResult.Unavailable -> { host.ownership.closeNativeOwner(owner); if (host.continueWork()) lifecycleResumeFailure(LocalSetupProblem.NATIVE_UNAVAILABLE) }
                        LocalMasterLifecycleResult.StorageUncertain -> { host.ownership.closeNativeOwner(owner); if (host.continueWork()) lifecycleResumeFailure(LocalSetupProblem.STATE_UNCERTAIN) }
                    }
                }
            }
        } finally { password.fill('\u0000') }
    }

    private fun lifecycleProblem(reason: LocalMasterLifecycleDenial): LocalSetupProblem = when (reason) {
        LocalMasterLifecycleDenial.AUTHENTICATION_REFUSED -> LocalSetupProblem.AUTHENTICATION_REFUSED
        LocalMasterLifecycleDenial.NOT_AUTHORIZED -> LocalSetupProblem.ORIGINAL_ACTION_REQUIRED
        LocalMasterLifecycleDenial.WRONG_STATE -> LocalSetupProblem.RUNTIME_PUBLICATION_HELD
        LocalMasterLifecycleDenial.IDENTITY_CONFLICT -> LocalSetupProblem.STATE_UNCERTAIN
        LocalMasterLifecycleDenial.SERVICE_BUSY -> LocalSetupProblem.BUSY
    }

    private fun matchesLifecycleReceipt(
        receipt: LocalMasterLifecycleReceipt, intent: LocalMasterLifecycleIntent, coordinates: SelfOwnedAllocationCoordinatesV1,
    ): Boolean = intent.matches(coordinates, intent.request) && receipt.eventId == intent.request.requestId &&
        receipt.action == intent.request.action && receipt.installationId == coordinates.installationId &&
        receipt.coordinatesDigest == intent.coordinatesDigest && receipt.requestDigest == intent.requestDigest

    /** No fresh request ID, creating factory or operational endpoint is used in this path. */
    private suspend fun recoverRetainedStop(login: LocalLoginIdentifier, password: CharArray) {
        val store = host.lifecycleIntents ?: return pendingLifecycleStop(LocalSetupProblem.NATIVE_UNAVAILABLE)
        val read = try { readLifecycleStore(store) }
        catch (_: Throwable) { return pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN) }
        val intent = (read as? LocalMasterLifecycleIntentRead.Retained)?.intent
            ?: return pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN)
        val running = host.launchRecord.read() as? LocalMasterLaunchRecord.Read.Running
            ?: return pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN)
        if (intent.request.action != LocalMasterLifecycleAction.STOP) return pendingLifecycleStop(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
        withSetupLock(host.gate) { host.native }?.let { host.ownership.closeNativeOwner(it) }
        if (!host.continueWork()) return
        val owner = host.ownership.acquireTarget(preparation = false) ?: return
        if (!host.continueWork() || !host.provisioning.readNative(owner)) return
        val coordinates = owner.context.materialAtOpen.coordinates
        if (!running.matches(coordinates) || !intent.matches(coordinates, intent.request)) {
            host.ownership.closeNativeOwner(owner); pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN); return
        }
        val opened = try { host.services.openInstalledLifecycle(owner.context) }
        catch (failure: Throwable) { withSetupLock(host.gate) { owner.settleFailedLifecycleAttachment() }; throw failure }
        when (opened) {
            is LocalSetupLifecycleOpenResult.Opened -> { owner.attachLifecycle(opened.lifecycle); host.ownership.retainNative(owner) }
            is LocalSetupLifecycleOpenResult.Unresolved -> {
                withSetupLock(host.gate) { owner.settleFailedLifecycleAttachment() }
                host.acquisitionFailure(opened.reason); return
            }
        }
        if (!host.continueWork()) return
        val result = checkNotNull(owner.lifecycle).authenticateAndApplyLifecycle(login, password, intent.request)
        if (result is LocalMasterLifecycleResult.Committed) {
            if (!matchesLifecycleReceipt(result.receipt, intent, coordinates) ||
                (host.launchRecord.read() as? LocalMasterLaunchRecord.Read.Running)?.matches(coordinates) != true) {
                host.ownership.closeNativeOwner(owner); pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN); return
            }
            try { retainStopBinding(coordinates, intent) } catch (_: Throwable) {
                host.ownership.closeNativeOwner(owner); pendingLifecycleStop(LocalSetupProblem.STATE_UNCERTAIN); return
            }
            host.beginRetirement(authenticatedStop = intent)
            if (host.launchRecord.read() == LocalMasterLaunchRecord.Read.Stopped) clearLifecycleIntent(store, intent)
            return
        }
        host.ownership.closeNativeOwner(owner)
        if (!host.continueWork()) return
        pendingLifecycleStop(when (result) {
            is LocalMasterLifecycleResult.Denied -> lifecycleProblem(result.reason)
            LocalMasterLifecycleResult.Busy -> LocalSetupProblem.BUSY
            LocalMasterLifecycleResult.Unavailable -> LocalSetupProblem.NATIVE_UNAVAILABLE
            LocalMasterLifecycleResult.StorageUncertain -> LocalSetupProblem.STATE_UNCERTAIN
            is LocalMasterLifecycleResult.Committed -> LocalSetupProblem.STATE_UNCERTAIN
        })
    }

    private fun pendingLifecycleStop(problem: LocalSetupProblem) = host.change {
        LocalSetupView(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, work = it.work, problem = problem, lifecycleStopPending = true)
    }

    /** Ordinary startup observes intent bytes; interrupted-write settlement is explicit only. */
    fun lifecycleAllowsStartup(coordinates: SelfOwnedAllocationCoordinatesV1): Boolean {
        val store = host.lifecycleIntents ?: return true
        val read = try { store.read() } catch (_: Throwable) { LocalMasterLifecycleIntentRead.Unresolved }
        if (read == LocalMasterLifecycleIntentRead.Absent) return true
        if (read is LocalMasterLifecycleIntentRead.Retained && read.intent.matches(coordinates, read.intent.request) &&
            read.intent.request.action == LocalMasterLifecycleAction.RESUME &&
            (host.launchRecord.read() as? LocalMasterLaunchRecord.Read.Running)?.matches(coordinates) == true) {
            // A forced matching RUN is already the terminal projection of this exact request.
            clearLifecycleIntent(store, read.intent)
            return true
        }
        pendingLifecycleStop(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
        return false
    }

    /** A failed resume attempt exposes only the still-durable STOP posture, never a RUN claim. */
    private fun lifecycleResumeFailure(problem: LocalSetupProblem) = host.change {
        LocalSetupView(work = it.work, locked = it.locked, problem = problem, lifecycleStopped = true)
    }

    /**
     * Reads the retained request identity before any auth/dispatch. It reuses the exact same
     * ID/action/original binding after process loss; a stale intent is cleared only when its
     * own terminal launch projection is already durable.
     */
    fun readLifecycleStore(store: LocalMasterLifecycleIntentStore): LocalMasterLifecycleIntentRead =
        when (val read = store.read()) {
            LocalMasterLifecycleIntentRead.Unresolved -> store.settleInterruptedWrite()
            else -> read
        }

    private fun retainedLifecycleIntent(
        coordinates: SelfOwnedAllocationCoordinatesV1, action: LocalMasterLifecycleAction,
    ): LocalMasterLifecycleIntent {
        val store = checkNotNull(host.lifecycleIntents) { "Lifecycle intent storage is unavailable" }
        val retained = when (val read = readLifecycleStore(store)) {
            is LocalMasterLifecycleIntentRead.Retained -> read.intent
            LocalMasterLifecycleIntentRead.Absent -> null
            LocalMasterLifecycleIntentRead.Unresolved -> error("Lifecycle intent is unresolved")
        }
        if (retained != null) {
            check(retained.matches(coordinates, retained.request)) { "The retained lifecycle intent is not bound to this original" }
            val projection = host.launchRecord.read()
            val terminal = when (retained.request.action) {
                LocalMasterLifecycleAction.STOP -> projection == LocalMasterLaunchRecord.Read.Stopped
                LocalMasterLifecycleAction.RESUME -> projection is LocalMasterLaunchRecord.Read.Running &&
                    retained.installationId == coordinates.installationId && projection.matches(coordinates)
            }
            if (terminal) store.clear()
            else { check(retained.request.action == action) { "A different lifecycle intent is already retained" }; return retained }
        }
        return store.retain(LocalMasterLifecycleIntent.create(coordinates, LocalMasterLifecycleRequest(DomainId.random(), action)))
    }

    /** Retirement is attempted only after the caller observed the terminal launch projection. */
    private fun clearLifecycleIntent(store: LocalMasterLifecycleIntentStore?, retained: LocalMasterLifecycleIntent) {
        if (store == null) return
        try {
            val current = readLifecycleStore(store)
            if (current is LocalMasterLifecycleIntentRead.Retained &&
                current.intent.request.requestId == retained.request.requestId &&
                current.intent.request.action == retained.request.action &&
                current.intent.requestDigest == retained.requestDigest) {
                store.clear()
            }
        } catch (_: Throwable) {
            // The launch projection is already terminal. A retained record is reconciled only
            // after re-observing that same projection, never cleared on an uncertain read.
        }
    }

    /** Persist the exact STOP receipt/original binding before the launch STOP is allowed to be written. */
    private fun retainStopBinding(
        coordinates: SelfOwnedAllocationCoordinatesV1, intent: LocalMasterLifecycleIntent,
    ): LocalMasterLifecycleIntent {
        val store = checkNotNull(host.stopBindingIntents) { "STOP binding storage is unavailable" }
        check(intent.request.action == LocalMasterLifecycleAction.STOP && intent.matches(coordinates, intent.request)) {
            "STOP binding intent differs from this original"
        }
        val retained = when (val read = readLifecycleStore(store)) {
            is LocalMasterLifecycleIntentRead.Retained -> read.intent
            LocalMasterLifecycleIntentRead.Absent -> null
            LocalMasterLifecycleIntentRead.Unresolved -> error("STOP binding is unresolved")
        }
        if (retained != null) {
            check(retained.request.action == LocalMasterLifecycleAction.STOP && retained.matches(coordinates, retained.request)) {
                "STOP binding differs from this original"
            }
            if (retained.request.requestId == intent.request.requestId && retained.requestDigest == intent.requestDigest) return retained
            val running = host.launchRecord.read()
            check(running is LocalMasterLaunchRecord.Read.Running && running.matches(coordinates)) {
                "A different STOP binding is retained without a matching RUN projection"
            }
            store.clear()
        }
        return store.retain(intent)
    }

    /** Verify the exact STOP binding before any pre-start authentication. */
    private fun verifiedStopBinding(coordinates: SelfOwnedAllocationCoordinatesV1): LocalMasterLifecycleIntent {
        val store = checkNotNull(host.stopBindingIntents) { "STOP binding storage is unavailable" }
        val retained = when (val read = readLifecycleStore(store)) {
            is LocalMasterLifecycleIntentRead.Retained -> read.intent
            LocalMasterLifecycleIntentRead.Absent -> throw UnsupportedStopBinding()
            LocalMasterLifecycleIntentRead.Unresolved -> error("STOP binding is unresolved")
        }
        check(retained.request.action == LocalMasterLifecycleAction.STOP &&
            retained.matches(coordinates, retained.request) &&
            retained.installationId == coordinates.installationId) { "STOP binding differs from this original" }
        return retained
    }

    fun enrollOriginalLocalClient(): Unit = connectOriginalClient(LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT)
    fun continueOriginalLocalClientEnrollment(): Unit = connectOriginalClient(LocalOriginalClientJournalAction.CONTINUE_FIRST_CLIENT)
    fun reconnectOriginalLocalClient(): Unit = connectOriginalClient(LocalOriginalClientJournalAction.REOPEN_EXISTING)
    fun recoverOriginalLocalClientWrites(): Unit = connectOriginalClient(LocalOriginalClientJournalAction.RECOVER_PENDING_WRITES)

    fun reopenRetainedMaster(): Unit = reopenRetainedRoles(allowMaster = true)
    fun reopenRetainedLanClient(): Unit = reopenRetainedRoles(allowMaster = false)

    fun reopenOperationalMasterForLanHost() {
        host.start(LocalSetupWork.OPENING_ORIGINAL_INSTALLATION, setOf(LocalSetupPhase.INSTALLATION_RETAINED)) {
            val target = host.ownership.requireTarget()
            requireOriginal(host.lanAttachment == null &&
                (target.master?.mode?.value != LocalMasterLifecycleMode.OPERATIONAL || target.installedInThisLifetime))
            val hadLocalClient = target.localClient != null
            setupOperation {
                host.provisioning.openOriginalInstallation(keepPendingOwner = false)
                if (!host.continueWork() || !hadLocalClient) return@setupOperation
                val reopened = withSetupLock(host.gate) {
                    (host.native as? Target)?.takeIf {
                        !host.retiring && host.view.phase == LocalSetupPhase.INSTALLATION_RETAINED &&
                            it.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL && it.localClient == null
                    }
                } ?: return@setupOperation
                val master = reopened.master ?: return@setupOperation
                host.beforeClientHosting()
                attachOriginalClient(reopened, master, LocalOriginalClientJournalAction.REOPEN_EXISTING, automatic = false)
            }
        }
    }

    private fun reopenRetainedRoles(allowMaster: Boolean) {
        withSetupLock(host.gate) {
            if (host.automaticReopenAttempted || host.retiring || host.activeWork || host.native != null ||
                host.view.phase != LocalSetupPhase.CHOOSE_ROUTE) return
            host.automaticReopenAttempted = true // One attempt per owner; no automatic retry loop.
        }
        host.start(LocalSetupWork.OPENING_ORIGINAL_INSTALLATION, setOf(LocalSetupPhase.CHOOSE_ROUTE), allowLocked = true) {
            setupOperation {
                host.quickStore.ensureQuickProfileCacheLoadedUnlocked()
                val lan = host.lanLaunchRecord?.read() ?: LocalLanLaunchRecord.Read.Absent
                when (val retained = host.launchRecord.read()) {
                    LocalMasterLaunchRecord.Read.Absent -> when (lan) {
                        is LocalLanLaunchRecord.Read.Client -> reopenOriginalLanClient(lan)
                        is LocalLanLaunchRecord.Read.Host, LocalLanLaunchRecord.Read.Unresolved ->
                            host.change { it.copy(problem = LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE) }
                        else -> Unit // No native acquisition without an existing-only startup intent.
                    }
                    LocalMasterLaunchRecord.Read.Stopped ->
                        host.change { it.copy(problem = LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED, lifecycleStopped = true) }
                    LocalMasterLaunchRecord.Read.Unresolved ->
                        host.change { it.copy(problem = LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE, lifecycleStopped = false) }
                    is LocalMasterLaunchRecord.Read.Running -> {
                        if (!allowMaster) return@setupOperation
                        PosDiag.info("setup.reopen", "reopen_retained_master_start")
                        host.lockPresentation() // Backend startup does not unlock private setup or employee UI.
                        host.provisioning.openOriginalInstallation(expectedLaunch = retained)
                        if (!host.continueWork()) return@setupOperation
                        val target = withSetupLock(host.gate) { host.native as? Target } ?: return@setupOperation
                        val master = target.master ?: return@setupOperation
                        if (master.mode.value != LocalMasterLifecycleMode.OPERATIONAL ||
                            target.localClient != null || !retained.matches(target.context.materialAtOpen.coordinates)) return@setupOperation
                        if (lan !is LocalLanLaunchRecord.Read.Host || lan.cohost) {
                            host.beforeClientHosting()
                            attachOriginalClient(target, master, LocalOriginalClientJournalAction.REOPEN_EXISTING, automatic = true)
                        }
                        if (!host.continueWork()) return@setupOperation
                        when (lan) {
                            is LocalLanLaunchRecord.Read.Host -> {
                                val soloMode = withSetupLock(host.gate) {
                                    host.quickStore.operatingModeCachedLocked() == LocalBranchOperatingMode.SOLO
                                }
                                if (soloMode) {
                                    PosDiag.info("setup.reopen", "lan_host_skipped_solo_mode")
                                } else {
                                    requireOriginal(lan.matches(target.context.materialAtOpen.coordinates))
                                    // If the machine's DHCP LAN IP changed across reboot, fall back cleanly
                                    // to the current active private LAN adapter rather than leaving LAN dead.
                                    val currentNets = runCatching { host.services.observeLanNetworks() }
                                        .onFailure { if (it is CancellationException) throw it }
                                        .getOrDefault(emptyList())
                                    val savedAddressPresent = currentNets.any { it.localAddress == lan.settings.lan.localAddress }
                                    val hostSettings = if (savedAddressPresent || currentNets.isEmpty()) lan.settings else {
                                        val fallback = currentNets.firstOrNull {
                                            !it.localAddress.startsWith("127.") && !it.localAddress.startsWith("169.254.") &&
                                                LocalLanPairingInviteV1.isAllowedLanInviteHost(it.localAddress)
                                        } ?: currentNets.firstOrNull()
                                        if (fallback != null) {
                                            PosDiag.info("setup.reopen", "lan_host_ip_adapted",
                                                fields = mapOf("previous" to lan.settings.lan.localAddress, "current" to fallback.localAddress))
                                            LocalSetupLanSettings.from(LocalSetupLanInput(
                                                allowedSubnets = listOf(fallback.subnet), interfaceName = fallback.interfaceName,
                                                localAddress = fallback.localAddress, listenPort = lan.settings.lan.listenPort,
                                                advertiseHost = lan.settings.advertiseHost))
                                        } else lan.settings
                                    }
                                    host.lanAttachmentCoordinator.prepareLanHost(hostSettings, automatic = true).execute()
                                }
                            }
                            is LocalLanLaunchRecord.Read.Client, LocalLanLaunchRecord.Read.Unresolved ->
                                host.change { it.copy(problem = LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE) }
                            else -> Unit
                        }
                        PosDiag.info("setup.reopen", "reopen_retained_master_done", fields = mapOf(
                            "phase" to host.view.phase.name, "clientConnected" to host.view.localClientConnected.toString(),
                            "lanStatus" to host.view.lan.status.name, "problem" to (host.view.problem?.name ?: "none")))
                    }
                }
            }
        }
    }

    private suspend fun reopenOriginalLanClient(retained: LocalLanLaunchRecord.Read.Client) {
        host.lockPresentation()
        // A missing UI intent is not permission to prepare a target or enroll a journal.
        val saved = host.freshDeviceTarget.requireFreshPairingJournal().target() ?: throw SetupOriginalRequired()
        val original = LocalSetupFreshDeviceTargetOriginal()
        original.retainRecord(saved)
        withSetupLock(host.gate) {
            requireOriginal(!host.retiring && host.native == null && host.freshTargetOriginal == null)
            host.freshTargetOriginal = original
        }
        host.freshDeviceTarget.presentFreshTarget(original, LocalSetupFreshDevicePairingStage.ORIGINAL_UNAVAILABLE)
        val owner = host.ownership.acquireFreshTarget(original, null) ?: return
        if (!host.freshDeviceTarget.freshTargetCurrent(owner, original) ||
            !host.freshDeviceTarget.readFreshTarget(owner, original)) return
        requireOriginal(original.responseActionId == retained.originalPairingActionId &&
            original.verifiedMaster?.originalPairingActionId == retained.originalPairingActionId)
        host.lanAttachmentCoordinator.prepareLanClient(retained.settings, retained.endpoint, automatic = true).execute()
    }

    private fun connectOriginalClient(action: LocalOriginalClientJournalAction) {
        host.start(LocalSetupWork.CONNECTING_ORIGINAL_LOCAL_CLIENT, setOf(LocalSetupPhase.INSTALLATION_RETAINED)) {
            val target = host.ownership.requireTarget()
            val master = requireNotNull(target.master)
            requireOriginal(target.localClient == null && master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
            host.beforeClientHosting() // While the explicit visible UI request is being admitted.
            setupOperation { attachOriginalClient(target, master, action, automatic = false) }
        }
    }

    suspend fun attachOriginalClient(
        target: Target, master: LocalSetupMaster, action: LocalOriginalClientJournalAction, automatic: Boolean,
    ) {
        val admissionRefusal = withSetupLock(host.gate) {
            requireOriginal(!host.retiring && host.native === target && !host.acquisitionCloseUnobserved)
            val problem = launchProblem(host.launchRecord.read(), target.context.materialAtOpen.coordinates, allowAbsent = !automatic)
            if (problem != null) return@withSetupLock problem
            target.beginClientAttachment()
            host.acquisitionCloseUnobserved = true
            null
        }
        if (admissionRefusal != null) { refuseLaunch(admissionRefusal); return }
        // A throw settles this call but not native custody: a partial native Client may exist
        // while no public handle was returned. Record the settled-unknown state; never retry.
        val client = try { host.services.connectClient(master, action) }
        catch (failure: Throwable) { withSetupLock(host.gate) { target.settleFailedClientAttachment() }; throw failure }
        target.attachClient(client) // Capture the actual owner BEFORE checks/publication.
        host.ownership.retainNative(target)
        if (!host.continueWork()) return
        if (client == null) {
            val mayContinueEnrollment = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL && master.permitsFirstClientEnrollment()
            host.change { it.copy(localClientConnected = false, firstClientEnrollmentAvailable = false,
                firstClientEnrollmentContinuationAvailable = mayContinueEnrollment, problem = LocalSetupProblem.CLIENT_JOURNAL_UNAVAILABLE) }
            return
        }
        val publicationRefusal = withSetupLock(host.gate) {
            requireOriginal(!host.retiring && host.native === target && client.isCurrent())
            val coordinates = target.context.materialAtOpen.coordinates
            val retained = host.launchRecord.read()
            val problem = launchProblem(retained, coordinates, allowAbsent = !automatic)
            if (problem != null) return@withSetupLock problem
            if (retained == LocalMasterLaunchRecord.Read.Absent) host.launchRecord.retainRunning(coordinates)
            if (!automatic) (host.lanAttachment as? LanHost)?.takeIf { it.owner === target }?.let {
                host.lanLaunchRecord?.retainHost(coordinates, it.settings, cohost = true)
            }
            // Saving a launch hint cannot make an expired/native-held runtime usable.
            requireOriginal(!host.retiring && client.isCurrent() && master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
            host.services.publishClient(target, client)
            host.view = host.view.copy(localClientConnected = true, firstClientEnrollmentAvailable = false,
                firstClientEnrollmentContinuationAvailable = false, problem = null)
            host.publishLocked()
            null
        }
        if (publicationRefusal != null) { refuseLaunch(publicationRefusal); return }
        if (action == LocalOriginalClientJournalAction.REOPEN_EXISTING) {
            host.quickStore.ensureQuickProfileCacheLoadedUnlocked()
            if (withSetupLock(host.gate) { host.quickStore.hasHeadCustodyCachedLocked() }) {
                reopenRetainedEmployeeCohostJournals(client)
            }
        }
        watchOriginalClient(target, master)
    }

    /**
     * Reopens existing encrypted cohost intent journals for previously enrolled employees on
     * single-owner Masters after a restart/reopen (`REOPEN_EXISTING` only; never creates missing
     * journals and never borrows the owner's journal).
     */
    private suspend fun reopenRetainedEmployeeCohostJournals(client: LocalSetupClient) {
        val retained = when (
            val list = runCatching { client.retainedEmployeeEnrollments() }
                .onFailure { if (it is CancellationException) throw it }.getOrNull()
        ) {
            is LocalCompanyAuthorityResult.Value -> list.value
            else -> return
        }
        for (ref in retained) {
            if (!host.continueWork() || !client.isCurrent()) return
            if (ref.phase != LocalEmployeeEnrollmentPhase.CONSUMED) continue
            val recovered = runCatching { client.recoverEmployeeEnrollmentConnection(ref.originalActionId) }
                .onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (recovered !is LocalCompanyAuthorityResult.Value) continue
            val reopened = try {
                client.acquireEmployeeIntentJournal(ref.originalRequestId, NativeEmployeeClientJournalAction.REOPEN_EXISTING)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                PosDiag.warn("setup.reopen", "employee_cohost_journal_reopen_error", error = e, fields = mapOf("requestId" to ref.originalRequestId.value))
                false
            }
            PosDiag.info("setup.reopen", "employee_cohost_journal_reopened",
                fields = mapOf("requestId" to ref.originalRequestId.value, "reopened" to reopened.toString()))
        }
    }

    private fun watchOriginalClient(target: Target, master: LocalSetupMaster) {
        target.watchClient(host.scope.launch {
            master.mode.collect { mode ->
                if (mode != LocalMasterLifecycleMode.OPERATIONAL && target.denyTokenOnce()) {
                    withSetupLock(host.gate) {
                        if (host.native === target && !host.retiring && host.view.localClientConnected) {
                            host.view = host.view.copy(
                                localClientConnected = false, firstClientEnrollmentAvailable = false,
                                firstClientEnrollmentContinuationAvailable = false, localClientConnectionAvailable = false,
                                problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                                locked = host.view.locked || host.view.phase == LocalSetupPhase.EMPLOYEE_POLICY ||
                                    host.view.phase == LocalSetupPhase.DEVICE_ADMISSION,
                                employeePolicy = host.view.employeePolicy?.copy(
                                    stage = LocalSetupEmployeePolicyStage.ORIGINAL_UNRESOLVED, outcome = null, eventId = null),
                                deviceAdmission = host.view.deviceAdmission?.copy(reviewId = DomainId.random(),
                                    stage = host.deviceAdmission.deviceAdmissionUnresolvedStage(target.deviceAdmissionOriginal),
                                    outcome = null, eventId = null))
                            host.publishLocked()
                        }
                    }
                }
            }
        })
    }

    fun launchProblem(
        retained: LocalMasterLaunchRecord.Read, coordinates: SelfOwnedAllocationCoordinatesV1, allowAbsent: Boolean,
    ): LocalSetupProblem? = when (retained) {
        LocalMasterLaunchRecord.Read.Stopped -> LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED
        LocalMasterLaunchRecord.Read.Unresolved -> LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE
        LocalMasterLaunchRecord.Read.Absent -> if (allowAbsent) null else LocalSetupProblem.STATE_UNCERTAIN
        is LocalMasterLaunchRecord.Read.Running -> if (retained.matches(coordinates)) null else LocalSetupProblem.STATE_UNCERTAIN
    }

    /** Withdraw presentation and deny the actual retained owners. A changed launch hint
     * cannot discard custody or authorize a close/replacement. */
    suspend fun refuseLaunch(problem: LocalSetupProblem) {
        host.change { LocalSetupView(work = it.work, locked = it.locked, problem = problem,
            lifecycleStopped = problem == LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED) }
        val owner = withSetupLock(host.gate) { host.native }
        if (owner != null) {
            try {
                owner.denyTokenOnce(); owner.denyOwnedHandlesOnce(); owner.awaitDenialSettled()
                owner.denialFailure?.let { throw it }
            } catch (failure: Throwable) {
                withSetupLock(host.gate) { host.problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED) }
                host.requestRetirement()
                throw failure
            }
        }
        host.change { it.copy(phase = LocalSetupPhase.CHOOSE_ROUTE, problem = problem) }
    }
}
