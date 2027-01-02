package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.gateway.LocalAuthenticatedClientIntentJournalSource
import com.ukkera.pos.app.gateway.LocalAuthenticationClientConnection
import com.ukkera.pos.app.gateway.LocalAuthenticationOnlyConnection
import com.ukkera.pos.app.gateway.LocalBranchDisplayLabels
import com.ukkera.pos.app.gateway.LocalClientAuthenticationBinding
import com.ukkera.pos.app.gateway.LocalClientCredentialJournal
import com.ukkera.pos.app.gateway.LocalDirectoryClientConnection
import com.ukkera.pos.app.gateway.LocalEndpointBranchGateway
import com.ukkera.pos.app.gateway.LocalRemoteBusinessClientConnection
import com.ukkera.pos.app.gateway.LocalRemoteRetailPhysicalBinding
import com.ukkera.pos.app.gateway.localPairedClientConnection
import com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupLanDiscoveredMaster
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.database.LocalMasterEmployeeCreationClient
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcClientRecoveryNetworkUnavailable
import com.ukkera.pos.rpc.LocalRpcFactoryPhase
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusOutcome
import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.security.LocalPairedDeviceCredentialJournalAction
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import kotlin.concurrent.Volatile
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Single-flight preparation helper for [SharedLocalSetupLanClient]:
 * retains partial custody/credentials as they are acquired, and on any failure clears the
 * failed [Deferred] slot plus partial references and closes those partial handles so a
 * subsequent explicit user retry can cleanly re-run preparation instead of staying poisoned.
 */
internal fun <T, C : Any, R : Any> runSingleFlightPreparation(
    scope: CoroutineScope,
    gate: Mutex,
    assignSlot: (Deferred<T>) -> Unit,
    clearSlotIfSame: (Deferred<T>) -> Unit,
    onCustodyAcquired: (C) -> Unit,
    clearCustodyIfSame: (C) -> Unit,
    onCredentialsAcquired: (R) -> Unit,
    clearCredentialsIfSame: (R) -> Unit,
    closeCustody: suspend (C) -> Unit,
    closeCredentials: suspend (R) -> Unit,
    body: suspend (reportCustody: (C) -> Unit, reportCredentials: (R) -> Unit) -> T,
): Deferred<T> {
    lateinit var created: Deferred<T>
    created = scope.async(start = CoroutineStart.LAZY) {
        var partialCustody: C? = null
        var partialCredentials: R? = null
        try {
            body(
                { native -> onCustodyAcquired(native); partialCustody = native },
                { creds -> onCredentialsAcquired(creds); partialCredentials = creds },
            )
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                gate.withLock {
                    clearSlotIfSame(created)
                    partialCredentials?.let { clearCredentialsIfSame(it) }
                    partialCustody?.let { clearCustodyIfSame(it) }
                }
                runCatching { partialCredentials?.let { closeCredentials(it) } }
                runCatching { partialCustody?.let { closeCustody(it) } }
            }
            throw failure
        }
    }
    assignSlot(created)
    created.start()
    return created
}

/** Platform-owned native credential custody anchor retained before RPC handoff/close. */
internal interface SharedLanClientCustody {
    suspend fun close()
}

/** Platform-owned paired-device credential + optional actor-intent journal bundle. */
internal interface SharedLanClientCredentials {
    val credentials: LocalClientCredentialJournal
    fun isCurrent(): Boolean
    fun activeClientArchivePruners(): List<LocalClientArchivePruner>
    fun actorIntentSource(rpc: LocalOriginalRpcClientOwner): LocalAuthenticatedClientIntentJournalSource?
    suspend fun remotePhysicalBinding(
        rpc: LocalOriginalRpcClientOwner,
        endpoint: LocalRpcRemoteDirectoryClient,
    ): LocalRemoteRetailPhysicalBinding? = null
    suspend fun close()
}

/**
 * Optional internal capability for paired LAN Clients that support bounded in-place socket
 * recovery (keeping one [LocalEndpointBranchGateway] across reconnects to the exact same pinned
 * Master while pausing all protected RPCs fail-closed with `RETRY_LATER`).
 */
internal interface InPlaceReconnectLanClient {
    fun beginTransportReconnectGrace(): Boolean
    suspend fun recoverTransportInPlace()
    fun abortTransportReconnectGrace()
    fun setTransportDropListener(listener: (() -> Unit)?) {}
}

/**
 * Shared cross-platform LAN Client state machine over [LocalOriginalRpcClientOwner] and
 * [LocalEndpointBranchGateway] (used by Desktop, Android, and iOS).
 *
 * Platform adapters supply only the OS-specific credential/intent journal acquisition hook,
 * optional OS network-permission check, and fallback branch display labels.
 */
internal class SharedLocalSetupLanClient(
    private val retainedScope: CoroutineScope,
    private val originalPairingActionId: DomainId,
    private val settings: LocalSetupLanSettings,
    private val isSourceCurrent: () -> Boolean,
    private val requireNetworkAccess: () -> Unit = {},
    private val diagComponent: String = "setup.lan_client",
    private val gatewayDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val fallbackDisplayLabels: (LocalDevicePairingApprovedMaster) -> Pair<String, String> = { approved ->
        ("Company " + approved.scope.companyId.value) to ("Branch " + approved.scope.branchId.value)
    },
    private val acquireCredentials: suspend (
        rpc: LocalOriginalRpcClientOwner,
        action: LocalPairedDeviceCredentialJournalAction,
        isCurrent: () -> Boolean,
        reportCustody: (SharedLanClientCustody) -> Unit,
        reportCredentials: (SharedLanClientCredentials) -> Unit,
    ) -> Unit,
) : LocalSetupLanClient, InPlaceReconnectLanClient {
    private val stableAttachmentBinding =
        LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random())
    private val liveConnectionFlow = MutableStateFlow<LocalAuthenticationClientConnection?>(null)
    private val liveCreationFlow = MutableStateFlow<LocalMasterEmployeeCreationClient?>(null)
    private val reconnectingFlow = MutableStateFlow(false)
    private val captured = CompletableDeferred<LocalOriginalRpcClientOwner>()
    private val gate = Mutex()
    private val stateLock = LocalSetupMonitor()
    @Volatile private var denied = false
    private val ownedJob = SupervisorJob()
    private val owned = CoroutineScope(retainedScope.coroutineContext.minusKey(Job) + ownedJob)
    private var preparing: Deferred<LocalOriginalRpcClientOwner>? = null
    private var discovering: Deferred<Unit>? = null
    private var selectedCandidateId: DomainId? = null
    private var connecting: Deferred<Unit>? = null
    private var selectedEndpoint: LocalSetupLanEndpoint? = null
    private var closing: Deferred<Unit>? = null
    private var recovering: Deferred<Unit>? = null
    private var recoveringReplacement: LocalSetupLanSettings? = null
    private var recoveringIsRecovery: Boolean = false
    private var recoveryGeneration: Long = 0L
    private var transportEverStarted: Boolean = false
    @Volatile private var activeSettings: LocalSetupLanSettings = settings
    private var networkReselectionRequired: Boolean = false
    @Volatile private var transportChanging: Boolean = false
    @Volatile private var custody: SharedLanClientCustody? = null
    @Volatile private var credentials: SharedLanClientCredentials? = null
    @Volatile private var authentication: LanAuthentication? = null
    @Volatile private var transportDropListener: (() -> Unit)? = null
    private val retired = CompletableDeferred<Unit>()
    private var denialFailure: Throwable? = null

    init {
        retainedScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                retired.await()
            } finally {
                withContext(NonCancellable) {
                    try {
                        close()
                    } catch (_: Exception) {
                        /* Owner remains retained. */
                    }
                }
            }
        }
    }

    fun capture(value: LocalOriginalRpcClientOwner) {
        check(captured.complete(value))
    }

    fun retainFailure(failure: Throwable) {
        captured.completeExceptionally(failure)
    }

    fun requireSelection(scope: CoroutineScope, actionId: DomainId, selection: LocalSetupLanSettings) {
        check(retainedScope === scope && originalPairingActionId == actionId && activeSettings.sameSelection(selection)) {
            "Original Client attachment differs"
        }
    }

    fun owns(value: LocalSetupLanAuthentication): Boolean = withSetupLock(stateLock) {
        authentication === value && value.isCurrent()
    }

    fun activeClientArchivePruners(): List<LocalClientArchivePruner> =
        credentials?.activeClientArchivePruners().orEmpty()

    private fun current(): Boolean =
        !denied && isSourceCurrent() && retainedScope.coroutineContext[Job]?.isActive == true

    private fun workCurrent(): Boolean = current() && !transportChanging

    private fun recordDenialFailure(failure: Throwable) {
        withSetupLock(stateLock) {
            if (denialFailure == null) denialFailure = failure
        }
    }

    private fun currentDenialFailure(): Throwable? = withSetupLock(stateLock) { denialFailure }

    override val discoveredMasters: Flow<List<LocalSetupLanDiscoveredMaster>> = flow {
        captured.await().discoveredMasters.collect { entries ->
            emit(
                if (current()) {
                    entries.map { entry ->
                        LocalSetupLanDiscoveredMaster(
                            candidateId = entry.candidateId,
                            displayName = entry.displayName,
                            fingerprint = entry.fingerprint,
                            matchesOriginalMaster = entry.matchesOriginalMaster,
                        )
                    }
                } else {
                    emptyList()
                },
            )
        }
    }

    private suspend fun prepareOwned(): LocalOriginalRpcClientOwner {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(current()) { "Original Client attachment is retired" }
            preparing ?: runSingleFlightPreparation(
                scope = owned,
                gate = gate,
                assignSlot = { preparing = it },
                clearSlotIfSame = { if (preparing === it) preparing = null },
                onCustodyAcquired = { custody = it },
                clearCustodyIfSame = { if (custody === it) custody = null },
                onCredentialsAcquired = { credentials = it },
                clearCredentialsIfSame = { if (credentials === it) credentials = null },
                closeCustody = { it.close() },
                closeCredentials = { it.close() },
            ) { reportCustody, reportCredentials ->
                val rpc = captured.await()
                settings.credentialAction?.let { action ->
                    check(current())
                    acquireCredentials(rpc, action, ::current, reportCustody, reportCredentials)
                }
                check(current())
                rpc
            }
        }
        val rpc = pending.await()
        currentCoroutineContext().ensureActive()
        check(current())
        return rpc
    }

    override suspend fun startDiscovery() {
        requireNetworkAccess()
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(workCurrent() && recovering?.isCompleted != false && selectedEndpoint == null && selectedCandidateId == null) {
                "Original Client discovery is unavailable"
            }
            discovering ?: run {
                lateinit var created: Deferred<Unit>
                created = owned.async(start = CoroutineStart.LAZY) {
                    val rpc = try {
                        prepareOwned()
                    } catch (failure: Throwable) {
                        withContext(NonCancellable) {
                            gate.withLock { if (discovering === created) discovering = null }
                        }
                        throw failure
                    }
                    requireNetworkAccess()
                    rpc.startDiscovery()
                    check(current())
                }
                recovering = null
                discovering = created
                transportEverStarted = true
                created.start()
                created
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock { check(workCurrent() && discovering === pending) { "Original discovery generation is retired" } }
    }

    override suspend fun connect(endpoint: LocalSetupLanEndpoint) {
        requireNetworkAccess()
        connectSelected(endpoint, null, maxNegotiationAttempts = MANUAL_CONNECT_NEGOTIATION_ATTEMPTS)
    }

    override suspend fun connectForAutomaticRecovery(endpoint: LocalSetupLanEndpoint) {
        requireNetworkAccess()
        connectSelected(endpoint, null, maxNegotiationAttempts = AUTO_RECOVERY_DIRECT_ATTEMPTS)
    }

    override suspend fun connectDiscovered(candidateId: DomainId) {
        requireNetworkAccess()
        connectSelected(null, candidateId, maxNegotiationAttempts = MANUAL_CONNECT_NEGOTIATION_ATTEMPTS)
    }

    private suspend fun connectSelected(
        endpoint: LocalSetupLanEndpoint?,
        candidateId: DomainId?,
        maxNegotiationAttempts: Int = MANUAL_CONNECT_NEGOTIATION_ATTEMPTS,
    ) {
        currentCoroutineContext().ensureActive()
        check((endpoint == null) != (candidateId == null))
        val totalStart = TimeSource.Monotonic.markNow()
        var createdHere = false
        var prepareOwnedMs = 0L
        var rpcConnectMs = 0L
        var publishAuthMs = 0L
        var branchInfoMs = 0L
        val pending = gate.withLock {
            check(workCurrent() && recovering?.isCompleted != false) { "Original Client attachment is retired" }
            endpoint?.let { activeSettings.validateEndpoint(it) }
            if (connecting != null) {
                check(selectedEndpoint == endpoint && selectedCandidateId == candidateId) {
                    "Selected Master differs"
                }
            }
            connecting ?: run {
                createdHere = true
                lateinit var created: Deferred<Unit>
                created = owned.async(start = CoroutineStart.LAZY) {
                    val prepStart = TimeSource.Monotonic.markNow()
                    val rpc = try {
                        prepareOwned()
                    } catch (failure: Throwable) {
                        withContext(NonCancellable) {
                            gate.withLock {
                                if (connecting === created) {
                                    connecting = null
                                    selectedEndpoint = null
                                    selectedCandidateId = null
                                }
                            }
                        }
                        throw failure
                    }
                    prepareOwnedMs = prepStart.elapsedNow().inWholeMilliseconds
                    requireNetworkAccess()
                    val connectStart = TimeSource.Monotonic.markNow()
                    if (endpoint != null) {
                        connectEndpointWithRecovery(
                            rpc,
                            activeSettings.validateEndpoint(endpoint),
                            maxAttempts = maxNegotiationAttempts,
                        )
                    } else {
                        connectDiscoveredWithRecovery(rpc, checkNotNull(candidateId))
                    }
                    rpcConnectMs = connectStart.elapsedNow().inWholeMilliseconds
                    val publishStart = TimeSource.Monotonic.markNow()
                    branchInfoMs = publishAuthentication(rpc)
                    publishAuthMs = publishStart.elapsedNow().inWholeMilliseconds
                }
                selectedEndpoint = endpoint
                selectedCandidateId = candidateId
                recovering = null
                connecting = created
                transportEverStarted = true
                created.start()
                created
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock { check(workCurrent() && connecting === pending) { "Original Client generation is retired" } }
        if (!createdHere) {
            val rpc = captured.await()
            // Reobserve the same physical session when adopting an existing connecting deferred;
            // never acquire another owner or journal.
            if (endpoint != null) rpc.connect(activeSettings.validateEndpoint(endpoint))
            else rpc.connectDiscovered(checkNotNull(candidateId))
        }
        withSetupLock(stateLock) { authentication }?.let { check(it.isCurrent()) }
        val totalMs = totalStart.elapsedNow().inWholeMilliseconds
        PosDiag.info(
            component = diagComponent,
            event = "connect_selected_timing",
            latencyMs = totalMs,
            fields = mapOf(
                "prepareOwnedMs" to prepareOwnedMs,
                "rpcConnectMs" to rpcConnectMs,
                "publishAuthMs" to publishAuthMs,
                "branchInfoMs" to branchInfoMs,
                "totalMs" to totalMs,
                "createdHere" to createdHere,
            ),
        )
    }

    private suspend fun connectEndpointWithRecovery(
        rpc: LocalOriginalRpcClientOwner,
        endpoint: RpcEndpoint,
        maxAttempts: Int = MANUAL_CONNECT_NEGOTIATION_ATTEMPTS,
    ) {
        var attempt = 0
        var waitMs = 250L
        while (true) {
            if (attempt > 0) rpc.recoverTransport()
            try {
                rpc.connect(endpoint)
                return
            } catch (failure: RpcFailure) {
                val isNegotiationRace = failure.kind == RpcFailureKind.NotConnected &&
                    failure.phase == RpcFailurePhase.Negotiation &&
                    failure.executionEvidence == RpcExecutionEvidence.NotSent
                if (!isNegotiationRace || ++attempt >= maxAttempts) throw failure
                PosDiag.warn(
                    component = diagComponent,
                    event = "connect_negotiation_retry",
                    fields = mapOf(
                        "address" to endpoint.address,
                        "port" to endpoint.port.toString(),
                        "attempt" to attempt.toString(),
                        "nextDelayMs" to waitMs.toString(),
                    ),
                    error = failure,
                )
                delay(waitMs)
                waitMs = minOf(2_000L, waitMs * 2L)
            }
        }
    }

    private suspend fun connectDiscoveredWithRecovery(
        rpc: LocalOriginalRpcClientOwner,
        candidateId: DomainId,
    ) {
        var attempt = 0
        var waitMs = 250L
        while (true) {
            try {
                rpc.connectDiscovered(candidateId)
                return
            } catch (failure: RpcFailure) {
                val isNegotiationRace = failure.kind == RpcFailureKind.NotConnected &&
                    failure.phase == RpcFailurePhase.Negotiation &&
                    failure.executionEvidence == RpcExecutionEvidence.NotSent
                if (!isNegotiationRace || ++attempt >= 6) throw failure
                PosDiag.warn(
                    component = diagComponent,
                    event = "connect_discovered_negotiation_retry",
                    fields = mapOf(
                        "candidateId" to candidateId.value,
                        "attempt" to attempt.toString(),
                        "nextDelayMs" to waitMs.toString(),
                    ),
                    error = failure,
                )
                delay(waitMs)
                waitMs = minOf(2_000L, waitMs * 2L)
            }
        }
    }

    private suspend fun publishAuthentication(rpc: LocalOriginalRpcClientOwner): Long {
        check(workCurrent())
        var branchInfoMs = 0L
        val journal = credentials
        if (journal != null) {
            val approved = checkNotNull(rpc.approvedMaster.value)
            check(
                journal.credentials.owner.scope == approved.scope &&
                    journal.credentials.owner.deviceId == approved.targetDeviceId &&
                    journal.isCurrent(),
            )
            val branchInfoStart = TimeSource.Monotonic.markNow()
            val branchInfo = try {
                withTimeoutOrNull(BRANCH_INFO_TIMEOUT_MILLIS) {
                    rpc.fetchSelfRegistrationBranchInfo()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            branchInfoMs = branchInfoStart.elapsedNow().inWholeMilliseconds
            val (fallbackCompany, fallbackBranch) = fallbackDisplayLabels(approved)
            val labels = LocalBranchDisplayLabels(
                scope = approved.scope,
                companyName = branchInfo?.companyName?.takeIf { it.isNotBlank() } ?: fallbackCompany,
                branchName = branchInfo?.branchName?.takeIf { it.isNotBlank() } ?: fallbackBranch,
                branchCurrency = branchInfo?.currencyCode?.let { code ->
                    Currency.entries.firstOrNull { it.name == code }
                } ?: Currency.EGP,
            )
            val profile = settings.workflow.masterRpcProfile()
            val existing = withSetupLock(stateLock) { authentication }
            if (profile != null) {
                val endpoint = rpc.directoryClient(profile)
                val intents = checkNotNull(journal.actorIntentSource(rpc)) { "Actor pending journal is unavailable" }
                check(endpoint.isCurrent() && journal.isCurrent() && current())
                // Same retained original Client; the Master authorizes every business call.
                val creation = rpc.employeeCreationClient(endpoint)
                check(creation.isCurrent() && endpoint.isCurrent() && current())
                val connection = localPairedClientConnection(
                    authentication = endpoint,
                    connectionId = endpoint.connectionId,
                    identity = journal.credentials.owner,
                    labels = labels,
                    profile = profile,
                    acquirePhysicalBinding = { journal.remotePhysicalBinding(rpc, endpoint) },
                ) { workCurrent() && journal.isCurrent() && endpoint.isCurrent() }
                if (existing != null && existing.canRebindFor(journal)) {
                    existing.actualGateway.rebindRemoteConnection(
                        newConnection = connection,
                        onPublishLive = {
                            liveCreationFlow.value = creation
                            liveConnectionFlow.value = connection
                            existing.updateRpcCurrent(endpoint::isCurrent)
                        },
                        onComplete = { reconnectingFlow.value = false },
                    )
                    check(existing.isCurrent())
                } else {
                    liveCreationFlow.value = creation
                    liveConnectionFlow.value = connection
                    reconnectingFlow.value = false
                    val gateway = when (connection) {
                        is LocalRemoteBusinessClientConnection -> LocalEndpointBranchGateway.remoteBusinessRebindable(
                            connections = liveConnectionFlow,
                            credentials = journal.credentials,
                            intents = intents,
                            creationFlow = liveCreationFlow,
                            reconnecting = reconnectingFlow,
                            stableRemoteBinding = stableAttachmentBinding,
                            dispatcher = gatewayDispatcher,
                            onTransportDropDetected = { transportDropListener?.invoke() },
                        )
                        is LocalDirectoryClientConnection -> LocalEndpointBranchGateway.directoryWithEmployeeCreationRebindable(
                            connections = liveConnectionFlow,
                            credentials = journal.credentials,
                            intents = intents,
                            profile = profile,
                            creationFlow = liveCreationFlow,
                            reconnecting = reconnectingFlow,
                            stableRemoteBinding = stableAttachmentBinding,
                            dispatcher = gatewayDispatcher,
                            onTransportDropDetected = { transportDropListener?.invoke() },
                        )
                        else -> error("Business workflow attachment is absent")
                    }
                    val attachment = LanAuthentication(gateway, journal, endpoint::isCurrent)
                    withSetupLock(stateLock) { authentication = attachment } // Retain before checks/delivery; close owns the gateway.
                    check(attachment.isCurrent())
                }
            } else {
                val service = rpc.authenticationService()
                check(service.isCurrent())
                val connection = localPairedClientConnection(
                    authentication = service,
                    connectionId = service.connectionId,
                    identity = journal.credentials.owner,
                    labels = labels,
                    profile = null,
                ) { workCurrent() && journal.isCurrent() && service.isCurrent() } as LocalAuthenticationOnlyConnection
                if (existing != null && existing.canRebindFor(journal)) {
                    existing.actualGateway.rebindRemoteConnection(
                        newConnection = connection,
                        onPublishLive = {
                            liveCreationFlow.value = null
                            liveConnectionFlow.value = connection
                            existing.updateRpcCurrent(service::isCurrent)
                        },
                        onComplete = { reconnectingFlow.value = false },
                    )
                    check(existing.isCurrent())
                } else {
                    liveCreationFlow.value = null
                    liveConnectionFlow.value = connection
                    reconnectingFlow.value = false
                    val gateway = LocalEndpointBranchGateway.authenticationOnlyRebindable(
                        connections = liveConnectionFlow,
                        credentials = journal.credentials,
                        reconnecting = reconnectingFlow,
                        stableRemoteBinding = stableAttachmentBinding,
                        dispatcher = gatewayDispatcher,
                        onTransportDropDetected = { transportDropListener?.invoke() },
                    )
                    val attachment = LanAuthentication(gateway, journal, service::isCurrent)
                    withSetupLock(stateLock) { authentication = attachment } // Retain before checks/delivery; close owns the gateway.
                    check(attachment.isCurrent())
                }
            }
        }
        return branchInfoMs
    }

    private fun sameRecoverySelection(a: LocalSetupLanSettings?, b: LocalSetupLanSettings?): Boolean =
        when {
            a == null && b == null -> true
            a != null && b != null -> a.sameSelection(b)
            else -> false
        }

    override fun setTransportDropListener(listener: (() -> Unit)?) {
        transportDropListener = listener
    }

    override fun beginTransportReconnectGrace(): Boolean {
        if (!current()) return false
        val auth = withSetupLock(stateLock) { authentication } ?: return false
        if (!auth.canPreserveAcrossReconnect()) return false
        auth.actualGateway.markTransportReconnecting(true)
        reconnectingFlow.value = true
        liveConnectionFlow.value = null
        liveCreationFlow.value = null
        return true
    }

    override fun abortTransportReconnectGrace() {
        reconnectingFlow.value = false
        liveConnectionFlow.value = null
        liveCreationFlow.value = null
        withSetupLock(stateLock) { authentication }?.let { auth ->
            auth.actualGateway.abortTransportReconnectGrace()
            auth.denyNewWork()
        }
    }

    override suspend fun recoverTransport(): Unit = recoverTransportInternal(replacement = null, preserveSession = false)

    override suspend fun recoverTransportInPlace(): Unit = recoverTransportInternal(replacement = null, preserveSession = true)

    override suspend fun retireTransportForReselection() {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(current() && closing == null) { "Original Client attachment is retired" }
            if (networkReselectionRequired && recovering == null) return
            recovering ?: run {
                check(
                    preparing?.isCompleted == true &&
                        preparing?.isCancelled == false &&
                        (transportEverStarted || discovering != null || connecting != null),
                ) { "Original native preparation is unconfirmed" }
                ++recoveryGeneration
                val oldDiscovery = discovering
                val oldConnection = connecting
                transportChanging = true
                reconnectingFlow.value = false
                liveConnectionFlow.value = null
                liveCreationFlow.value = null
                try {
                    withSetupLock(stateLock) { authentication }?.denyNewWork()
                } catch (failure: Throwable) {
                    recordDenialFailure(failure)
                }
                lateinit var created: Deferred<Unit>
                created = owned.async(start = CoroutineStart.LAZY) {
                    oldDiscovery?.join()
                    oldConnection?.join()
                    withSetupLock(stateLock) { authentication }?.let { old ->
                        old.denyNewWork()
                        old.actualGateway.closeAndAwait()
                    }
                    currentDenialFailure()?.let { throw it }
                    val rpc = checkNotNull(preparing).await()
                    rpc.retireTransportForReselection()
                    gate.withLock {
                        check(current() && closing == null && credentials?.isCurrent() != false) {
                            "Recovered native Client attachment is retired"
                        }
                        withSetupLock(stateLock) { authentication = null }
                        discovering = null
                        connecting = null
                        selectedEndpoint = null
                        selectedCandidateId = null
                        networkReselectionRequired = true
                        if (recovering === created) {
                            recovering = null
                            recoveringReplacement = null
                            recoveringIsRecovery = false
                        }
                    }
                }
                recovering = created
                recoveringReplacement = null
                recoveringIsRecovery = false
                created.start()
                created
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
    }

    override suspend fun recoverTransport(replacement: LocalSetupLanSettings?) =
        recoverTransportInternal(replacement = replacement, preserveSession = false)

    private suspend fun recoverTransportInternal(
        replacement: LocalSetupLanSettings?,
        preserveSession: Boolean,
    ) {
        requireNetworkAccess()
        currentCoroutineContext().ensureActive()
        while (true) {
            var toAwaitBeforeRetry: Deferred<Unit>? = null
            var myGeneration = 0L
            val pending: Deferred<Unit>? = gate.withLock {
                check(current() && closing == null) { "Original Client attachment is retired" }
                if (replacement != null) {
                    require(activeSettings.sameCustodyAndWorkflow(replacement)) {
                        "Network reselection cannot change workflow or device credential store"
                    }
                }
                val inFlight = recovering
                if (inFlight != null) {
                    if (recoveringIsRecovery && sameRecoverySelection(recoveringReplacement, replacement)) {
                        myGeneration = recoveryGeneration
                        inFlight
                    } else {
                        toAwaitBeforeRetry = inFlight
                        null
                    }
                } else {
                    check(
                        preparing?.isCompleted == true &&
                            preparing?.isCancelled == false &&
                            (networkReselectionRequired || transportEverStarted || discovering != null || connecting != null),
                    ) { "Original native preparation is unconfirmed" }
                    myGeneration = ++recoveryGeneration
                    val oldDiscovery = discovering
                    val oldConnection = connecting
                    val retainGateway = preserveSession && replacement == null &&
                        withSetupLock(stateLock) { authentication }?.canPreserveAcrossReconnect() == true
                    transportChanging = true // Deny every old connection closure before draining it.
                    if (retainGateway) {
                        beginTransportReconnectGrace()
                    } else {
                        reconnectingFlow.value = false
                        liveConnectionFlow.value = null
                        liveCreationFlow.value = null
                        try {
                            withSetupLock(stateLock) { authentication }?.denyNewWork()
                        } catch (failure: Throwable) {
                            recordDenialFailure(failure)
                        }
                    }
                    lateinit var created: Deferred<Unit>
                    created = owned.async(start = CoroutineStart.LAZY) {
                        var rpcRecoverEntered = false
                        var rpc: LocalOriginalRpcClientOwner? = null
                        try {
                            oldDiscovery?.join()
                            oldConnection?.join()
                            if (!retainGateway) {
                                withSetupLock(stateLock) { authentication }?.let { old ->
                                    old.denyNewWork()
                                    old.actualGateway.closeAndAwait()
                                }
                            }
                            currentDenialFailure()?.let { throw it }
                            val owner = checkNotNull(preparing).await()
                            rpc = owner
                            requireNetworkAccess()
                            rpcRecoverEntered = true
                            try {
                                owner.recoverTransport(replacement?.lan)
                            } catch (networkUnavailable: LocalRpcClientRecoveryNetworkUnavailable) {
                                // Departed network requires reselection: never hold an active session open.
                                reconnectingFlow.value = false
                                liveConnectionFlow.value = null
                                liveCreationFlow.value = null
                                withSetupLock(stateLock) { authentication }?.let { old ->
                                    old.denyNewWork()
                                    old.actualGateway.closeAndAwait()
                                }
                                gate.withLock {
                                    if (current() && closing == null) {
                                        withSetupLock(stateLock) { authentication = null }
                                        discovering = null
                                        connecting = null
                                        selectedEndpoint = null
                                        selectedCandidateId = null
                                        networkReselectionRequired = true
                                        if (recovering === created) {
                                            recovering = null
                                            recoveringReplacement = null
                                            recoveringIsRecovery = false
                                        }
                                    }
                                }
                                throw LocalSetupLanClientNetworkUnavailable(cause = networkUnavailable)
                            }
                            gate.withLock {
                                check(current() && closing == null && credentials?.isCurrent() != false) {
                                    "Recovered native Client attachment is retired"
                                }
                                if (replacement != null) activeSettings = replacement
                                networkReselectionRequired = false
                                if (!retainGateway) {
                                    withSetupLock(stateLock) { authentication = null }
                                }
                                discovering = null
                                connecting = null
                                selectedEndpoint = null
                                selectedCandidateId = null
                                if (recovering === created) {
                                    recovering = null
                                    recoveringReplacement = null
                                    recoveringIsRecovery = false
                                }
                                transportChanging = false
                            }
                        } catch (networkUnavailable: LocalSetupLanClientNetworkUnavailable) {
                            throw networkUnavailable
                        } catch (failure: Throwable) {
                            val closureConfirmed = currentDenialFailure() == null && (
                                !rpcRecoverEntered ||
                                    networkReselectionRequired ||
                                    rpc?.phase?.value == LocalRpcFactoryPhase.CLOSED
                                )
                            if (closureConfirmed) {
                                gate.withLock {
                                    if (current() && closing == null && recovering === created) {
                                        recovering = null
                                        recoveringReplacement = null
                                        recoveringIsRecovery = false
                                    }
                                }
                            }
                            throw failure
                        }
                    }
                    recovering = created
                    recoveringReplacement = replacement
                    recoveringIsRecovery = true
                    created.start()
                    created
                }
            }
            val awaitFirst = toAwaitBeforeRetry
            if (awaitFirst != null) {
                awaitFirst.join()
                currentCoroutineContext().ensureActive()
                val stillRetained = gate.withLock { recovering === awaitFirst }
                if (stillRetained) {
                    awaitFirst.await()
                }
                continue
            }
            checkNotNull(pending).await()
            currentCoroutineContext().ensureActive()
            gate.withLock {
                check(workCurrent() && recoveryGeneration == myGeneration) {
                    "Native Client recovery is retired"
                }
            }
            return
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun transportConnectedNow(): Boolean {
        if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return false
        return try {
            captured.getCompleted().transportConnectedNow()
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun authentication(): LocalSetupLanAuthentication? {
        currentCoroutineContext().ensureActive()
        check(workCurrent())
        return withSetupLock(stateLock) { authentication }?.takeIf { it.isCurrent() }
    }

    override suspend fun fetchSelfRegistrationBranchInfo(): LocalBranchRegistrationInfoV1? {
        currentCoroutineContext().ensureActive()
        if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return null
        val res = captured.await().fetchSelfRegistrationBranchInfo() ?: return null
        val bType = runCatching { LocalBusinessType.valueOf(res.businessType) }.getOrNull() ?: return null
        return LocalBranchRegistrationInfoV1(
            branchName = res.branchName,
            companyName = res.companyName,
            businessType = bType,
            currencyCode = res.currencyCode,
        )
    }

    override suspend fun submitRemoteEmployeeRegistration(
        requestId: DomainId,
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: LocalEmployeeRolePreset,
        requestedActions: Set<SecurityAction>,
        sourceDeviceName: String,
    ): LocalSelfRegistrationStatus? {
        return try {
            currentCoroutineContext().ensureActive()
            if (!workCurrent() || !captured.isCompleted || captured.isCancelled) return null
            val res = captured.await().submitSelfRegistration(
                requestId = requestId,
                displayName = displayName,
                login = login,
                password = password,
                requestedRole = requestedRole.name,
                requestedActions = requestedActions.map { it.name }.sorted(),
                sourceDeviceName = sourceDeviceName,
            ) ?: return null
            runCatching { LocalSelfRegistrationStatus.valueOf(res.status) }.getOrNull()
        } finally {
            password.fill('\u0000')
        }
    }

    override suspend fun queryRemoteEmployeeRegistrationStatus(
        requestId: DomainId,
    ): LocalSelfRegistrationStatus? =
        (queryRemoteEmployeeRegistrationStatusOutcome(requestId) as? LocalRemoteSelfRegistrationPollOutcome.Status)?.status

    override suspend fun queryRemoteEmployeeRegistrationStatusOutcome(
        requestId: DomainId,
    ): LocalRemoteSelfRegistrationPollOutcome {
        currentCoroutineContext().ensureActive()
        if (!workCurrent() || !captured.isCompleted || captured.isCancelled) {
            return LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable
        }
        return when (val outcome = captured.await().querySelfRegistrationStatusOutcome(requestId)) {
            is LocalRpcSelfRegistrationStatusOutcome.Status -> {
                val parsed = runCatching {
                    LocalSelfRegistrationStatus.valueOf(outcome.response.status)
                }.getOrNull()
                if (parsed != null) LocalRemoteSelfRegistrationPollOutcome.Status(parsed)
                else LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable
            }
            LocalRpcSelfRegistrationStatusOutcome.NotFound ->
                LocalRemoteSelfRegistrationPollOutcome.NotFound
            LocalRpcSelfRegistrationStatusOutcome.TransientUnavailable ->
                LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable
        }
    }

    private inner class LanAuthentication(
        val actualGateway: LocalEndpointBranchGateway,
        private val journal: SharedLanClientCredentials,
        @Volatile private var rpcCurrent: () -> Boolean,
    ) : LocalSetupLanAuthentication {
        @Volatile private var locallyDenied = false
        override val gateway: BranchUiGateway get() = actualGateway
        fun canPreserveAcrossReconnect(): Boolean =
            !locallyDenied && current() && withSetupLock(stateLock) { authentication === this } &&
                journal.isCurrent() && actualGateway.configured
        fun canRebindFor(nextJournal: SharedLanClientCredentials): Boolean =
            !locallyDenied && workCurrent() && withSetupLock(stateLock) { authentication === this } &&
                journal === nextJournal && journal.isCurrent() && actualGateway.configured
        fun updateRpcCurrent(next: () -> Boolean) {
            rpcCurrent = next
        }
        override fun isCurrent(): Boolean {
            val inGrace = reconnectingFlow.value || actualGateway.isInReconnectGrace()
            return !locallyDenied && (workCurrent() || (inGrace && current())) &&
                withSetupLock(stateLock) { authentication === this } &&
                journal.isCurrent() && (inGrace || rpcCurrent()) && actualGateway.configured
        }
        override fun denyNewWork() {
            locallyDenied = true
            reconnectingFlow.value = false
            liveConnectionFlow.value = null
            liveCreationFlow.value = null
            actualGateway.close()
        }
    }

    override suspend fun close(): Unit = withContext(NonCancellable) {
        denied = true
        try {
            withSetupLock(stateLock) { authentication }?.denyNewWork()
        } catch (failure: Throwable) {
            recordDenialFailure(failure)
        }
        val pending = gate.withLock {
            closing ?: owned.async(start = CoroutineStart.LAZY) {
                var failure: Throwable? = null
                suspend fun attempt(action: suspend () -> Unit) {
                    try {
                        action()
                    } catch (caught: Throwable) {
                        val existing = failure
                        if (existing == null) failure = caught else if (existing !== caught) existing.addSuppressed(caught)
                    }
                }
                attempt { gate.withLock { recovering }?.join() }
                attempt { gate.withLock { preparing }?.join() }
                attempt { gate.withLock { discovering }?.join() }
                attempt { gate.withLock { connecting }?.join() }
                attempt { withSetupLock(stateLock) { authentication }?.actualGateway?.closeAndAwait() }
                attempt { captured.await().close() }
                attempt { credentials?.close() }
                attempt { custody?.close() }
                currentDenialFailure()?.let { caught ->
                    val existing = failure
                    if (existing == null) failure = caught else if (existing !== caught) existing.addSuppressed(caught)
                }
                failure?.let { throw it }
                retired.complete(Unit)
                Unit
            }.also { closing = it; it.start() }
        }
        pending.await()
        ownedJob.cancelAndJoin()
    }

    private companion object {
        const val BRANCH_INFO_TIMEOUT_MILLIS = 2_000L
        const val MANUAL_CONNECT_NEGOTIATION_ATTEMPTS = 6
        const val AUTO_RECOVERY_DIRECT_ATTEMPTS = 1
    }
}
