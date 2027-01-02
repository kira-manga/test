package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.LocalEndpointBranchGateway
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupLanView
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.DomainId
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns LAN Host/Client attachment lifecycle, mDNS discovery observation, automatic/manual LAN
 * Client recovery, connection liveness monitoring (with transport probes strictly outside the
 * coordinator gate), LAN close, and LAN view projection for [LocalSetupCoordinator].
 */
internal class SetupLanAttachmentCoordinator(private val host: SetupCoordinatorHost) {
    // Bounded soft-reconnect tracking for a single retained LanClient across transient socket drops
    // (such as iOS backgrounding -> foreground return). Guarded by host.gate.
    private var softReconnectAttachment: LanClient? = null
    private var softReconnectStartedMark: TimeMark? = null

    private fun isSoftReconnectActiveLocked(attachment: LanClient): Boolean =
        softReconnectAttachment === attachment && softReconnectStartedMark != null

    private fun isSoftReconnectWithinGraceLocked(attachment: LanClient): Boolean =
        softReconnectAttachment === attachment &&
            softReconnectStartedMark?.let {
                it.elapsedNow().inWholeMilliseconds < LocalEndpointBranchGateway.transportReconnectGraceMillis
            } == true

    private fun clearSoftReconnectLocked(attachment: LanClient) {
        if (softReconnectAttachment === attachment) {
            softReconnectAttachment = null
            softReconnectStartedMark = null
        }
    }

    private fun beginSoftReconnectOrFailLocked(attachment: LanClient): Boolean {
        if (host.retiring || host.lanAttachment !== attachment) return false
        val inPlace = attachment.value as? InPlaceReconnectLanClient
        val eligible = attachment.captured &&
            attachment.authenticationPublished &&
            attachment.authentication != null &&
            attachment.authenticationDenialFailure == null &&
            !attachment.networkReselectionRequired &&
            inPlace != null &&
            inPlace.beginTransportReconnectGrace()
        if (eligible) {
            if (softReconnectAttachment !== attachment || softReconnectStartedMark == null) {
                softReconnectAttachment = attachment
                softReconnectStartedMark = TimeSource.Monotonic.markNow()
            }
            attachment.endpoint = null
            attachment.discoveryActive = false
            attachment.discoveredMasters = emptyList()
            attachment.status = LocalSetupLanStatus.UNAVAILABLE
            host.publishLocked()
            PosDiag.info("setup.lan_client", "transport_reconnect_grace_started")
            return true
        }
        lanObservationFailed(attachment)
        return false
    }

    private fun abortSoftReconnectLocked(attachment: LanClient) {
        clearSoftReconnectLocked(attachment)
        (attachment.value as? InPlaceReconnectLanClient)?.abortTransportReconnectGrace()
        withdrawLanAuthenticationLocked(attachment)
    }

    fun startLanHost(input: LocalSetupLanInput) {
        host.start(LocalSetupWork.STARTING_LAN_HOST, SetupCoordinatorConstants.LAN_HOST_PHASES) {
            prepareLanHost(LocalSetupLanSettings.from(input), automatic = false)
        }
    }

    fun prepareLanHost(settings: LocalSetupLanSettings, automatic: Boolean): SetupOperation {
        val target = host.ownership.requireTarget()
        val master = target.master ?: throw SetupOriginalRequired()
        requireOriginal(master.mode.value == LocalMasterLifecycleMode.OPERATIONAL && !target.installedInThisLifetime)
        val startupProblem = host.masterLifecycle.launchProblem(
            host.launchRecord.read(), target.context.materialAtOpen.coordinates, allowAbsent = !automatic)
        if (startupProblem != null) return setupOperation { host.masterLifecycle.refuseLaunch(startupProblem) }
        val retained = host.lanAttachment
        requireOriginal(retained == null || retained is LanHost && retained.owner === target &&
            retained.master === master && retained.settings.sameSelection(settings) && retained.canObserve)
        host.beforeClientHosting() // The actual service notice precedes explicit Host activation.
        return setupOperation {
            if (!automatic) host.lanLaunchRecord?.retainHost(target.context.materialAtOpen.coordinates, settings, cohost = target.localClient != null)
            val attachment = (retained as? LanHost) ?: withSetupLock(host.gate) {
                if (host.retiring) return@withSetupLock null
                requireOriginal(host.native === target && host.lanAttachment == null && !host.acquisitionCloseUnobserved &&
                    master.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
                LanHost(target, master, settings, newLanScope()).also {
                    host.lanAttachment = it // BEFORE the native constructor can retain or claim anything.
                    host.publishLocked()
                }
            } ?: return@setupOperation
            try {
                if (!attachment.captured) {
                    val actual = host.services.retainLanHost(
                        master = master,
                        scope = attachment.retainedScope,
                        settings = settings,
                        selfRegistrationHandler = host.selfRegistration.buildMasterSelfRegistrationHandler(),
                        isRemoteSignInAllowed = {
                            withSetupLock(host.gate) {
                                host.quickStore.operatingModeCachedLocked() != com.ukkera.pos.app.setup.LocalBranchOperatingMode.SOLO
                            }
                        },
                    )
                    attachment.capture(actual) // Direct retention before checks or publication.
                }
                if (!beginLanObservation(attachment)) return@setupOperation
                val endpoint = attachment.value.start()
                PosDiag.info("setup.lan_host", "host_listening",
                    fields = mapOf("address" to endpoint.address, "port" to endpoint.port.toString(), "automatic" to automatic.toString()))
                // Transport activation does not consent to restarting the Master. Only
                // the separate original-client/lifecycle action may write its RUN record.
                publishLanEndpoint(attachment, endpoint)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.warn("setup.lan_host", "host_start_failed", fields = mapOf("automatic" to automatic.toString()), error = failure)
                lanObservationFailed(attachment)
            }
        }
    }

    fun refreshLanNetworks() {
        host.start(LocalSetupWork.READING_LAN_ATTACHMENT, SetupCoordinatorConstants.LAN_ACTION_PHASES) {
            setupOperation {
                val observed = host.services.observeLanNetworks().take(64).toList()
                withSetupLock(host.gate) { if (!host.retiring) { host.lanNetworks = observed; host.publishLocked() } }
            }
        }
    }

    fun startLanDiscovery(input: LocalSetupLanInput): Unit = beginLanClient(input, null)
    fun connectLanClient(input: LocalSetupLanInput, endpoint: LocalSetupLanEndpoint): Unit = beginLanClient(input, endpoint)

    private fun beginLanClient(input: LocalSetupLanInput, endpoint: LocalSetupLanEndpoint?) {
        host.start(LocalSetupWork.CONNECTING_LAN_CLIENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING)) {
            prepareLanClient(LocalSetupLanSettings.from(input), endpoint, automatic = false)
        }
    }

    fun prepareLanClient(settings: LocalSetupLanSettings, endpoint: LocalSetupLanEndpoint?, automatic: Boolean): SetupOperation {
        endpoint?.let { settings.validateEndpoint(it) }
        val target = (host.native as? FreshDeviceTarget) ?: throw SetupOriginalRequired()
        val original = target.original
        val actionId = original.responseActionId ?: throw SetupOriginalRequired()
        val verified = original.verifiedMaster ?: throw SetupOriginalRequired()
        requireOriginal(host.freshTargetOriginal === original && verified.originalPairingActionId == actionId &&
            original.identity != null && original.possession != null && !original.continuationAttempted)
        host.freshDeviceTarget.requireFreshRpcNamespace(
            requireNotNull(original.identity), host.freshDeviceTarget.targetCompositionProfile(target.value))
        val retained = host.lanAttachment
        requireOriginal(retained == null && host.freshDeviceTarget.freshTargetCurrent(target, original) || retained is LanClient &&
            retained.owner === target && retained.original === original && retained.actionId == actionId &&
            retained.selectedCandidateId == null && (retained.selectedEndpoint == null || retained.selectedEndpoint == endpoint) &&
            retained.settings.sameSelection(settings) && retained.canObserve)
        host.beforeClientHosting()
        return setupOperation {
            val attachment = (retained as? LanClient) ?: withSetupLock(host.gate) {
                if (host.retiring) return@withSetupLock null
                requireOriginal(host.native === target && host.lanAttachment == null && !host.acquisitionCloseUnobserved &&
                    host.freshDeviceTarget.freshTargetCurrent(target, original) && original.responseActionId == actionId &&
                    original.verifiedMaster === verified)
                LanClient(target, original, actionId, settings, endpoint, newLanScope()).also {
                    it.automaticResumeRequested = automatic
                    it.observedNonEmptyLanNetworks = host.lanNetworks.isNotEmpty()
                    host.lanAttachment = it
                    target.lanTransferEntered = true
                    host.lanPairing.stopLanPairingCourierLocked()
                    host.view = host.view.copy(freshDevicePairing = null)
                    host.publishLocked()
                }
            } ?: return@setupOperation
            try {
                if (!attachment.captured) {
                    val actual = host.services.retainLanClient(target.value, attachment.retainedScope, actionId, settings)
                    (actual as? InPlaceReconnectLanClient)?.setTransportDropListener { probeLanClientLiveness() }
                    attachment.capture(actual)
                }
                if (!beginLanObservation(attachment)) return@setupOperation
                if (automatic || attachment.original.verifiedMaster != null) {
                    withSetupLock(host.gate) { if (lanOwnerCurrentLocked(attachment)) startLanClientMonitorLocked(attachment) }
                }
                if (endpoint == null) {
                    observeDiscoveredMasters(attachment)
                    attachment.value.startDiscovery()
                    withSetupLock(host.gate) {
                        if (!lanOwnerCurrentLocked(attachment)) return@withSetupLock
                        attachment.preparedOnce = true
                        attachment.discoveryActive = true
                        if (automatic || attachment.original.verifiedMaster != null) startLanClientMonitorLocked(attachment)
                        host.view = host.view.copy(problem = null, nativeProblem = null)
                        host.publishLocked()
                    }
                } else {
                    if (!automatic) host.lanLaunchRecord?.retainClient(actionId, settings, endpoint)
                    withSetupLock(host.gate) { attachment.selectedEndpoint = endpoint; attachment.discoveryActive = false }
                    com.ukkera.pos.diagnostics.PosActionTrace.trace("PAIRING_CONNECT", detail = "direct") {
                        if (automatic) attachment.value.connectForAutomaticRecovery(endpoint)
                        else attachment.value.connect(endpoint)
                        withSetupLock(host.gate) { if (lanOwnerCurrentLocked(attachment)) attachment.preparedOnce = true }
                        if (automatic && attachment.original.verifiedMaster != null) {
                            host.lanLaunchRecord?.retainClient(actionId, settings, endpoint)
                        }
                        publishLanAuthentication(attachment)
                        publishLanEndpoint(attachment, endpoint)
                    }
                    PosDiag.info("setup.lan_client", "direct_connected",
                        fields = mapOf("address" to endpoint.address, "port" to endpoint.port.toString(), "automatic" to automatic.toString()))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.warn("setup.lan_client", "prepare_failed",
                    fields = mapOf("automatic" to automatic.toString(), "direct" to (endpoint != null).toString()), error = failure)
                if (automatic && endpoint != null) {
                    withSetupLock(host.gate) {
                        if (lanClientRetainedLocked(attachment)) attachment.consecutiveDirectRecoveryFailures += 1
                    }
                }
                lanObservationFailed(attachment)
            }
        }
    }

    private fun observeDiscoveredMasters(attachment: LanClient) = withSetupLock(host.gate) {
        if (attachment.discoveryObserver != null) return@withSetupLock
        attachment.discoveryObserver = attachment.retainedScope.launch(start = CoroutineStart.LAZY) {
            try {
                attachment.value.discoveredMasters.collect { entries ->
                    withSetupLock(host.gate) discoveryUpdate@{
                        if (!lanOwnerCurrentLocked(attachment)) return@discoveryUpdate
                        attachment.discoveredMasters = entries.take(64).toList()
                        host.publishLocked()
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Throwable) {
                val alreadyConnected = withSetupLock(host.gate) { attachment.status == LocalSetupLanStatus.CONNECTED }
                PosDiag.warn("setup.lan_client", "discovery_observer_error",
                    fields = mapOf("alreadyConnected" to alreadyConnected.toString()), error = failure)
                if (!alreadyConnected) lanObservationFailed(attachment)
            }
        }.also { it.start() }
    }

    fun connectDiscoveredLanClient(candidateId: DomainId): Unit = connectDiscoveredLanClient(candidateId, false)

    private fun connectDiscoveredLanClient(candidateId: DomainId, automatic: Boolean) {
        host.start(LocalSetupWork.CONNECTING_LAN_CLIENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING), allowLocked = automatic) {
            val attachment = host.lanAttachment as? LanClient ?: throw SetupOriginalRequired()
            requireOriginal(attachment.captured && attachment.canObserve && attachment.selectedEndpoint == null &&
                (attachment.selectedCandidateId == null || attachment.selectedCandidateId == candidateId) &&
                attachment.discoveredMasters.any { it.candidateId == candidateId && it.matchesOriginalMaster })
            setupOperation {
                try {
                    if (!beginLanObservation(attachment)) return@setupOperation
                    val verifiedMatch = withSetupLock(host.gate) {
                        attachment.discoveredMasters.any { it.candidateId == candidateId && it.matchesOriginalMaster }
                    }
                    if (!automatic || verifiedMatch) host.lanLaunchRecord?.retainClient(attachment.actionId, attachment.settings)
                    withSetupLock(host.gate) { attachment.selectedCandidateId = candidateId; attachment.discoveryActive = false }
                    var attempt = 0
                    var retryWaitMs = 250L
                    while (true) {
                        try {
                            attachment.value.connectDiscovered(candidateId)
                            break
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            val isNegotiationRace = failure is dev.p2pkit.rpc.RpcFailure &&
                                failure.kind == dev.p2pkit.rpc.RpcFailureKind.NotConnected &&
                                failure.phase == dev.p2pkit.rpc.RpcFailurePhase.Negotiation &&
                                failure.executionEvidence == dev.p2pkit.rpc.RpcExecutionEvidence.NotSent
                            if (!isNegotiationRace || ++attempt >= 6) throw failure
                            PosDiag.warn(
                                "setup.lan_client",
                                "connect_discovered_negotiation_retry",
                                fields = mapOf("candidateId" to candidateId.value, "attempt" to attempt.toString()),
                                error = failure,
                            )
                            delay(retryWaitMs)
                            retryWaitMs = minOf(2_000L, retryWaitMs * 2L)
                        }
                    }
                    publishLanAuthentication(attachment)
                    publishDiscoveredLanConnected(attachment)
                    PosDiag.info("setup.lan_client", "discovered_connected",
                        fields = mapOf("candidateId" to candidateId.value, "automatic" to automatic.toString()))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.lan_client", "connect_discovered_failed", fields = mapOf("candidateId" to candidateId.value), error = failure)
                    lanObservationFailed(attachment)
                }
            }
        }
    }

    private fun publishDiscoveredLanConnected(attachment: LanClient) = withSetupLock(host.gate) {
        if (!lanOwnerCurrentLocked(attachment)) return@withSetupLock
        check(attachment.selectedEndpoint == null && attachment.selectedCandidateId != null)
        // Stop background mDNS discovery collection once connected so later mDNS hiccups cannot disturb the active mTLS session.
        attachment.discoveryObserver?.cancel(); attachment.discoveryObserver = null
        clearSoftReconnectLocked(attachment)
        attachment.status = LocalSetupLanStatus.CONNECTED
        attachment.connectedOnce = true
        attachment.preparedOnce = true
        attachment.waitingForNetworkInterfaceLogged = false
        attachment.consecutiveDirectRecoveryFailures = 0
        startLanClientMonitorLocked(attachment)
        fetchRemoteBranchInfoLocked(attachment)
        attachment.endpoint = null // SDK discovery intentionally exposes no numeric endpoint.
        host.view = host.view.copy(problem = null, nativeProblem = null)
        host.publishLocked()
    }

    private suspend fun publishLanAuthentication(attachment: LanClient) {
        if (attachment.settings.credentialAction == null) return
        // Producer retains the actual gateway/journals before returning; LAN close owns them.
        val authentication = attachment.value.authentication() ?: error("LAN authentication is unavailable")
        withSetupLock(host.gate) {
            if (!lanOwnerCurrentLocked(attachment)) { authentication.denyNewWork(); return@withSetupLock }
            check(attachment.authentication == null || attachment.authentication === authentication)
            attachment.authentication = authentication // Retain before currentness or publication.
            check(authentication.isCurrent()) { "Original authentication attachment is retired" }
            if (!attachment.authenticationPublished) {
                host.services.publishLanAuthentication(attachment, attachment.value, authentication)
                attachment.authenticationPublished = true
            }
        }
    }

    fun withdrawLanAuthenticationLocked(attachment: LanClient) {
        attachment.authenticationPublished = false // No positive view survives callback failure.
        try { host.services.withdrawClient(attachment) } // Exact publication, never another Client owner.
        catch (failure: Throwable) { attachment.authenticationDenialFailure = attachment.authenticationDenialFailure ?: failure }
        try { attachment.authentication?.denyNewWork() }
        catch (failure: Throwable) { attachment.authenticationDenialFailure = attachment.authenticationDenialFailure ?: failure }
        // Denial failure remains retained, but must not skip independent drain/native cleanup.
    }

    fun refreshLanAttachment() {
        host.start(LocalSetupWork.READING_LAN_ATTACHMENT, SetupCoordinatorConstants.LAN_ACTION_PHASES) {
            val attachment = host.lanAttachment ?: throw SetupOriginalRequired()
            requireOriginal(attachment.captured && attachment.canObserve && (attachment.observedEndpoint != null ||
                attachment is LanClient && attachment.selectedCandidateId != null))
            setupOperation {
                try {
                    if (!beginLanObservation(attachment)) return@setupOperation
                    when (attachment) {
                        is LanHost -> publishLanEndpoint(attachment, attachment.value.endpoint())
                        is LanClient -> {
                            // The retained native operation reobserves the same Ready connection;
                            // it never creates another connection attempt or selected factory.
                            val endpoint = attachment.selectedEndpoint
                            if (endpoint != null) { attachment.value.connect(endpoint); publishLanEndpoint(attachment, endpoint) }
                            else { attachment.value.connectDiscovered(checkNotNull(attachment.selectedCandidateId)); publishDiscoveredLanConnected(attachment) }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.lan_client", "refresh_observation_failed",
                        fields = mapOf("isHost" to (attachment is LanHost).toString()), error = failure)
                    lanObservationFailed(attachment)
                }
            }
        }
    }

    fun recoverLanClient(): Unit = recoverLanClient(automatic = false, replacementInput = null, replacementEndpoint = null)
    fun recoverLanClientWithEndpoint(endpoint: LocalSetupLanEndpoint): Unit =
        recoverLanClient(automatic = false, replacementInput = null, replacementEndpoint = endpoint)
    fun recoverLanClientWithNetwork(input: LocalSetupLanInput): Unit =
        recoverLanClient(automatic = false, replacementInput = input, replacementEndpoint = null)

    /** Fast foreground-resume liveness probe: checks actual SDK connectivity outside the
     * coordinator gate and immediately initiates automatic recovery when dropped or offline,
     * bypassing any background exponential backoff wait. */
    fun probeLanClientLiveness() {
        val launched = withSetupLock(host.gate) {
            val attachment = host.lanAttachment as? LanClient ?: return@withSetupLock null
            if (!lanClientRetainedLocked(attachment) || !attachment.captured || host.activeWork) return@withSetupLock null
            if (attachment.status !in setOf(LocalSetupLanStatus.CONNECTED, LocalSetupLanStatus.UNAVAILABLE)) return@withSetupLock null
            if (attachment.authenticationDenialFailure != null) return@withSetupLock null
            if (attachment.livenessProbeJob?.isActive == true) return@withSetupLock null
            val observedStatus = attachment.status
            lateinit var probeJob: Job
            probeJob = attachment.retainedScope.launch(start = CoroutineStart.LAZY) {
                try {
                    if (observedStatus == LocalSetupLanStatus.CONNECTED) {
                        val connected = runCatching { attachment.value.transportConnectedNow() }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrNull()
                        if (connected == false) {
                            val shouldRecover = withSetupLock(host.gate) {
                                val stillConnectedAndIdle = lanClientRetainedLocked(attachment) && !host.activeWork &&
                                    attachment.status == LocalSetupLanStatus.CONNECTED &&
                                    attachment.authenticationDenialFailure == null
                                if (stillConnectedAndIdle) {
                                    PosDiag.warn("setup.lan_client", "foreground_probe_detected_disconnect")
                                    beginSoftReconnectOrFailLocked(attachment)
                                }
                                stillConnectedAndIdle
                            }
                            if (shouldRecover) {
                                recoverLanClient(automatic = true, replacementInput = null, replacementEndpoint = null)
                            }
                        }
                    } else if (observedStatus == LocalSetupLanStatus.UNAVAILABLE) {
                        val canRecoverNow = withSetupLock(host.gate) {
                            lanClientRetainedLocked(attachment) && !host.activeWork &&
                                attachment.status == LocalSetupLanStatus.UNAVAILABLE &&
                                !attachment.networkReselectionRequired &&
                                attachment.authenticationDenialFailure == null
                        }
                        if (canRecoverNow) {
                            PosDiag.info("setup.lan_client", "foreground_probe_trigger_recover")
                            recoverLanClient(automatic = true, replacementInput = null, replacementEndpoint = null)
                        }
                    }
                } finally {
                    withSetupLock(host.gate) {
                        if (attachment.livenessProbeJob === probeJob) attachment.livenessProbeJob = null
                    }
                }
            }
            attachment.livenessProbeJob = probeJob
            probeJob
        }
        launched?.start()
    }

    private fun LocalSetupLanSettings.matchesObservedNetwork(observed: List<LocalSetupLanNetwork>): Boolean =
        observed.any { it.interfaceName == lan.interfaceName && it.localAddress == lan.localAddress }

    private fun LocalSetupLanSettings.toLanInput(
        interfaceName: String = lan.interfaceName, localAddress: String = lan.localAddress,
    ): LocalSetupLanInput = LocalSetupLanInput(
        allowedSubnets = lan.allowedSubnets, interfaceName = interfaceName, localAddress = localAddress,
        listenPort = lan.listenPort, credentialAction = credentialAction, workflow = workflow,
        actorIntentAction = actorIntentAction, advertiseHost = advertiseHost,
    )

    private fun recoverLanClient(
        automatic: Boolean,
        replacementInput: LocalSetupLanInput?,
        replacementEndpoint: LocalSetupLanEndpoint? = null,
    ) {
        // Reconnecting an already-paired Client (or updating the Master's DHCP IP/port while keeping
        // the existing approved Master fingerprint) never exposes setup forms or secrets, and MUST
        // remain callable from UkkeraApp's Reconnecting banner where setup presentation is locked.
        val allowLockedRecovery = automatic || replacementInput == null
        host.start(LocalSetupWork.CONNECTING_LAN_CLIENT, setOf(LocalSetupPhase.FRESH_DEVICE_PAIRING), allowLocked = allowLockedRecovery) {
            val attachment = host.lanAttachment as? LanClient ?: throw SetupOriginalRequired()
            requireOriginal(lanClientRetainedLocked(attachment) && attachment.captured &&
                attachment.status in setOf(LocalSetupLanStatus.CONNECTED, LocalSetupLanStatus.UNAVAILABLE) &&
                attachment.authenticationDenialFailure == null)
            val replacementSettings = replacementInput?.let { input ->
                LocalSetupLanSettings.from(LocalSetupLanInput(
                    allowedSubnets = input.allowedSubnets, interfaceName = input.interfaceName,
                    localAddress = input.localAddress, listenPort = input.listenPort,
                    credentialAction = attachment.settings.credentialAction, workflow = attachment.settings.workflow,
                    actorIntentAction = attachment.settings.actorIntentAction, advertiseHost = attachment.settings.advertiseHost))
            }
            if (replacementEndpoint != null) {
                (replacementSettings ?: attachment.settings).validateEndpoint(replacementEndpoint)
            }
            val endpoint = replacementEndpoint ?: attachment.selectedEndpoint
            setupOperation {
                var recovered = false
                var attemptedDirectReconnect = false
                var preserveInPlace = false
                try {
                    val observed = runCatching { host.services.observeLanNetworks().take(64).toList() }
                        .onFailure { if (it is CancellationException) throw it }.getOrNull()
                    val allInterfacesDown = withSetupLock(host.gate) {
                        requireOriginal(lanClientRetainedLocked(attachment))
                        if (observed != null) {
                            host.lanNetworks = observed
                            if (observed.isNotEmpty()) {
                                attachment.observedNonEmptyLanNetworks = true
                                attachment.waitingForNetworkInterfaceLogged = false
                            }
                        }
                        val canPreserve = automatic && replacementSettings == null && replacementEndpoint == null &&
                            isSoftReconnectWithinGraceLocked(attachment) &&
                            attachment.value is InPlaceReconnectLanClient
                        preserveInPlace = canPreserve
                        if (!canPreserve) {
                            clearSoftReconnectLocked(attachment)
                            (attachment.value as? InPlaceReconnectLanClient)?.abortTransportReconnectGrace()
                            withdrawLanAuthenticationLocked(attachment)
                            requireOriginal(attachment.authenticationDenialFailure == null)
                        }
                        attachment.status = LocalSetupLanStatus.CONNECTING; attachment.endpoint = null
                        attachment.discoveryActive = false; attachment.discoveredMasters = emptyList()
                        host.publishLocked()
                        replacementSettings == null && observed != null && observed.isEmpty() &&
                            (attachment.observedNonEmptyLanNetworks || attachment.networkReselectionRequired)
                    }
                    val oldObserver = withSetupLock(host.gate) { attachment.discoveryObserver }
                    oldObserver?.cancelAndJoin()
                    withSetupLock(host.gate) {
                        requireOriginal(lanClientRetainedLocked(attachment))
                        check(attachment.discoveryObserver === oldObserver); attachment.discoveryObserver = null
                    }
                    val departedLocalNetwork = replacementSettings == null && observed != null && observed.isNotEmpty() &&
                        !attachment.settings.matchesObservedNetwork(observed)
                    if (departedLocalNetwork || allInterfacesDown) {
                        withSetupLock(host.gate) {
                            if (host.lanAttachment === attachment) {
                                abortSoftReconnectLocked(attachment)
                            }
                        }
                        attachment.value.retireTransportForReselection()
                        val logWaiting = withSetupLock(host.gate) {
                            if (host.retiring || host.lanAttachment !== attachment) return@withSetupLock false
                            attachment.authentication = null; attachment.selectedCandidateId = null; attachment.observedEndpoint = null
                            attachment.endpoint = null; attachment.discoveryActive = false; attachment.discoveredMasters = emptyList()
                            attachment.networkReselectionRequired = true; attachment.status = LocalSetupLanStatus.UNAVAILABLE
                            host.problemLocked(LocalSetupProblem.NATIVE_UNAVAILABLE)
                            if (allInterfacesDown && !attachment.waitingForNetworkInterfaceLogged) {
                                attachment.waitingForNetworkInterfaceLogged = true
                                true
                            } else false
                        }
                        if (logWaiting) {
                            PosDiag.info(
                                "setup.lan_client",
                                "network_interface_down_waiting",
                                fields = mapOf("automatic" to automatic.toString()),
                            )
                        }
                        return@setupOperation
                    }
                    if (preserveInPlace) {
                        (attachment.value as InPlaceReconnectLanClient).recoverTransportInPlace()
                    } else {
                        attachment.value.recoverTransport(replacementSettings)
                    }
                    recovered = true
                    val (activeSettings, fallbackToDiscovery) = withSetupLock(host.gate) {
                        requireOriginal(lanClientRetainedLocked(attachment))
                        if (replacementSettings != null) {
                            attachment.settings = replacementSettings; attachment.consecutiveDirectRecoveryFailures = 0
                        }
                        if (replacementEndpoint != null) {
                            attachment.selectedEndpoint = replacementEndpoint
                            attachment.consecutiveDirectRecoveryFailures = 0
                        }
                        attachment.networkReselectionRequired = false
                        if (!preserveInPlace) {
                            attachment.authentication = null
                        }
                        attachment.selectedCandidateId = null; attachment.observedEndpoint = null
                        val shouldFallback = automatic && replacementEndpoint == null && endpoint != null &&
                            attachment.consecutiveDirectRecoveryFailures >= SetupCoordinatorConstants.DIRECT_RECOVERY_DISCOVERY_FALLBACK_THRESHOLD
                        host.view = host.view.copy(problem = null, nativeProblem = null); host.publishLocked()
                        attachment.settings to shouldFallback
                    }
                    val reconnectEndpoint = endpoint?.takeIf { !fallbackToDiscovery && activeSettings.lan.allows(it.address) }
                    if (fallbackToDiscovery) {
                        PosDiag.info("setup.lan_client", "direct_recovery_fallback_discovery", fields = mapOf(
                            "previousAddress" to endpoint?.address.orEmpty(),
                            "failures" to SetupCoordinatorConstants.DIRECT_RECOVERY_DISCOVERY_FALLBACK_THRESHOLD.toString()))
                    }
                    if (replacementSettings != null || replacementEndpoint != null) {
                        host.lanLaunchRecord?.retainClient(attachment.actionId, activeSettings, reconnectEndpoint)
                    }
                    if (reconnectEndpoint != null) {
                        attemptedDirectReconnect = true
                        if (automatic && replacementEndpoint == null) {
                            attachment.value.connectForAutomaticRecovery(reconnectEndpoint)
                        } else {
                            attachment.value.connect(reconnectEndpoint)
                        }
                        if (automatic && attachment.original.verifiedMaster != null) {
                            host.lanLaunchRecord?.retainClient(attachment.actionId, activeSettings, reconnectEndpoint)
                        }
                        publishLanAuthentication(attachment)
                        publishLanEndpoint(attachment, reconnectEndpoint)
                        PosDiag.info(
                            "setup.lan_client",
                            if (replacementEndpoint != null) "endpoint_update_recover_connected" else "direct_recover_connected",
                            fields = mapOf(
                                "address" to reconnectEndpoint.address,
                                "port" to reconnectEndpoint.port.toString(),
                                "automatic" to automatic.toString(),
                            ),
                        )
                    } else {
                        // Start discovery BEFORE clearing the retained selectedEndpoint on disk or in memory.
                        // If startDiscovery() fails (e.g. OS/P2pKit LAN refusal), keeping selectedEndpoint
                        // intact prevents trapping the client permanently in UNAVAILABLE (#894).
                        observeDiscoveredMasters(attachment)
                        attachment.value.startDiscovery()
                        if (automatic && fallbackToDiscovery && attachment.original.verifiedMaster != null) {
                            host.lanLaunchRecord?.retainClient(attachment.actionId, activeSettings, null)
                        }
                        withSetupLock(host.gate) {
                            if (!lanOwnerCurrentLocked(attachment)) return@withSetupLock
                            attachment.selectedEndpoint = null
                            attachment.consecutiveDirectRecoveryFailures = 0
                            attachment.discoveryActive = true
                            host.publishLocked()
                        }
                        PosDiag.info("setup.lan_client", "recovery_discovery_started", fields = mapOf(
                            "fallbackFromDirect" to fallbackToDiscovery.toString(),
                            "automatic" to automatic.toString(),
                        ))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: LocalSetupLanClientNetworkUnavailable) {
                    PosDiag.warn("setup.lan_client", "recover_network_unavailable",
                        fields = mapOf("automatic" to automatic.toString(), "recovered" to recovered.toString()),
                        error = failure)
                    val refreshed = runCatching { host.services.observeLanNetworks().take(64).toList() }
                        .onFailure { if (it is CancellationException) throw it }.getOrNull()
                    withSetupLock(host.gate) {
                        if (host.retiring || host.lanAttachment !== attachment) return@withSetupLock
                        if (refreshed != null) {
                            host.lanNetworks = refreshed
                            if (refreshed.isNotEmpty()) attachment.observedNonEmptyLanNetworks = true
                        }
                        // Real platform rejected dead/missing interface: treat future empty interface scans as down.
                        attachment.observedNonEmptyLanNetworks = true
                        abortSoftReconnectLocked(attachment)
                        attachment.authentication = null; attachment.selectedCandidateId = null; attachment.observedEndpoint = null
                        attachment.endpoint = null; attachment.discoveryActive = false; attachment.discoveredMasters = emptyList()
                        attachment.networkReselectionRequired = true; attachment.status = LocalSetupLanStatus.UNAVAILABLE
                        host.problemLocked(LocalSetupProblem.NATIVE_UNAVAILABLE)
                    }
                } catch (failure: Throwable) {
                    PosDiag.warn("setup.lan_client", "recover_failed",
                        fields = mapOf(
                            "automatic" to automatic.toString(),
                            "recovered" to recovered.toString(),
                            "attemptedDirect" to attemptedDirectReconnect.toString(),
                            "preserveInPlace" to preserveInPlace.toString(),
                        ),
                        error = failure)
                    if (recovered) {
                        val deferWithdrawWithinGrace = withSetupLock(host.gate) {
                            if (lanClientRetainedLocked(attachment)) {
                                if (attemptedDirectReconnect) attachment.consecutiveDirectRecoveryFailures += 1
                                if (preserveInPlace && isSoftReconnectWithinGraceLocked(attachment)) {
                                    attachment.endpoint = null
                                    attachment.discoveryActive = false
                                    attachment.discoveredMasters = emptyList()
                                    attachment.status = LocalSetupLanStatus.UNAVAILABLE
                                    host.publishLocked()
                                    true
                                } else {
                                    clearSoftReconnectLocked(attachment)
                                    (attachment.value as? InPlaceReconnectLanClient)?.abortTransportReconnectGrace()
                                    false
                                }
                            } else false
                        }
                        if (!deferWithdrawWithinGrace) lanObservationFailed(attachment)
                        return@setupOperation
                    }
                    withSetupLock(host.gate) {
                        if (host.retiring || host.lanAttachment !== attachment) return@withSetupLock
                        abortSoftReconnectLocked(attachment)
                        attachment.endpoint = null; attachment.discoveryActive = false; attachment.discoveredMasters = emptyList()
                        attachment.status = LocalSetupLanStatus.UNKNOWN
                        host.problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED)
                    }
                }
            }
        }
    }

    /** Retained shared policy; native code supplies only actual SDK connection facts.
     * The first selection stays explicit. Recovery may select only a unique current
     * candidate matching the already approved original; a handshake still verifies it. */
    internal fun startLanClientMonitorLocked(attachment: LanClient) {
        if (attachment.connectionMonitor != null) return
        attachment.connectionMonitor = attachment.retainedScope.launch(start = CoroutineStart.LAZY) {
            var retryDelay = 1_000L
            while (currentCoroutineContext().isActive) {
                delay(retryDelay)
                val probeNeeded = withSetupLock(host.gate) {
                    if (!lanClientRetainedLocked(attachment) || attachment.status == LocalSetupLanStatus.UNKNOWN) null
                    else if (!host.activeWork && (attachment.connectedOnce || attachment.automaticResumeRequested)) {
                        attachment.status == LocalSetupLanStatus.CONNECTED
                    } else false
                } ?: return@launch

                // Probe SDK transport liveness outside gate to eliminate AB-BA lock inversion.
                val transportConnected: Boolean? = if (probeNeeded) attachment.value.transportConnectedNow() else true
                if (probeNeeded && transportConnected == null) return@launch

                var shouldRecover = false
                var shouldProbeReselection = false
                var candidateToConnect: DomainId? = null
                var enteredDiscoveryActive = false
                var inSoftReconnectGrace = false
                val keepRunning = withSetupLock(host.gate) {
                    if (!lanClientRetainedLocked(attachment) || attachment.status == LocalSetupLanStatus.UNKNOWN) false
                    else {
                        if (isSoftReconnectActiveLocked(attachment) && !isSoftReconnectWithinGraceLocked(attachment)) {
                            PosDiag.warn("setup.lan_client", "transport_reconnect_grace_expired")
                            abortSoftReconnectLocked(attachment)
                            lanObservationFailed(attachment)
                        }
                        val canAutoRecover = attachment.connectedOnce || attachment.preparedOnce || attachment.automaticResumeRequested
                        val canAutoSelectDiscovered = attachment.connectedOnce || attachment.automaticResumeRequested ||
                            attachment.consecutiveDirectRecoveryFailures > 0
                        if (!host.activeWork && canAutoRecover) {
                            if (probeNeeded && attachment.status == LocalSetupLanStatus.CONNECTED) {
                                if (transportConnected == false) {
                                    PosDiag.warn("setup.lan_client", "monitor_detected_disconnect")
                                    beginSoftReconnectOrFailLocked(attachment)
                                } else {
                                    clearSoftReconnectLocked(attachment)
                                    retryDelay = 1_000L
                                }
                            }
                            inSoftReconnectGrace = isSoftReconnectWithinGraceLocked(attachment)
                            when {
                                attachment.status == LocalSetupLanStatus.UNAVAILABLE && !attachment.networkReselectionRequired &&
                                    attachment.authenticationDenialFailure == null -> shouldRecover = true
                                attachment.status == LocalSetupLanStatus.UNAVAILABLE && attachment.networkReselectionRequired &&
                                    attachment.authenticationDenialFailure == null -> shouldProbeReselection = true
                                attachment.status == LocalSetupLanStatus.CONNECTING && attachment.discoveryActive -> {
                                    enteredDiscoveryActive = true
                                    if (canAutoSelectDiscovered) {
                                        candidateToConnect = attachment.discoveredMasters.filter { it.matchesOriginalMaster }.singleOrNull()?.candidateId
                                    }
                                }
                            }
                        }
                        true
                    }
                }
                if (!keepRunning) return@launch
                if (enteredDiscoveryActive) {
                    retryDelay = 250L
                }

                // Invoke recovery and discovery connection outside gate.
                if (shouldRecover) {
                    val observed = runCatching { host.services.observeLanNetworks().take(64).toList() }
                        .onFailure { if (it is CancellationException) throw it }.getOrNull()
                    val deferWhileInterfacesDown = withSetupLock(host.gate) {
                        if (!lanClientRetainedLocked(attachment)) return@withSetupLock false
                        if (observed != null) {
                            host.lanNetworks = observed
                            if (observed.isNotEmpty()) {
                                attachment.observedNonEmptyLanNetworks = true
                                attachment.waitingForNetworkInterfaceLogged = false
                                false
                            } else if (attachment.observedNonEmptyLanNetworks) {
                                abortSoftReconnectLocked(attachment)
                                attachment.networkReselectionRequired = true
                                host.publishLocked()
                                true
                            } else false
                        } else false
                    }
                    if (deferWhileInterfacesDown) {
                        val shouldLog = withSetupLock(host.gate) {
                            if (lanClientRetainedLocked(attachment) && !attachment.waitingForNetworkInterfaceLogged) {
                                attachment.waitingForNetworkInterfaceLogged = true
                                true
                            } else false
                        }
                        if (shouldLog) {
                            PosDiag.info("setup.lan_client", "network_interface_down_waiting",
                                fields = mapOf("retryDelayMs" to retryDelay.toString()))
                        }
                        retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
                    } else {
                        PosDiag.info("setup.lan_client", "monitor_auto_recover", fields = mapOf("retryDelayMs" to retryDelay.toString()))
                        recoverLanClient(automatic = true, replacementInput = null)
                        val immediateDiscoveryFallback = withSetupLock(host.gate) {
                            lanClientRetainedLocked(attachment) &&
                                attachment.selectedEndpoint != null &&
                                attachment.consecutiveDirectRecoveryFailures >=
                                SetupCoordinatorConstants.DIRECT_RECOVERY_DISCOVERY_FALLBACK_THRESHOLD
                        }
                        retryDelay = when {
                            immediateDiscoveryFallback -> 250L
                            inSoftReconnectGrace -> 1_000L
                            else -> (retryDelay * 2).coerceAtMost(30_000L)
                        }
                    }
                } else if (shouldProbeReselection) {
                    val observed = runCatching { host.services.observeLanNetworks().take(64).toList() }
                        .onFailure { if (it is CancellationException) throw it }.getOrNull()
                    if (observed != null) {
                        if (observed.isEmpty()) {
                            val shouldLog = withSetupLock(host.gate) {
                                if (!lanClientRetainedLocked(attachment)) false
                                else {
                                    host.lanNetworks = emptyList(); host.publishLocked()
                                    if (!attachment.waitingForNetworkInterfaceLogged) {
                                        attachment.waitingForNetworkInterfaceLogged = true
                                        true
                                    } else false
                                }
                            }
                            if (shouldLog) {
                                PosDiag.info("setup.lan_client", "network_interface_down_waiting",
                                    fields = mapOf("retryDelayMs" to retryDelay.toString()))
                            }
                        } else {
                            val replacement = withSetupLock(host.gate) {
                                if (!lanClientRetainedLocked(attachment) || !attachment.networkReselectionRequired) null
                                else {
                                    attachment.observedNonEmptyLanNetworks = true
                                    attachment.waitingForNetworkInterfaceLogged = false
                                    host.lanNetworks = observed; host.publishLocked()
                                    val currentSettings = attachment.settings
                                    if (currentSettings.matchesObservedNetwork(observed)) currentSettings.toLanInput()
                                    else {
                                        val sameInterface = observed.firstOrNull {
                                            it.interfaceName == currentSettings.lan.interfaceName && currentSettings.lan.allows(it.localAddress)
                                        }
                                        val matchingSubnet = sameInterface ?: observed.singleOrNull { currentSettings.lan.allows(it.localAddress) }
                                        matchingSubnet?.let { net -> currentSettings.toLanInput(net.interfaceName, net.localAddress) }
                                    }
                                }
                            }
                            if (replacement != null) {
                                PosDiag.info("setup.lan_client", "monitor_network_reselection_auto_recover",
                                    fields = mapOf("interfaceName" to replacement.interfaceName, "localAddress" to replacement.localAddress))
                                recoverLanClient(automatic = true, replacementInput = replacement)
                            }
                        }
                    }
                    retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
                } else {
                    candidateToConnect?.let { connectDiscoveredLanClient(it, true) }
                }
            }
        }.also { it.start() }
    }

    suspend fun syncLanHostTrustIfRunning() {
        val lanHost = withSetupLock(host.gate) {
            val current = host.lanAttachment as? LanHost
            if (current != null && current.captured && lanOwnerCurrentLocked(current)) current else null
        } ?: return
        try {
            lanHost.value.syncTrustNow()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn("setup.lan_host", "sync_trust_now_failed", error = failure)
        }
    }

    fun closeLanAttachment() {
        host.start(LocalSetupWork.CLOSING_LAN_ATTACHMENT, SetupCoordinatorConstants.LAN_ACTION_PHASES) {
            val attachment = host.lanAttachment ?: throw SetupOriginalRequired()
            setupOperation {
                host.lanLaunchRecord?.retainStop() // Durable negative intent before explicit retirement.
                try { closeLanOwned(attachment) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Throwable) {
                    PosDiag.warn("setup.lan", "close_attachment_unconfirmed",
                        fields = mapOf("isHost" to (attachment is LanHost).toString()), error = failure)
                }
            }
        }
    }

    /**
     * Switches an active TEAM Master to SOLO mode cleanly: clears the persisted LAN launch record,
     * closes the running [LanHost] (without touching the Master DB or cohost Owner session), and
     * releases the confirmed-closed [LanHost] slot so a later SOLO -> TEAM switch can start a fresh host.
     */
    suspend fun closeLanHostForSoloMode() {
        runCatching { host.lanLaunchRecord?.retainStop() }
            .onFailure { if (it is CancellationException) throw it }
        val lanHost = withSetupLock(host.gate) {
            if (host.retiring) null else host.lanAttachment as? LanHost
        } ?: return
        try {
            closeLanOwned(lanHost)
            withSetupLock(host.gate) {
                if (!host.retiring && host.lanAttachment === lanHost && lanHost.status == LocalSetupLanStatus.CLOSED) {
                    host.lanAttachment = null
                    host.publishLocked()
                }
            }
            PosDiag.info("setup.lan_host", "host_closed_for_solo_mode")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn("setup.lan_host", "host_close_for_solo_mode_failed", error = failure)
        }
    }

    /**
     * Automatically starts [LanHost] on the best available private LAN interface when switching
     * from SOLO -> TEAM on an operational cohost Master that has no active LAN attachment.
     */
    suspend fun startLanHostForTeamModeIfOperational() {
        val eligible = withSetupLock(host.gate) {
            val target = host.native as? Target ?: return@withSetupLock false
            !host.retiring &&
                host.lanAttachment == null &&
                !host.acquisitionCloseUnobserved &&
                host.view.localClientConnected &&
                target.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL &&
                !target.installedInThisLifetime
        }
        if (!eligible) return
        val observed = runCatching { host.services.observeLanNetworks().take(64).toList() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyList())
        withSetupLock(host.gate) {
            if (!host.retiring) {
                host.lanNetworks = observed
                host.publishLocked()
            }
        }
        val best = selectBestPrivateLanNetwork(observed) ?: run {
            PosDiag.info("setup.lan_host", "team_mode_switch_no_private_lan_network")
            return
        }
        val input = LocalSetupLanInput(
            allowedSubnets = listOf(best.subnet),
            interfaceName = best.interfaceName,
            localAddress = best.localAddress,
            listenPort = 0,
            advertiseHost = true,
        )
        host.start(LocalSetupWork.STARTING_LAN_HOST, SetupCoordinatorConstants.LAN_HOST_PHASES, allowLocked = true) {
            prepareLanHost(LocalSetupLanSettings.from(input), automatic = false)
        }
    }

    private fun selectBestPrivateLanNetwork(networks: List<LocalSetupLanNetwork>): LocalSetupLanNetwork? {
        val virtualTokens = listOf(
            "vethernet", "docker", "br-", "virbr", "vmnet", "vbox", "tailscale", "utun", "wg", "wsl",
            "loopback", "hyper-v", "default switch", "cni", "flannel", "tun", "tap", "awdl", "llw",
        )
        return networks
            .filter {
                com.ukkera.pos.app.setup.LocalLanPairingInviteV1.isAllowedLanInviteHost(it.localAddress) &&
                    !it.localAddress.startsWith("127.") &&
                    !it.localAddress.startsWith("169.254.")
            }
            .minByOrNull { net ->
                val iface = net.interfaceName.lowercase()
                val virtualPenalty = if (net.isVirtual || virtualTokens.any { it in iface }) 100 else 0
                val subnetRank = when {
                    net.localAddress.startsWith("192.168.") -> 0
                    net.localAddress.startsWith("10.") -> 10
                    else -> 20
                }
                virtualPenalty + subnetRank
            }
    }

    private fun newLanScope(): CoroutineScope = CoroutineScope(
        host.scope.coroutineContext.minusKey(Job) + SupervisorJob(checkNotNull(host.scope.coroutineContext[Job])),
    )

    private fun fetchRemoteBranchInfoLocked(attachment: LanClient) {
        host.selfRegistration.fetchRemoteBranchInfoLocked(
            client = attachment.value, retainedScope = attachment.retainedScope,
            isCurrentAttachmentLocked = { host.lanAttachment === attachment })
    }

    private fun lanOwnerCurrentLocked(attachment: LanAttachment): Boolean {
        if (host.retiring || host.lanAttachment !== attachment || host.native !== attachment.owner ||
            !checkNotNull(attachment.retainedScope.coroutineContext[Job]).isActive || !attachment.canObserve) return false
        return when (attachment) {
            is LanHost -> attachment.target.master === attachment.master &&
                attachment.master.mode.value == LocalMasterLifecycleMode.OPERATIONAL
            is LanClient -> attachment.target.original === attachment.original &&
                host.freshTargetOriginal === attachment.original && attachment.original.responseActionId == attachment.actionId &&
                attachment.original.verifiedMaster?.originalPairingActionId == attachment.actionId
        }
    }

    /** Retained native custody may outlive a failed transport observation. */
    private fun lanClientRetainedLocked(attachment: LanClient): Boolean =
        !host.retiring && host.lanAttachment === attachment && host.native === attachment.owner &&
            attachment.closeResult == null && checkNotNull(attachment.retainedScope.coroutineContext[Job]).isActive &&
            attachment.target.original === attachment.original && host.freshTargetOriginal === attachment.original &&
            attachment.original.responseActionId == attachment.actionId &&
            attachment.original.verifiedMaster?.originalPairingActionId == attachment.actionId

    private fun beginLanObservation(attachment: LanAttachment): Boolean = withSetupLock(host.gate) {
        if (!lanOwnerCurrentLocked(attachment)) {
            if (!host.retiring && host.lanAttachment === attachment) {
                attachment.status = LocalSetupLanStatus.UNAVAILABLE; attachment.endpoint = null
                host.problemLocked(LocalSetupProblem.NATIVE_UNAVAILABLE)
            }
            return@withSetupLock false
        }
        attachment.status = if (attachment is LanHost) LocalSetupLanStatus.STARTING else LocalSetupLanStatus.CONNECTING
        attachment.endpoint = null // A pending read never republishes a stale actual endpoint.
        host.publishLocked()
        true
    }

    private fun publishLanEndpoint(attachment: LanAttachment, endpoint: LocalSetupLanEndpoint) {
        attachment.settings.validateEndpoint(endpoint)
        when (attachment) {
            is LanHost -> require(endpoint.address == attachment.settings.lan.localAddress &&
                (attachment.settings.lan.listenPort == 0 || endpoint.port == attachment.settings.lan.listenPort))
            is LanClient -> require(endpoint == attachment.selectedEndpoint)
        }
        withSetupLock(host.gate) {
            if (!lanOwnerCurrentLocked(attachment)) {
                if (!host.retiring && host.lanAttachment === attachment) {
                    attachment.status = LocalSetupLanStatus.UNAVAILABLE; attachment.endpoint = null
                    host.problemLocked(LocalSetupProblem.NATIVE_UNAVAILABLE)
                }
                return@withSetupLock
            }
            attachment.observedEndpoint?.let { require(it == endpoint) } // No changed listener/endpoint retarget.
            attachment.observedEndpoint = endpoint; attachment.endpoint = endpoint
            attachment.status = if (attachment is LanHost) LocalSetupLanStatus.LISTENING else LocalSetupLanStatus.CONNECTED
            if (attachment is LanClient) {
                clearSoftReconnectLocked(attachment)
                attachment.connectedOnce = true; attachment.preparedOnce = true
                attachment.waitingForNetworkInterfaceLogged = false
                attachment.consecutiveDirectRecoveryFailures = 0
                startLanClientMonitorLocked(attachment); fetchRemoteBranchInfoLocked(attachment)
            }
            host.view = host.view.copy(problem = null, nativeProblem = null)
            host.publishLocked() // Endpoint observation supplies no employee/business authority.
        }
    }

    private fun lanObservationFailed(attachment: LanAttachment) = withSetupLock(host.gate) {
        if (host.retiring || host.lanAttachment !== attachment) return@withSetupLock
        val kind = if (attachment is LanHost) "host" else "client"
        if (attachment is LanClient) {
            clearSoftReconnectLocked(attachment)
            (attachment.value as? InPlaceReconnectLanClient)?.abortTransportReconnectGrace()
            withdrawLanAuthenticationLocked(attachment); attachment.discoveryActive = false; attachment.discoveredMasters = emptyList()
        }
        attachment.endpoint = null
        val denialUnconfirmed = attachment is LanClient && attachment.authenticationDenialFailure != null
        attachment.status = if (attachment.captured && !denialUnconfirmed) LocalSetupLanStatus.UNAVAILABLE else LocalSetupLanStatus.UNKNOWN
        PosDiag.warn("setup.lan", "observation_failed", fields = mapOf(
            "kind" to kind, "captured" to attachment.captured.toString(),
            "denialUnconfirmed" to denialUnconfirmed.toString(), "newStatus" to attachment.status.name))
        host.problemLocked(if (attachment.captured && !denialUnconfirmed) LocalSetupProblem.NATIVE_UNAVAILABLE else LocalSetupProblem.CLOSE_UNCONFIRMED)
    }

    suspend fun closeLanOwned(attachment: LanAttachment) {
        val selected = withSetupLock(host.gate) {
            check(host.lanAttachment === attachment)
            attachment.closeResult?.let { return@withSetupLock it to false }
            val outcome = CompletableDeferred<Unit>()
            attachment.closeResult = outcome // A failed/unknown exact close is never rearmed.
            if (attachment is LanClient) {
                clearSoftReconnectLocked(attachment)
                (attachment.value as? InPlaceReconnectLanClient)?.abortTransportReconnectGrace()
                withdrawLanAuthenticationLocked(attachment)
                attachment.livenessProbeJob?.cancel(); attachment.livenessProbeJob = null
                attachment.discoveryActive = false; attachment.discoveredMasters = emptyList()
                host.selfRegistration.clearClientStateLocked()
            }
            attachment.status = LocalSetupLanStatus.CLOSING; attachment.endpoint = null
            host.publishLocked()
            outcome to true
        }
        val outcome = selected.first
        if (!selected.second) { outcome.await(); return }
        try {
            // Callers reach this only after admitted LAN work has drained. Cancelling this
            // child fences SDK publication while the coordinator's retirement worker lives.
            attachment.retainedScope.cancel()
            attachment.closeActual()
            checkNotNull(attachment.retainedScope.coroutineContext[Job]).cancelAndJoin()
            if (attachment is LanClient) withSetupLock(host.gate) { attachment.authenticationDenialFailure }?.let { throw it }
            withSetupLock(host.gate) {
                check(host.lanAttachment === attachment)
                attachment.status = LocalSetupLanStatus.CLOSED
                if (!host.retiring) host.view = host.view.copy(problem = null, nativeProblem = null)
                host.publishLocked()
            }
            outcome.complete(Unit)
        } catch (failure: Throwable) {
            withSetupLock(host.gate) {
                attachment.status = LocalSetupLanStatus.UNKNOWN; attachment.endpoint = null
                host.problemLocked(LocalSetupProblem.CLOSE_UNCONFIRMED)
            }
            outcome.completeExceptionally(failure)
            throw failure
        }
    }

    fun lanViewLocked(): LocalSetupLanView {
        val attachment = host.lanAttachment
        if (attachment is LanHost && attachment.status in setOf(LocalSetupLanStatus.STARTING, LocalSetupLanStatus.LISTENING) &&
            (attachment.target.master !== attachment.master || attachment.master.mode.value != LocalMasterLifecycleMode.OPERATIONAL)) {
            attachment.status = LocalSetupLanStatus.UNAVAILABLE; attachment.endpoint = null
        }
        val available = attachment == null && !host.retiring && !host.view.locked && !host.activeWork && !host.acquisitionCloseUnobserved
        val target = host.native as? Target
        val fresh = host.native as? FreshDeviceTarget
        val original = fresh?.original
        return LocalSetupLanView(
            authenticationAvailable = attachment is LanClient && attachment.authenticationPublished && attachment.authentication?.isCurrent() == true,
            role = attachment?.role,
            status = attachment?.status ?: LocalSetupLanStatus.NOT_ATTACHED,
            endpoint = if (host.retiring || host.view.locked) null else attachment?.endpoint,
            hostAvailable = available && host.view.phase in SetupCoordinatorConstants.LAN_HOST_PHASES &&
                target?.master?.mode?.value == LocalMasterLifecycleMode.OPERATIONAL && !target.installedInThisLifetime,
            clientAvailable = available && host.view.phase == LocalSetupPhase.FRESH_DEVICE_PAIRING &&
                fresh != null && !fresh.lanTransferEntered && original != null && host.freshTargetOriginal === original &&
                original.responseActionId != null && original.verifiedMaster?.originalPairingActionId == original.responseActionId &&
                original.identity != null && original.possession != null && !original.continuationAttempted,
            networks = if (host.retiring || host.view.locked) emptyList() else host.lanNetworks.toList(),
            discoveryActive = !host.retiring && !host.view.locked && attachment is LanClient && attachment.discoveryActive && attachment.canObserve,
            discoveredMasters = if (host.retiring || host.view.locked || attachment !is LanClient || !attachment.canObserve) emptyList()
            else attachment.discoveredMasters.toList(),
            networkReselectionRequired = !host.retiring && !host.view.locked && attachment is LanClient && attachment.networkReselectionRequired,
        )
    }
}
