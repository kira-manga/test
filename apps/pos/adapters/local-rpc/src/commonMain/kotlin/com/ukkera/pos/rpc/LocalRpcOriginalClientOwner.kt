package com.ukkera.pos.rpc

import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.security.LocalDevicePairingSdkOriginal
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.database.LocalMasterClientRpcBridgeV1
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LocalMasterRpcBusinessAccess
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcDiscoveredHost
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcSelectedHost
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/** Genuine native original read/close seam; it has no acquisition or repair operation. */
internal interface LocalRpcOriginalClientSource {
    suspend fun recoverOriginal(): LocalDevicePairingSdkOriginal
    suspend fun close()
}

/**
 * One existing-original handoff, retained by the application before its first read.
 * Native source close must actually return before the shared official factory is retained
 * and acquired. The factory owner supplies all actual role acquisition and cleanup behavior.
 * Failed operations are cached; unknown cleanup keeps this holder and its exact source/factory.
 * The selected-Master route consumes only the coordinated qualified native readback, while
 * the existing identity-only route makes no selection claim. Explicit recoverable native roots
 * may replace only the transport generation after draining work and confirming whole-role close.
 */
internal class LocalRpcOriginalClientOwner private constructor(
    applicationScope: CoroutineScope,
    private val parent: Job,
    private val identitySource: LocalRpcOriginalClientSource?,
    private val selectedMasterSource: LocalRpcSelectedMasterClientSource?,
    private val platform: () -> RpcPlatform,
    private val lan: OrganizationLan,
    private val providedTrustStore: RpcTrustStore?,
    private val onConfirmedClose: () -> Unit,
    private val recoverableTransport: Boolean,
) {
    /** Existing identity-only composition; it cannot establish a selected Master. */
    constructor(
        applicationScope: CoroutineScope,
        parent: Job,
        source: LocalRpcOriginalClientSource,
        platform: () -> RpcPlatform,
        lan: OrganizationLan,
        trustStore: RpcTrustStore,
        onConfirmedClose: () -> Unit,
    ) : this(applicationScope, parent, source, null, platform, lan, trustStore, onConfirmedClose, false)

    /** Production selected-Master composition accepts no external store or approval DATA. */
    constructor(
        applicationScope: CoroutineScope,
        parent: Job,
        source: LocalRpcSelectedMasterClientSource,
        platform: () -> RpcPlatform,
        lan: OrganizationLan,
        onConfirmedClose: () -> Unit,
    ) : this(applicationScope, parent, null, source, platform, lan, null, onConfirmedClose, false)

    /** Explicit selected-original route retaining native custody across confirmed transport close. */
    constructor(
        applicationScope: CoroutineScope,
        parent: Job,
        source: LocalRpcSelectedMasterClientSource,
        platform: () -> RpcPlatform,
        lan: OrganizationLan,
        recoverableTransport: Boolean,
        onConfirmedClose: () -> Unit,
    ) : this(applicationScope, parent, null, source, platform, lan, null, onConfirmedClose, recoverableTransport)

    private val gate = Mutex()
    private val state = MutableStateFlow(LocalRpcFactoryPhase.NEW)
    val phase: StateFlow<LocalRpcFactoryPhase> = state.asStateFlow()
    private val originalData = MutableStateFlow<LocalDevicePairingSdkOriginal?>(null)
    val original: StateFlow<LocalDevicePairingSdkOriginal?> = originalData.asStateFlow()
    private val approvedMasterData = MutableStateFlow<LocalDevicePairingApprovedMaster?>(null)
    /** Immutable selected-original identification; it does not assert a current grant. */
    val approvedMaster: StateFlow<LocalDevicePairingApprovedMaster?> = approvedMasterData.asStateFlow()
    private val ownerJob: Job = SupervisorJob()
    private val scope = CoroutineScope(applicationScope.coroutineContext.minusKey(Job) + ownerJob)
    private var acquisition: Deferred<RpcLocalIdentity>? = null
    private var connection: Deferred<Unit>? = null
    private var selectedEndpoint: RpcEndpoint? = null
    private var selectedDiscoveryId: DomainId? = null
    private var discoveryStarting: Deferred<Unit>? = null
    private var discoveryObserver: Job? = null
    private var discoveryEntries: Map<DomainId, RpcDiscoveredHost> = emptyMap()
    private val discoveryData = MutableStateFlow<List<LocalRpcDiscoveredMaster>>(emptyList())
    val discoveredMasters: StateFlow<List<LocalRpcDiscoveredMaster>> = discoveryData.asStateFlow()
    private var sourceClosing: Deferred<Unit>? = null
    private var closing: Deferred<Unit>? = null
    private var transportRecovery: Deferred<RpcLocalIdentity>? = null
    private var reselectionRetirement: Deferred<Unit>? = null
    private var currentLan: OrganizationLan = lan
    private var recoveryClosedForReselection: Boolean = false
    private var factory: LocalRpcFactoryOwner? = null
    internal var cachedBranchInfoForFactory: Pair<LocalRpcFactoryOwner, LocalRpcBranchInfoResponse>? = null
    private val observedTransport = MutableStateFlow<LocalRpcFactoryOwner?>(null)
    private var remoteAuthentication: LocalRpcRemoteAuthenticationService? = null
    private var remoteDirectory: LocalRpcRemoteDirectoryClient? = null
    private class CachedDirectoryActor(
        val bridge: LocalMasterClientRpcBridgeV1,
        val actor: DomainId,
    )
    private var directoryBridge: LocalMasterClientRpcBridgeV1? = null
    private val directoryActorCache = LinkedHashMap<PayloadDigest, CachedDirectoryActor>(8)
    private class DirectoryLifetime(val client: LocalRpcRemoteDirectoryClient, val factory: LocalRpcFactoryOwner)
    private val directoryLifetime = MutableStateFlow<DirectoryLifetime?>(null)
    private val directoryQueue = RetainedRpcOperationQueue(gate, scope, MAXIMUM_DIRECTORY_EXCHANGES)
    private class AuthenticationLifetime(
        val service: LocalRpcRemoteAuthenticationService,
        val factory: LocalRpcFactoryOwner,
    )
    private val authenticationLifetime = MutableStateFlow<AuthenticationLifetime?>(null)
    private val authenticationQueue = RetainedRpcOperationQueue(gate, scope, MAXIMUM_AUTHENTICATION_EXCHANGES)
    private var selectedMasterTrustStore: LocalRpcSelectedMasterTrustStore? = null
    private var selectedMasterReadback: LocalRpcSelectedMasterClientReadback? = null
    private var checkedFactoryIdentity: RpcLocalIdentity? = null
    private var sourceClosed = false
    private var factoryEntered = false
    private var holderReleased = false
    private val retired = CompletableDeferred<Unit>()

    init {
        applicationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                retired.await()
            } finally {
                withContext(NonCancellable) {
                    try { closeOwned() }
                    catch (failure: Throwable) {
                        PosDiag.warn("rpc.client", "client_owner_close_uncertain", error = failure)
                    }
                }
            }
        }
    }

    suspend fun acquire(): RpcLocalIdentity {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(parent.isActive && (state.value == LocalRpcFactoryPhase.NEW ||
                state.value == LocalRpcFactoryPhase.ACQUIRING || state.value == LocalRpcFactoryPhase.READY)) {
                "Original RPC client owner is unavailable"
            }
            acquisition ?: scope.async(start = CoroutineStart.LAZY) { acquireOwned() }.also {
                acquisition = it
                state.value = LocalRpcFactoryPhase.ACQUIRING
                it.start()
            }
        }
        val identity = pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock {
            check(parent.isActive && state.value == LocalRpcFactoryPhase.READY && acquisition === pending) {
                "Original RPC client generation is retired"
            }
        }
        return identity
    }

    suspend fun close() {
        val caller = currentCoroutineContext()
        withContext(NonCancellable) { closeOwned() }
        caller.ensureActive()
    }

    /**
     * Confirm whole-role close of the active transport generation without yet binding a replacement
     * local interface/address. Original identity and approved Master pin remain retained.
     */
    suspend fun retireTransportForReselection() {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(recoverableTransport && selectedMasterSource != null && parent.isActive && closing == null) {
                "Original Client transport recovery is unavailable"
            }
            if (recoveryClosedForReselection && factory == null && transportRecovery == null && reselectionRetirement == null) {
                return
            }
            reselectionRetirement ?: run {
                check(transportRecovery?.isCompleted != false) { "Original Client transport recovery is pending" }
                check(state.value == LocalRpcFactoryPhase.READY || state.value == LocalRpcFactoryPhase.UNCERTAIN)
                check(sourceClosed && selectedMasterReadback != null && selectedMasterTrustStore != null &&
                    checkedFactoryIdentity != null && acquisition?.isCompleted == true && acquisition?.isCancelled == false) {
                    "Original Client native acquisition is unconfirmed"
                }
                val oldFactory = checkNotNull(factory)
                val oldDiscovery = discoveryStarting
                val oldObserver = discoveryObserver
                val oldConnection = connection
                val workers = authenticationQueue.snapshotWorkersLocked() + directoryQueue.snapshotWorkersLocked()
                transportRecovery = null
                state.value = LocalRpcFactoryPhase.UNCERTAIN
                denyTransportLocked()
                scope.async(start = CoroutineStart.LAZY) {
                    try {
                        drainAndConfirmOldRoleClosed(oldFactory, oldDiscovery, oldObserver, oldConnection, workers)
                        gate.withLock { reselectionRetirement = null }
                    } catch (failure: Throwable) {
                        withContext(NonCancellable) {
                            gate.withLock {
                                if (state.value != LocalRpcFactoryPhase.CLOSING && state.value != LocalRpcFactoryPhase.CLOSED) {
                                    state.value = LocalRpcFactoryPhase.UNCERTAIN
                                }
                            }
                        }
                        throw failure
                    }
                }.also { reselectionRetirement = it; it.start() }
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
    }

    private suspend fun drainAndConfirmOldRoleClosed(
        oldFactory: LocalRpcFactoryOwner,
        oldDiscovery: Deferred<Unit>?,
        oldObserver: Job?,
        oldConnection: Deferred<Unit>?,
        workers: List<Job>,
    ) {
        oldDiscovery?.join()
        oldObserver?.cancelAndJoin()
        oldConnection?.join()
        workers.forEach { it.join() }
        // disconnect() alone cannot certify cleanup of an already detached link.
        // The official Client close awaits Kit stop and reports incomplete cleanup.
        oldFactory.close()
        check(oldFactory.phase.value == LocalRpcFactoryPhase.CLOSED) {
            "Original Client transport close is unconfirmed"
        }
        gate.withLock {
            check(parent.isActive && closing == null && factory === oldFactory &&
                state.value == LocalRpcFactoryPhase.UNCERTAIN) { "Original Client recovery is retired" }
            factory = null
            cachedBranchInfoForFactory = null
            observedTransport.value = null
            connection = null
            selectedEndpoint = null
            selectedDiscoveryId = null
            discoveryStarting = null
            discoveryObserver = null
            discoveryEntries = emptyMap()
            discoveryData.value = emptyList()
            remoteAuthentication = null
            remoteDirectory = null
            directoryBridge = null
            directoryActorCache.clear()
            directoryQueue.clearLocked()
            authenticationQueue.clearLocked()
            checkedFactoryIdentity = null
            recoveryClosedForReselection = true
        }
    }

    /**
     * Retire exactly one transport generation while retaining the genuine native readback.
     * Whole-role close (including Kit stop) must succeed before another official role exists.
     * A failed old-role close remains cached: unknown cleanup can never authorize replacement.
     * If old-role close succeeds and only local-network reconstruction/acquisition fails,
     * [LocalRpcClientRecoveryNetworkUnavailable] is raised so explicit network reselection can proceed.
     */
    suspend fun recoverTransport(replacementLan: OrganizationLan? = null): RpcLocalIdentity {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(recoverableTransport && selectedMasterSource != null && parent.isActive && closing == null) {
                "Original Client transport recovery is unavailable"
            }
            check(reselectionRetirement == null) { "Original Client reselection retirement is pending" }
            val reusableCompleted = transportRecovery?.let {
                it.isCompleted && !it.isCancelled && state.value == LocalRpcFactoryPhase.READY
            } == true
            if (reusableCompleted) transportRecovery = null
            transportRecovery ?: run {
                val alreadyClosed = recoveryClosedForReselection && factory == null
                val oldFactory: LocalRpcFactoryOwner?
                val oldDiscovery: Deferred<Unit>?
                val oldObserver: Job?
                val oldConnection: Deferred<Unit>?
                val workers: List<Job>
                if (alreadyClosed) {
                    check(sourceClosed && selectedMasterReadback != null && originalData.value != null &&
                        state.value == LocalRpcFactoryPhase.UNCERTAIN) {
                        "Original Client confirmed-closed recovery state is unavailable"
                    }
                    oldFactory = null
                    oldDiscovery = null
                    oldObserver = null
                    oldConnection = null
                    workers = emptyList()
                } else {
                    check(state.value == LocalRpcFactoryPhase.READY || state.value == LocalRpcFactoryPhase.UNCERTAIN)
                    check(sourceClosed && selectedMasterReadback != null && selectedMasterTrustStore != null &&
                        checkedFactoryIdentity != null && acquisition?.isCompleted == true && acquisition?.isCancelled == false) {
                        "Original Client native acquisition is unconfirmed"
                    }
                    oldFactory = checkNotNull(factory)
                    oldDiscovery = discoveryStarting
                    oldObserver = discoveryObserver
                    oldConnection = connection
                    workers = authenticationQueue.snapshotWorkersLocked() + directoryQueue.snapshotWorkersLocked()
                    state.value = LocalRpcFactoryPhase.UNCERTAIN
                    denyTransportLocked()
                }
                scope.async(start = CoroutineStart.LAZY) {
                    try {
                        if (oldFactory != null) {
                            drainAndConfirmOldRoleClosed(oldFactory, oldDiscovery, oldObserver, oldConnection, workers)
                        }
                        var constructedFactory: LocalRpcFactoryOwner? = null
                        val nextLan: OrganizationLan
                        val identity = try {
                            val (retainedFactory, chosenLan) = gate.withLock {
                                check(parent.isActive && closing == null && factory == null &&
                                    recoveryClosedForReselection && state.value == LocalRpcFactoryPhase.UNCERTAIN) {
                                    "Original Client recovery is retired"
                                }
                                val targetLan = replacementLan ?: currentLan
                                val retainedStore = LocalRpcSelectedMasterTrustStore(
                                    this@LocalRpcOriginalClientOwner,
                                    checkNotNull(selectedMasterReadback),
                                )
                                selectedMasterTrustStore = retainedStore
                                acquisition = checkNotNull(transportRecovery)
                                state.value = LocalRpcFactoryPhase.ACQUIRING
                                val created = LocalRpcFactoryOwner.reconstructClient(
                                    platform(), scope, checkNotNull(originalData.value), targetLan, retainedStore,
                                )
                                factory = created
                                observedTransport.value = created
                                created to targetLan
                            }
                            constructedFactory = retainedFactory
                            nextLan = chosenLan
                            retainedFactory.acquire()
                        } catch (cancelled: CancellationException) {
                            withContext(NonCancellable) {
                                val newClosed = if (constructedFactory == null) {
                                    true
                                } else {
                                    runCatching { constructedFactory.close() }
                                    constructedFactory.phase.value == LocalRpcFactoryPhase.CLOSED
                                }
                                gate.withLock {
                                    if (newClosed) {
                                        if (state.value != LocalRpcFactoryPhase.CLOSING && state.value != LocalRpcFactoryPhase.CLOSED) {
                                            factory = null
                                            observedTransport.value = null
                                            recoveryClosedForReselection = true
                                            transportRecovery = null
                                            state.value = LocalRpcFactoryPhase.UNCERTAIN
                                        }
                                    } else {
                                        recoveryClosedForReselection = false
                                        if (state.value != LocalRpcFactoryPhase.CLOSING && state.value != LocalRpcFactoryPhase.CLOSED) {
                                            state.value = LocalRpcFactoryPhase.UNCERTAIN
                                        }
                                    }
                                }
                            }
                            throw cancelled
                        } catch (networkFailure: Throwable) {
                            // Old physical role was already confirmed CLOSED. If the failed new factory
                            // was never constructed or also confirms CLOSED, distinguish unavailable local
                            // networking from uncertain physical closure.
                            val newClosed = withContext(NonCancellable) {
                                if (constructedFactory == null) {
                                    true
                                } else {
                                    runCatching { constructedFactory.close() }
                                    constructedFactory.phase.value == LocalRpcFactoryPhase.CLOSED
                                }
                            }
                            if (newClosed) {
                                withContext(NonCancellable) {
                                    gate.withLock {
                                        if (state.value != LocalRpcFactoryPhase.CLOSING && state.value != LocalRpcFactoryPhase.CLOSED) {
                                            factory = null
                                            observedTransport.value = null
                                            recoveryClosedForReselection = true
                                            transportRecovery = null
                                            state.value = LocalRpcFactoryPhase.UNCERTAIN
                                        }
                                    }
                                }
                                throw LocalRpcClientRecoveryNetworkUnavailable(cause = networkFailure)
                            }
                            withContext(NonCancellable) {
                                gate.withLock {
                                    recoveryClosedForReselection = false
                                    if (state.value != LocalRpcFactoryPhase.CLOSING && state.value != LocalRpcFactoryPhase.CLOSED) {
                                        state.value = LocalRpcFactoryPhase.UNCERTAIN
                                    }
                                }
                            }
                            throw networkFailure
                        }
                        gate.withLock {
                            requireAcquiring()
                            check(closing == null && factory === constructedFactory &&
                                checkNotNull(selectedMasterReadback).matchesFactoryIdentity(identity)) {
                                "Recovered Client original identity differs"
                            }
                            currentLan = nextLan
                            recoveryClosedForReselection = false
                            checkedFactoryIdentity = identity
                            state.value = LocalRpcFactoryPhase.READY
                        }
                        identity
                    } catch (failure: LocalRpcClientRecoveryNetworkUnavailable) {
                        throw failure
                    } catch (failure: Throwable) {
                        withContext(NonCancellable) {
                            gate.withLock {
                                if (state.value != LocalRpcFactoryPhase.CLOSING && state.value != LocalRpcFactoryPhase.CLOSED)
                                    state.value = LocalRpcFactoryPhase.UNCERTAIN
                            }
                        }
                        throw failure
                    }
                }.also { transportRecovery = it; it.start() }
            }
        }
        val identity = pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock {
            requireConnectedOwner()
            check(transportRecovery === pending && acquisition === pending) { "Recovered Client generation is retired" }
        }
        return identity
    }

    /** Denial is synchronous with generation retirement; all admitted workers remain owned. */
    private fun denyTransportLocked() {
        cachedBranchInfoForFactory = null
        authenticationLifetime.value = null
        directoryLifetime.value = null
        directoryBridge?.deny()
        directoryActorCache.clear()
        remoteDirectory?.deny()
        discoveryData.value = emptyList()
        directoryQueue.denyAllLocked()
        authenticationQueue.denyAllLocked()
    }

    private suspend fun transportUnavailable() {
        val retainedForRecovery = gate.withLock {
            if (state.value == LocalRpcFactoryPhase.CLOSING || state.value == LocalRpcFactoryPhase.CLOSED || closing != null)
                return@withLock false
            state.value = LocalRpcFactoryPhase.UNCERTAIN
            denyTransportLocked()
            recoverableTransport && sourceClosed && selectedMasterReadback != null &&
                selectedMasterTrustStore != null && checkedFactoryIdentity != null && factory != null
        }
        if (!retainedForRecovery) beginClose()
    }

    /** Start advisory official discovery after recovering and closing the actual native target. */
    suspend fun startDiscovery() {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(selectedMasterSource != null && parent.isActive && state.value in setOf(
                LocalRpcFactoryPhase.NEW, LocalRpcFactoryPhase.ACQUIRING, LocalRpcFactoryPhase.READY,
            )) { "Selected original Client is unavailable" }
            check(transportRecovery?.isCompleted != false) { "Original Client transport recovery is pending" }
            discoveryStarting ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    acquire()
                    val retainedFactory = gate.withLock { requireConnectedOwner(); checkNotNull(factory) }
                    val claims = retainedFactory.startSelectedClientDiscovery()
                    gate.withLock {
                        requireConnectedOwner()
                        check(factory === retainedFactory)
                        discoveryObserver = scope.launch(start = CoroutineStart.LAZY) {
                            try {
                                claims.collect { hosts ->
                                    gate.withLock discoveryUpdate@{
                                        if (state.value != LocalRpcFactoryPhase.READY || !parent.isActive || factory !== retainedFactory)
                                            return@discoveryUpdate
                                        val previous = discoveryEntries
                                        val bounded = hosts.take(MAXIMUM_DISCOVERED_MASTERS)
                                        discoveryEntries = bounded.associate { host ->
                                            val id = previous.entries.firstOrNull { (_, old) ->
                                                old.peer.id == host.peer.id && old.fingerprint == host.fingerprint
                                            }?.key ?: DomainId.random()
                                            id to host
                                        }
                                        val original = checkNotNull(approvedMasterData.value).masterSdkOriginal.fingerprint
                                        discoveryData.value = discoveryEntries.map { (id, host) ->
                                            LocalRpcDiscoveredMaster(id,
                                                host.peer.name.filter { it.code >= 32 && it.code !in 127..159 }.take(128),
                                                host.fingerprint.value, host.fingerprint == original)
                                        }
                                    }
                                }
                            } catch (failure: kotlinx.coroutines.CancellationException) { throw failure }
                            catch (failure: Throwable) {
                                // Discovery is strictly advisory; transient mDNS/multicast/Wi-Fi
                                // blips (whether before or after connect()) must never tear down
                                // the Client owner or live TCP session.
                                val alreadyConnected = gate.withLock {
                                    connection?.isCompleted == true && connection?.isCancelled == false &&
                                        state.value == LocalRpcFactoryPhase.READY && factory === retainedFactory
                                }
                                PosDiag.warn(
                                    component = "rpc.client",
                                    event = "discovery_observer_error",
                                    fields = mapOf("alreadyConnected" to alreadyConnected.toString()),
                                    error = failure,
                                )
                            } finally {
                                withContext(NonCancellable) {
                                    gate.withLock { discoveryEntries = emptyMap(); discoveryData.value = emptyList() }
                                }
                            }
                        }.also { it.start() }
                    }
                } catch (failure: Throwable) {
                    withContext(NonCancellable) { transportUnavailable() }
                    throw failure
                }
            }.also { transportRecovery = null; discoveryStarting = it; it.start() }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock { requireConnectedOwner(); check(discoveryStarting === pending) { "Original discovery generation is retired" } }
    }

    /** Select an opaque current SDK claim, then negotiate only the actual approved original pin. */
    suspend fun connectDiscovered(candidateId: DomainId) {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireConnectedOwner()
            check(transportRecovery?.isCompleted != false) { "Original Client transport recovery is pending" }
            check(selectedEndpoint == null) { "A numeric Master selection is already retained" }
            selectedDiscoveryId?.let { check(it == candidateId) { "Original discovered Master selection differs" } }
            connection ?: run {
                val host = checkNotNull(discoveryEntries[candidateId]) { "Discovered Master is no longer current" }
                val original = checkNotNull(approvedMasterData.value).masterSdkOriginal.fingerprint
                check(host.fingerprint == original) { "Discovered Master differs from the paired original" }
                scope.async(start = CoroutineStart.LAZY) {
                    try {
                        val retainedFactory = gate.withLock { requireConnectedOwner(); checkNotNull(factory) }
                        retainedFactory.connectDiscoveredHost(host, original)
                        gate.withLock { requireConnectedOwner() }
                    } catch (failure: Throwable) {
                        withContext(NonCancellable) { transportUnavailable() }
                        throw failure
                    }
                }.also { transportRecovery = null; selectedDiscoveryId = candidateId; connection = it; it.start() }
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        val retainedFactory = gate.withLock {
            requireConnectedOwner()
            check(connection === pending && selectedDiscoveryId == candidateId) { "Original Client generation is retired" }
            checkNotNull(factory)
        }
        retainedFactory.assertSelectedClientConnected()
        val observerToStop = gate.withLock {
            requireConnectedOwner()
            check(factory === retainedFactory && connection === pending)
            // Discovery is advisory only; once mTLS connection succeeds, stop background
            // mDNS/discovery observation so transient Wi-Fi multicast drops cannot churn or
            // kill the live TCP session.
            discoveryObserver.also { discoveryObserver = null }
        }
        observerToStop?.cancel()
        PosDiag.info(
            component = "rpc.client",
            event = "connect_discovered_ready",
            fields = mapOf("candidateId" to candidateId.value),
        )
    }

    /** Explicit numeric connection to the qualified original Master, never a caller-supplied pin. */
    suspend fun connect(endpoint: RpcEndpoint) {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(selectedMasterSource != null && parent.isActive && state.value in setOf(
                LocalRpcFactoryPhase.NEW, LocalRpcFactoryPhase.ACQUIRING, LocalRpcFactoryPhase.READY,
            )) { "Selected original Client is unavailable" }
            check(transportRecovery?.isCompleted != false) { "Original Client transport recovery is pending" }
            check(selectedDiscoveryId == null) { "A discovered Master selection is already retained" }
            selectedEndpoint?.let {
                require(it.address == endpoint.address && it.port == endpoint.port) {
                    "Original Master endpoint differs"
                }
            }
            connection ?: scope.async(start = CoroutineStart.LAZY) { connectOwned(endpoint) }.also {
                transportRecovery = null
                selectedEndpoint = endpoint
                connection = it
                it.start()
            }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        val retainedFactory = gate.withLock {
            requireConnectedOwner()
            check(connection === pending && selectedEndpoint?.let {
                it.address == endpoint.address && it.port == endpoint.port
            } == true) { "Original Client generation is retired" }
            checkNotNull(factory)
        }
        // Reobserve the exact SDK connection without redundantly re-invoking connectSelectedHost
        // (connectOwned already validated trust and negotiated this exact host).
        retainedFactory.assertSelectedClientConnected()
        gate.withLock { requireConnectedOwner(); check(factory === retainedFactory && connection === pending) }
    }

    /** Narrow authentication on this already-connected original; this cannot connect or replace it. */
    suspend fun authenticationService(): LocalRpcRemoteAuthenticationService {
        currentCoroutineContext().ensureActive()
        val retainedFactory = gate.withLock {
            requireConnectedOwner()
            requireConnectionAttemptFinished()
            checkNotNull(factory)
        }
        retainedFactory.assertSelectedClientConnected()
        return gate.withLock {
            currentCoroutineContext().ensureActive()
            requireConnectedOwner()
            requireConnectionAttemptFinished()
            check(factory === retainedFactory) { "Selected original Client differs" }
            (remoteAuthentication ?: LocalRpcRemoteAuthenticationService(this, DomainId.random()).also {
                remoteAuthentication = it
            }).also { service ->
                authenticationLifetime.value = AuthenticationLifetime(service, retainedFactory)
            }
        }
    }

    /** Existing supplier selection; the actual retained profile cannot be replaced. */
    suspend fun supplierClient(): LocalRpcRemoteSupplierClient = directoryClient(LocalMasterRpcWorkflowProfile.SUPPLIERS)

    /** One fixed directory profile on this same selected-original authentication connection. */
    suspend fun directoryClient(profile: LocalMasterRpcWorkflowProfile): LocalRpcRemoteDirectoryClient {
        val authentication = authenticationService()
        val retainedFactory = gate.withLock {
            requireConnectedOwner()
            remoteDirectory?.let { check(it.profile == profile) { "Selected directory profile differs" } }
            checkNotNull(factory)
        }
        val bridge = retainedFactory.retainDirectoryBridge(checkNotNull(originalData.value),
            checkNotNull(approvedMasterData.value), parent, authentication.connectionId, profile)
        return gate.withLock {
            currentCoroutineContext().ensureActive()
            requireConnectedOwner()
            check(factory === retainedFactory && authenticationCurrent(authentication, authentication.connectionId))
            remoteDirectory?.let { check(it.profile == profile) { "Selected directory profile differs" } }
            directoryBridge = bridge
            directoryActorCache.clear()
            (remoteDirectory ?: LocalRpcRemoteDirectoryClient(this, authentication, profile).also { remoteDirectory = it }).also {
                directoryLifetime.value = DirectoryLifetime(it, retainedFactory)
            }
        }
    }

    /** Remote employee creation on the SAME retained directory connection and bridge. The
     * profile stays fixed; creation uses its own procedure and the Master's own authorization. */
    suspend fun employeeCreationClient(directory: LocalRpcRemoteDirectoryClient): LocalRpcRemoteEmployeeCreationClient =
        gate.withLock {
            currentCoroutineContext().ensureActive()
            requireConnectedOwner()
            check(directoryClientCurrent(directory)) { "Selected directory client is retired" }
            LocalRpcRemoteEmployeeCreationClient(this, directory)
        }

    internal fun directoryClientCurrent(client: LocalRpcRemoteDirectoryClient): Boolean {
        val retained = directoryLifetime.value ?: return false
        return retained.client === client && parent.isActive && state.value == LocalRpcFactoryPhase.READY &&
            retained.factory.selectedClientConnectedNow() && authenticationServiceCurrent(client.authentication, client.connectionId)
    }

    /** Device-only actual SDK loan from this SAME retained LAN business connection. No bearer,
     * actor assertion, caller pin or directory exchange can fabricate the companion. */
    internal suspend fun physicalCompanion(client: LocalRpcRemoteDirectoryClient):
        com.ukkera.pos.database.LocalMasterPhysicalRpcClientV1? {
        currentCoroutineContext().ensureActive()
        val selected = gate.withLock {
            if (client.profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS || !directoryClientCurrent(client))
                return@withLock null
            checkNotNull(factory) to checkNotNull(directoryBridge)
        } ?: return null
        val companion = selected.first.withDirectoryBridge(selected.second) { it.physicalCompanion() }
        currentCoroutineContext().ensureActive()
        return gate.withLock {
            companion.takeIf { directoryClientCurrent(client) && factory === selected.first &&
                directoryBridge === selected.second && it.isCurrent() }
        }
    }

    /** Paired-device mTLS branch metadata fetch for zero-config Client employee registration.
     * Caches the first successful response per connected [LocalRpcFactoryOwner] instance so
     * back-to-back callers during connect (`authentication()` + `publishLanEndpoint()`) do not
     * fire a duplicate `pos.registration.branch-info` RPC. */
    internal suspend fun fetchSelfRegistrationBranchInfo(): LocalRpcBranchInfoResponse? {
        currentCoroutineContext().ensureActive()
        val retainedFactory = gate.withLock {
            if (!parent.isActive || state.value != LocalRpcFactoryPhase.READY || closing != null) return@withLock null
            val current = factory ?: return@withLock null
            cachedBranchInfoForFactory?.takeIf { it.first === current }?.second?.let { cached ->
                return cached
            }
            current
        } ?: run {
            PosDiag.warn(
                component = "rpc.client.self_reg",
                event = "branch_info_skipped_not_ready",
                fields = mapOf("phase" to state.value.name, "closing" to (closing != null).toString()),
            )
            return null
        }
        return try {
            retainedFactory.callSelectedClientBranchInfo().also { resp ->
                if (resp != null) {
                    gate.withLock {
                        if (factory === retainedFactory && closing == null) {
                            cachedBranchInfoForFactory = retainedFactory to resp
                        }
                    }
                }
                PosDiag.info(
                    component = "rpc.client.self_reg",
                    event = "branch_info_result",
                    fields = mapOf("received" to (resp != null).toString(), "branch" to (resp?.branchName ?: "")),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn(
                component = "rpc.client.self_reg",
                event = "branch_info_failed",
                error = failure,
            )
            null
        }
    }

    /** Paired-device mTLS employee self-registration submission; wipes [password] immediately. */
    internal suspend fun submitSelfRegistration(
        requestId: DomainId,
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: String,
        requestedActions: List<String>,
        sourceDeviceName: String,
    ): LocalRpcSelfRegistrationStatusResponse? {
        val ownedPassword = password.copyOf()
        password.fill('\u0000')
        val request = LocalRpcSelfRegistrationSubmitRequest(
            requestId = requestId.value,
            displayName = displayName,
            login = login,
            password = ownedPassword,
            requestedRole = requestedRole,
            requestedActions = requestedActions,
            sourceDeviceName = sourceDeviceName,
        )
        return try {
            currentCoroutineContext().ensureActive()
            val retainedFactory = gate.withLock {
                if (!parent.isActive || state.value != LocalRpcFactoryPhase.READY || closing != null) return@withLock null
                factory
            } ?: run {
                PosDiag.warn(
                    component = "rpc.client.self_reg",
                    event = "submit_skipped_not_ready",
                    correlationId = requestId.value,
                    fields = mapOf("phase" to state.value.name, "closing" to (closing != null).toString()),
                )
                return null
            }
            retainedFactory.callSelectedClientSubmitSelfRegistration(request).also { resp ->
                PosDiag.info(
                    component = "rpc.client.self_reg",
                    event = "submit_result",
                    correlationId = requestId.value,
                    fields = mapOf(
                        "received" to (resp != null).toString(),
                        "status" to (resp?.status ?: "null"),
                        "role" to requestedRole,
                    ),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.error(
                component = "rpc.client.self_reg",
                event = "submit_failed",
                correlationId = requestId.value,
                fields = mapOf("role" to requestedRole),
                error = failure,
            )
            null
        } finally {
            request.destroy()
        }
    }

    /** Paired-device mTLS employee self-registration status check scoped to this Client's peer cert. */
    internal suspend fun querySelfRegistrationStatus(requestId: DomainId): LocalRpcSelfRegistrationStatusResponse? =
        (querySelfRegistrationStatusOutcome(requestId) as? LocalRpcSelfRegistrationStatusOutcome.Status)?.response

    /** Typed status check distinguishing Master-confirmed [NotFound] from transient disconnect/RPC errors. */
    internal suspend fun querySelfRegistrationStatusOutcome(requestId: DomainId): LocalRpcSelfRegistrationStatusOutcome {
        currentCoroutineContext().ensureActive()
        val retainedFactory = gate.withLock {
            if (!parent.isActive || state.value != LocalRpcFactoryPhase.READY || closing != null) return@withLock null
            factory
        } ?: return LocalRpcSelfRegistrationStatusOutcome.TransientUnavailable
        return try {
            retainedFactory.callSelectedClientSelfRegistrationStatusOutcome(
                LocalRpcSelfRegistrationStatusRequest(requestId.value),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.warn(
                component = "rpc.client.self_reg",
                event = "status_failed",
                correlationId = requestId.value,
                error = failure,
            )
            LocalRpcSelfRegistrationStatusOutcome.TransientUnavailable
        }
    }

    /** Actual owner retains admitted work and its result until exact one-shot adoption or abandonment. */
    internal suspend fun <T : Any> directoryExchange(
        client: LocalRpcRemoteDirectoryClient,
        credentials: LocalGatewayCredentials,
        access: LocalMasterRpcBusinessAccess?,
        unavailable: () -> T,
        busy: () -> T,
        call: suspend (LocalMasterClientRpcBridgeV1, LocalGatewayCredentials, DomainId) -> T,
    ): T {
        class DirectoryInput(
            val ownedCredentials: LocalGatewayCredentials,
            val retainedFactory: LocalRpcFactoryOwner,
            val bridge: LocalMasterClientRpcBridgeV1,
        )
        val callerTrace = currentCoroutineContext()[com.ukkera.pos.diagnostics.PosActionTrace.Key]
        return directoryQueue.execute(
            isCurrentLocked = { directoryClientCurrent(client) },
            canDeliverResultLocked = {
                val f = factory
                val b = directoryBridge
                f != null && b != null && directoryOwnerNotClosedLocked(client, f, b)
            },
            prepareInputLocked = {
                if (credentials.connectionId != client.connectionId ||
                    (access != null && access.profile != client.profile)
                ) {
                    null
                } else {
                    val owned = LocalGatewayCredentials(credentials.connectionId, credentials.bearer.useBytes(::OpaqueCredential))
                    try {
                        DirectoryInput(owned, checkNotNull(factory), checkNotNull(directoryBridge))
                    } catch (failure: Throwable) {
                        owned.bearer.destroy()
                        throw failure
                    }
                }
            },
            destroyInput = { it.ownedCredentials.bearer.destroy() },
            destroyResult = {},
            unavailable = unavailable,
            busy = busy,
            onRetiredWaiterLocked = { failure -> factory?.reportSelectedClientFailure(failure) },
        ) { input, operation ->
            val runWork: suspend () -> Unit = {
                directoryOwned(client, input.retainedFactory, input.bridge, input.ownedCredentials, access, call, operation)
            }
            if (callerTrace != null) withContext(callerTrace) { runWork() } else runWork()
        }
    }

    private suspend fun <T : Any> directoryOwned(
        client: LocalRpcRemoteDirectoryClient,
        retainedFactory: LocalRpcFactoryOwner,
        bridge: LocalMasterClientRpcBridgeV1,
        ownedCredentials: LocalGatewayCredentials,
        access: LocalMasterRpcBusinessAccess?,
        call: suspend (LocalMasterClientRpcBridgeV1, LocalGatewayCredentials, DomainId) -> T,
        operation: RetainedRpcOperationQueue.Operation<T>,
    ) {
        var value: T? = null
        var failure: Throwable? = null
        val bearerDigest = ownedCredentials.bearer.useBytes(::sha256)
        var usedCachedActor = false
        try {
            val cachedActor = gate.withLock {
                check(directoryClientCurrent(client) && factory === retainedFactory && directoryBridge === bridge)
                directoryActorCache[bearerDigest]?.takeIf { it.bridge === bridge }?.actor
            }
            val actor = if (cachedActor != null) {
                usedCachedActor = true
                cachedActor
            } else {
                // First business RPC for this exact (bridge, bearer) resolves the expected
                // actor identity via the identity-only route; subsequent RPCs on the same live
                // bridge skip the redundant pre-call round-trip because the Master still
                // authoritatively verifies the bearer on the actual business RPC (#901).
                val identityRequest = ownedCredentials.bearer.useBytes { LocalRpcCurrentIdentityRequest(it.copyOf()) }
                val current = retainedFactory.callSelectedClientIdentity(identityRequest)
                    ?: error("Directory session is unavailable")
                val approved = checkNotNull(approvedMasterData.value)
                val scope = BranchScope(DomainId(current.organizationId), DomainId(current.companyId), DomainId(current.branchId))
                val resolvedActor = DomainId(current.actorId)
                val device = DomainId(current.deviceId)
                DomainId(current.sessionId)
                SessionGeneration(current.sessionGeneration)
                Revision(current.admissionRevision)
                check(scope == approved.scope && device == approved.targetDeviceId)
                gate.withLock {
                    if (directoryClientCurrent(client) && factory === retainedFactory && directoryBridge === bridge) {
                        if (directoryActorCache.size >= 8 && bearerDigest !in directoryActorCache) {
                            val oldest = directoryActorCache.entries.iterator()
                            if (oldest.hasNext()) { oldest.next(); oldest.remove() }
                        }
                        directoryActorCache[bearerDigest] = CachedDirectoryActor(bridge, resolvedActor)
                    }
                }
                resolvedActor
            }
            if (access is LocalMasterRpcBusinessAccess.Lookup) {
                check(access.identity.originalActorId == actor)
            }
            gate.withLock { check(directoryClientCurrent(client) && factory === retainedFactory && directoryBridge === bridge) }
            value = retainedFactory.withDirectoryBridge(bridge) {
                call(it, ownedCredentials, actor)
            }
        } catch (caught: Throwable) {
            if (usedCachedActor) {
                withContext(NonCancellable) {
                    gate.withLock { directoryActorCache.remove(bearerDigest) }
                }
            }
            retainedFactory.reportSelectedClientFailure(caught)
            failure = caught
        } finally {
            ownedCredentials.bearer.destroy()
            directoryQueue.completeWorker(
                operation = operation,
                value = value,
                failure = failure,
                isStillCurrentLocked = {
                    directoryOwnerNotClosedLocked(client, retainedFactory, bridge)
                },
                preserveFailureWhenRetired = false,
            )
        }
    }

    /** Transport observation only, including authentication-only connections. No employee grant. */
    internal fun transportConnectedNow(): Boolean = parent.isActive &&
        state.value == LocalRpcFactoryPhase.READY && observedTransport.value?.selectedClientConnectedNow() == true

    /** Reads only published immutable ownership and live thread-safe lifetime observations. */
    internal fun authenticationServiceCurrent(service: LocalRpcRemoteAuthenticationService, connectionId: DomainId): Boolean {
        val retained = authenticationLifetime.value ?: return false
        return retained.service === service && service.connectionId == connectionId && parent.isActive &&
            state.value == LocalRpcFactoryPhase.READY && retained.factory.selectedClientConnectedNow()
    }

    /**
     * Snapshot only after bounded admission. The owner, rather than an interactive waiter, retains
     * admitted work and a pending one-shot result until transfer, abandonment or confirmed close.
     */
    internal suspend fun <T : Any> authenticationExchange(
        service: LocalRpcRemoteAuthenticationService,
        connectionId: DomainId,
        snapshot: () -> LocalRpcAuthenticationRequest?,
        consume: (LocalRpcAuthenticationResponse?) -> T,
        unavailable: () -> T,
        busy: () -> T,
        destroy: (T) -> Unit,
    ): T {
        class AuthenticationInput(
            val request: LocalRpcAuthenticationRequest,
            val retainedFactory: LocalRpcFactoryOwner,
        )
        val callerTrace = currentCoroutineContext()[com.ukkera.pos.diagnostics.PosActionTrace.Key]
        return authenticationQueue.execute(
            isCurrentLocked = { authenticationCurrent(service, connectionId) },
            canDeliverResultLocked = {
                val f = factory
                f != null && authenticationOwnerNotClosedLocked(service, connectionId, f)
            },
            prepareInputLocked = {
                val request = snapshot()
                if (request == null) {
                    null
                } else if (!request.validateShape()) {
                    request.destroy()
                    null
                } else {
                    try {
                        AuthenticationInput(request, checkNotNull(factory))
                    } catch (failure: Throwable) {
                        request.destroy()
                        throw failure
                    }
                }
            },
            destroyInput = { it.request.destroy() },
            destroyResult = destroy,
            unavailable = unavailable,
            busy = busy,
            missingResultMessage = "Authentication exchange is unavailable",
        ) { input, operation ->
            val runWork: suspend () -> Unit = {
                authenticationOwned(service, connectionId, input.retainedFactory, input.request, consume, operation)
            }
            if (callerTrace != null) withContext(callerTrace) { runWork() } else runWork()
        }
    }

    private suspend fun <T : Any> authenticationOwned(
        service: LocalRpcRemoteAuthenticationService,
        connectionId: DomainId,
        retainedFactory: LocalRpcFactoryOwner,
        request: LocalRpcAuthenticationRequest,
        consume: (LocalRpcAuthenticationResponse?) -> T,
        operation: RetainedRpcOperationQueue.Operation<T>,
    ) {
        var response: LocalRpcAuthenticationResponse? = null
        var value: T? = null
        var failure: Throwable? = null
        try {
            gate.withLock {
                check(authenticationCurrent(service, connectionId) && factory === retainedFactory) {
                    "Selected original Client is retired"
                }
            }
            response = retainedFactory.callSelectedClientAuthentication(request)
            gate.withLock {
                check(authenticationOwnerNotClosedLocked(service, connectionId, retainedFactory)) {
                    "Selected original Client is retired"
                }
                if (operation.awaiting) {
                    value = consume(response)
                    validateAuthenticationOutput(request, checkNotNull(value))
                }
            }
        } catch (caught: Throwable) {
            // Keep actual transport execution evidence/uncertainty; no retry or success substitute.
            failure = caught
        } finally {
            response?.destroy()
            request.destroy()
            authenticationQueue.completeWorker(
                operation = operation,
                value = value,
                failure = failure,
                isStillCurrentLocked = { authenticationOwnerNotClosedLocked(service, connectionId, retainedFactory) },
                preserveFailureWhenRetired = true,
            )
        }
    }

    /** Native selection fixes branch/device; request data supplies no such authority. */
    private fun validateAuthenticationOutput(request: LocalRpcAuthenticationRequest, result: Any) {
        val view = when (result) {
            is LocalAuthenticationResult.Authenticated -> result.tokens.view
            is LocalSessionViewResult.Current -> result.view
            else -> return
        }
        val approved = checkNotNull(approvedMasterData.value)
        if (view.scope != approved.scope || view.deviceId != approved.targetDeviceId ||
            (request.action == LocalRpcAuthenticationAction.LOGIN && view.login.value != request.login)) {
            throw SerializationException("Authentication response original identity differs")
        }
        // The exact Master clock domain/deadlines are preserved, without Client clock comparisons.
    }

    private fun authenticationCurrent(service: LocalRpcRemoteAuthenticationService, connectionId: DomainId): Boolean =
        authenticationServiceCurrent(service, connectionId) && sourceClosed &&
            selectedMasterSource != null && selectedMasterTrustStore != null && approvedMasterData.value != null &&
            checkedFactoryIdentity != null && factory?.phase?.value == LocalRpcFactoryPhase.READY &&
            (selectedEndpoint != null || selectedDiscoveryId != null) &&
            connection?.isCompleted == true && connection?.isCancelled == false &&
            remoteAuthentication === service && service.connectionId == connectionId

    /** Post-call delivery check for already-decoded replies on this pinned generation: succeeds
     * even if the socket disconnected after the reply arrived, while still failing closed if the
     * owner/lifetime was explicitly closed, denied, or replaced. */
    private fun authenticationOwnerNotClosedLocked(
        service: LocalRpcRemoteAuthenticationService,
        connectionId: DomainId,
        retainedFactory: LocalRpcFactoryOwner,
    ): Boolean {
        val retained = authenticationLifetime.value ?: return false
        return retained.service === service &&
            retained.factory === retainedFactory &&
            service.connectionId == connectionId &&
            remoteAuthentication === service &&
            factory === retainedFactory &&
            parent.isActive &&
            closing == null &&
            sourceClosed &&
            selectedMasterSource != null &&
            selectedMasterTrustStore != null &&
            approvedMasterData.value != null &&
            checkedFactoryIdentity != null &&
            state.value == LocalRpcFactoryPhase.READY &&
            retainedFactory.phase.value == LocalRpcFactoryPhase.READY &&
            (selectedEndpoint != null || selectedDiscoveryId != null) &&
            connection?.isCompleted == true &&
            connection?.isCancelled == false
    }

    private fun directoryOwnerNotClosedLocked(
        client: LocalRpcRemoteDirectoryClient,
        retainedFactory: LocalRpcFactoryOwner,
        bridge: LocalMasterClientRpcBridgeV1,
    ): Boolean {
        val retained = directoryLifetime.value ?: return false
        return retained.client === client &&
            retained.factory === retainedFactory &&
            client.health.value == LocalMasterEndpointHealth.ACTIVE &&
            factory === retainedFactory &&
            directoryBridge === bridge &&
            authenticationOwnerNotClosedLocked(client.authentication, client.connectionId, retainedFactory)
    }

    private fun requireConnectionAttemptFinished() {
        check((selectedEndpoint != null || selectedDiscoveryId != null) &&
            connection?.isCompleted == true && connection?.isCancelled == false) {
            "Selected original Client is not connected"
        }
    }

    private suspend fun connectOwned(endpoint: RpcEndpoint) {
        try {
            acquire()
            val selected = gate.withLock {
                requireConnectedOwner()
                checkNotNull(factory) to RpcSelectedHost(
                    checkNotNull(approvedMasterData.value).masterSdkOriginal.fingerprint, endpoint,
                )
            }
            selected.first.connectSelectedHost(selected.second)
            gate.withLock { requireConnectedOwner() }
        } catch (failure: Throwable) {
            // Cleanup owns this exact connection attempt, including a lost result delivery.
            // Recoverable native roots retain custody until explicit confirmed-role handoff.
            withContext(NonCancellable) { transportUnavailable() }
            throw failure
        }
    }

    private fun requireConnectedOwner() {
        check(parent.isActive && state.value == LocalRpcFactoryPhase.READY && sourceClosed &&
            selectedMasterSource != null && selectedMasterTrustStore != null && approvedMasterData.value != null &&
            checkedFactoryIdentity != null && factory?.phase?.value == LocalRpcFactoryPhase.READY) {
            "Selected original Client is retired"
        }
    }

    private suspend fun acquireOwned(): RpcLocalIdentity {
        try {
            gate.withLock { requireAcquiring() }
            val selected = selectedMasterSource?.recover()
            val retainedOriginal = selected?.original ?: checkNotNull(identitySource).recoverOriginal()
            val selectedStore = selected?.let { LocalRpcSelectedMasterTrustStore(this, it) }
            val retainedTrustStore: RpcTrustStore = selectedStore ?: checkNotNull(providedTrustStore)
            gate.withLock {
                requireAcquiring()
                originalData.value = retainedOriginal
                approvedMasterData.value = selected?.approvedMaster
                selectedMasterTrustStore = selectedStore
                selectedMasterReadback = selected
            }
            closeSourceOnce().await()
            val retainedFactory = gate.withLock {
                requireAcquiring()
                sourceClosed = true
                factoryEntered = true
                LocalRpcFactoryOwner.reconstructClient(platform(), scope, retainedOriginal, lan, retainedTrustStore)
                    .also { factory = it; observedTransport.value = it }
            }
            gate.withLock { requireAcquiring() }
            val identity = retainedFactory.acquire()
            gate.withLock {
                requireAcquiring()
                check(selected?.matchesFactoryIdentity(identity) != false) { "Selected Client original identity differs" }
                checkedFactoryIdentity = identity
                state.value = LocalRpcFactoryPhase.READY
            }
            return identity
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                gate.withLock {
                    if (state.value != LocalRpcFactoryPhase.CLOSING) state.value = LocalRpcFactoryPhase.UNCERTAIN
                }
                beginClose()
            }
            throw failure
        }
    }

    private fun requireAcquiring() {
        check(parent.isActive && state.value == LocalRpcFactoryPhase.ACQUIRING) { "Original RPC client owner is retired" }
    }

    /** Only the exact internally installed projection can read this active original/factory. */
    internal suspend fun readSelectedMasterTrust(
        store: LocalRpcSelectedMasterTrustStore,
        readback: LocalRpcSelectedMasterClientReadback,
        appId: AppId,
        purpose: RpcTrustPurpose,
        expected: Set<PeerFingerprint>?,
    ): Set<PeerFingerprint> {
        currentCoroutineContext().ensureActive()
        return gate.withLock {
            check(parent.isActive && sourceClosed && selectedMasterTrustStore === store &&
                originalData.value === readback.original && approvedMasterData.value === readback.approvedMaster) {
                "Selected Master trust owner is unavailable"
            }
            val retainedFactory = checkNotNull(factory) { "Selected Client factory is unavailable" }
            when (state.value) {
                LocalRpcFactoryPhase.ACQUIRING -> {
                    // Official rc11 loads pins before constructing the Kit. This grants no
                    // publication: the actual identity must still match before READY.
                    check(retainedFactory.phase.value == LocalRpcFactoryPhase.ACQUIRING) {
                        "Selected Client factory is unavailable"
                    }
                }
                LocalRpcFactoryPhase.READY -> {
                    check(retainedFactory.phase.value == LocalRpcFactoryPhase.READY &&
                        readback.matchesFactoryIdentity(checkNotNull(checkedFactoryIdentity))) {
                        "Selected Client factory original differs"
                    }
                }
                else -> error("Selected Master trust owner is retired")
            }
            readback.project(appId, purpose, expected)
        }
    }

    private suspend fun closeSourceOnce(): Deferred<Unit> = gate.withLock {
        sourceClosing ?: scope.async(start = CoroutineStart.LAZY) {
            if (identitySource != null) identitySource.close() else checkNotNull(selectedMasterSource).close()
        }.also {
            sourceClosing = it
            it.start()
        }
    }

    private suspend fun closeOwned() {
        beginClose().await()
        ownerJob.cancelAndJoin()
        gate.withLock {
            if (!holderReleased) {
                onConfirmedClose()
                holderReleased = true
            }
        }
    }

    private suspend fun beginClose(): Deferred<Unit> = gate.withLock {
        val workersToDrain = authenticationQueue.snapshotWorkersLocked() + directoryQueue.snapshotWorkersLocked()
        closing ?: scope.async<Unit>(start = CoroutineStart.LAZY) {
            gate.withLock { reselectionRetirement }?.join()
            gate.withLock { transportRecovery }?.join()
            gate.withLock { acquisition }?.join()
            gate.withLock { discoveryStarting }?.join()
            gate.withLock { discoveryObserver }?.cancelAndJoin()
            gate.withLock { connection }?.join()
            workersToDrain.forEach { it.join() }
            try {
                closeSourceOnce().await()
                val retainedFactory = gate.withLock {
                    check(factory != null || !factoryEntered || recoveryClosedForReselection) { "Original RPC factory composition cleanup is uncertain" }
                    factory
                }
                retainedFactory?.close()
                gate.withLock {
                    observedTransport.value = null
                    factory = null
                    cachedBranchInfoForFactory = null
                    selectedMasterTrustStore = null
                    selectedMasterReadback = null
                    checkedFactoryIdentity = null
                    remoteAuthentication = null
                    remoteDirectory = null
                    directoryBridge = null
                    directoryActorCache.clear()
                    directoryQueue.clearLocked()
                    authenticationQueue.clearLocked()
                    discoveryEntries = emptyMap()
                    discoveryData.value = emptyList()
                    state.value = LocalRpcFactoryPhase.CLOSED
                }
                retired.complete(Unit)
            } catch (failure: Throwable) {
                withContext(NonCancellable) {
                    gate.withLock { state.value = LocalRpcFactoryPhase.UNCERTAIN }
                }
                throw failure
            }
        }.also {
            closing = it
            state.value = LocalRpcFactoryPhase.CLOSING
            denyTransportLocked()
            it.start()
        }
    }

    companion object {
        private const val MAXIMUM_DISCOVERED_MASTERS = 64
        private const val MAXIMUM_DIRECTORY_EXCHANGES = 8
        private const val MAXIMUM_AUTHENTICATION_EXCHANGES = 8

        /** Validate before a native holder claims the caller's existing target. */
        fun retentionLifetime(applicationScope: CoroutineScope): Job =
            requireNotNull(applicationScope.coroutineContext[Job]) {
                "A retained application lifetime is required"
            }.also {
                require(it.isActive) { "The application lifetime is inactive" }
            }

        /** Identity-only callers must supply their own compatible store; selection stays separate. */
        fun retentionLifetime(applicationScope: CoroutineScope, trustStore: RpcTrustStore): Job =
            retentionLifetime(applicationScope).also {
                require(trustStore !is LocalRpcTrustStore) { "A Client-compatible RPC trust store is required" }
            }
    }
}
