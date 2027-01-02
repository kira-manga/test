package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcTrust
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.FeatureState
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcClient
import dev.p2pkit.rpc.RpcConnectionState
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcHost
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcSelectedHost
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile

/**
 * Pure-Kotlin direct LAN Host owner shared across platforms (currently backing
 * `IosOriginalRpcHostOwner`). Platform adapters supply only `() -> RpcPlatform`.
 *
 * Lifecycle & resource invariants:
 * - Observes parent [scope] cancellation via an `UNDISPATCHED` observer so `hostScope`,
 *   `trustRefreshJob`, and owned ingress instances never leak if the caller cancels [scope]
 *   without calling [close].
 * - Closes newly constructed ingress instances if `RpcHost.create(...)` fails before publishing
 *   [sessionIngress]/[fallbackSelfRegIngress]/[host].
 * - Reuses shared [LocalRpcTrustRefreshLoop] and [LocalRpcMasterSelfRegistrationIngress] (ensuring
 *   `Dispatchers.IO` handler dispatch and immediate terminal-operation scope reclamation).
 */
internal class LocalRpcDirectHostOwner(
    private val scope: CoroutineScope,
    val appId: AppId,
    val deviceName: String,
    val lan: OrganizationLan,
    private val trustedClientsProvider: () -> Set<PeerFingerprint>,
    val advertise: Boolean = true,
    private val selfRegistrationHandler: LocalRpcSelfRegistrationHandler? = null,
    private val deviceIdForFingerprint: ((PeerFingerprint) -> DomainId?)? = null,
    private val peerRegistration: LocalMasterRpcPeerRegistration? = null,
    private val rpcTrust: LocalMasterRpcTrust? = null,
    private val platform: () -> RpcPlatform,
    private val diagComponent: String = "ios.rpc.host",
    private val ownerLabel: String = "iOS RPC Host",
    private val isRemoteSignInAllowed: () -> Boolean = { true },
    private val preferredListenPort: Int? = null,
) {
    private var activeLan: OrganizationLan = lan.withPreferredPortOrOriginal(preferredListenPort)
    private val gate = Mutex()
    private val trustReloadLock = Mutex()
    private val hostJob = SupervisorJob()
    private val hostScope = CoroutineScope(scope.coroutineContext.minusKey(Job) + hostJob)
    private val retired = CompletableDeferred<Unit>()
    private var sessionIngress: LocalRpcMasterSessionIngress? = null
    private var fallbackSelfRegIngress: LocalRpcMasterSelfRegistrationIngress? = null
    private var trustRefreshJob: Job? = null
    private var closing: CompletableDeferred<Unit>? = null
    private var host: RpcHost? = null
    private var started = false

    @Volatile
    private var closed = false

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                retired.await()
            } finally {
                withContext(NonCancellable) {
                    try {
                        close()
                    } catch (failure: Throwable) {
                        PosDiag.warn(diagComponent, "host_owner_close_uncertain", error = failure)
                    }
                }
            }
        }
    }

    suspend fun acquireIdentity(): RpcLocalIdentity = gate.withLock {
        check(!closed) { "$ownerLabel owner is closed" }
        ensureHostLocked().localIdentity
    }

    suspend fun start(): RpcEndpoint = gate.withLock {
        check(!closed) { "$ownerLabel owner is closed" }
        var active = ensureHostLocked()
        if (!started) {
            try {
                active.start()
            } catch (failure: Throwable) {
                rollbackHostStartLocked(active)
                val attemptedPort = activeLan.listenPort
                if (failure !is CancellationException && lan.listenPort == 0 && attemptedPort != 0) {
                    PosDiag.warn(
                        component = diagComponent,
                        event = "preferred_port_bind_failed_fallback_ephemeral",
                        fields = mapOf(
                            "preferredPort" to attemptedPort.toString(),
                            "address" to lan.localAddress,
                        ),
                        error = failure,
                    )
                    activeLan = lan
                    active = ensureHostLocked()
                    try {
                        active.start()
                    } catch (fallbackFailure: Throwable) {
                        rollbackHostStartLocked(active)
                        throw fallbackFailure
                    }
                } else {
                    throw failure
                }
            }
            started = true
            startTrustRefreshLocked(active)
        }
        active.endpoint()
    }

    private suspend fun rollbackHostStartLocked(active: RpcHost) {
        val ingressToClose = sessionIngress
        sessionIngress = null
        val fallbackToClose = fallbackSelfRegIngress
        fallbackSelfRegIngress = null
        if (host === active) host = null
        withContext(NonCancellable) {
            runCatching { ingressToClose?.closeOwned() }
                .onFailure { PosDiag.warn(diagComponent, "host_start_rollback_ingress_failed", error = it) }
            runCatching { fallbackToClose?.closeOwned() }
                .onFailure { PosDiag.warn(diagComponent, "host_start_rollback_fallback_failed", error = it) }
            runCatching { active.close() }
                .onFailure { PosDiag.warn(diagComponent, "host_start_rollback_close_failed", error = it) }
        }
    }

    private fun startTrustRefreshLocked(activeHost: RpcHost) {
        val trust = rpcTrust ?: return
        if (trustRefreshJob != null) return
        trustRefreshJob = hostScope.launch {
            LocalRpcTrustRefreshLoop.run(
                scope = hostScope,
                invalidations = trust.hostClientInvalidations,
                diagComponent = diagComponent,
                retryEventName = "trust_refresh_retry",
                isStopped = { closed },
                backoffMillis = { attempt ->
                    LocalRpcTrustRefreshLoop.defaultBackoffMillis(attempt, burstStepMs = 300L)
                },
                reload = {
                    var didReload = false
                    trustReloadLock.withLock {
                        val active = gate.withLock {
                            if (closed || !started || host !== activeHost) null else activeHost
                        }
                        if (active != null) {
                            active.reloadTrustFromStore()
                            didReload = true
                        }
                    }
                    if (didReload) {
                        PosDiag.info(
                            component = diagComponent,
                            event = "trust_reloaded",
                        )
                    }
                },
                onFatalRetire = {
                    runCatching { close() }
                },
            )
        }
    }

    suspend fun endpoint(): RpcEndpoint = gate.withLock {
        check(!closed && started) { "$ownerLabel is not started" }
        checkNotNull(host).endpoint()
    }

    suspend fun reloadTrust() {
        trustReloadLock.withLock {
            val active = gate.withLock {
                if (closed || !started) null else host
            } ?: return
            active.reloadTrustFromStore()
        }
    }

    suspend fun close() {
        val callerJob = currentCoroutineContext()[Job]
        withContext(NonCancellable) {
            val existingClose: CompletableDeferred<Unit>?
            val ownedClose: CompletableDeferred<Unit>?
            val refreshToJoin: Job?
            val ingressToClose: LocalRpcMasterSessionIngress?
            val fallbackRegToClose: LocalRpcMasterSelfRegistrationIngress?
            val hostToClose: RpcHost?
            gate.withLock {
                val inFlight = closing
                if (inFlight != null) {
                    existingClose = inFlight
                    ownedClose = null
                    refreshToJoin = null
                    ingressToClose = null
                    fallbackRegToClose = null
                    hostToClose = null
                } else {
                    val deferred = CompletableDeferred<Unit>()
                    closing = deferred
                    closed = true
                    sessionIngress?.deny()
                    fallbackSelfRegIngress?.deny()
                    existingClose = null
                    ownedClose = deferred
                    refreshToJoin = trustRefreshJob
                    trustRefreshJob = null
                    ingressToClose = sessionIngress
                    sessionIngress = null
                    fallbackRegToClose = fallbackSelfRegIngress
                    fallbackSelfRegIngress = null
                    hostToClose = host
                    host = null
                    started = false
                }
            }
            if (existingClose != null) {
                if (callerJob != null && hostJob.children.any { it === callerJob }) return@withContext
                existingClose.await()
                return@withContext
            }
            val deferred = checkNotNull(ownedClose)
            var firstFailure: Throwable? = null
            fun recordFailure(failure: Throwable) {
                if (firstFailure == null) firstFailure = failure
            }
            try {
                if (refreshToJoin != null && refreshToJoin !== callerJob) {
                    try {
                        refreshToJoin.cancelAndJoin()
                    } catch (failure: Throwable) {
                        recordFailure(failure)
                    }
                }
                try {
                    ingressToClose?.closeOwned()
                } catch (failure: Throwable) {
                    recordFailure(failure)
                }
                try {
                    fallbackRegToClose?.closeOwned()
                } catch (failure: Throwable) {
                    recordFailure(failure)
                }
                try {
                    hostToClose?.close()
                } catch (failure: Throwable) {
                    recordFailure(failure)
                }
                try {
                    if (callerJob != null && (refreshToJoin === callerJob || hostJob.children.any { it === callerJob })) {
                        hostJob.cancel()
                    } else {
                        hostJob.cancelAndJoin()
                    }
                } catch (failure: Throwable) {
                    recordFailure(failure)
                }
                retired.complete(Unit)
                val failure = firstFailure
                if (failure != null) {
                    deferred.completeExceptionally(failure)
                    throw failure
                }
                deferred.complete(Unit)
            } catch (failure: Throwable) {
                retired.complete(Unit)
                if (!deferred.isCompleted) {
                    deferred.completeExceptionally(failure)
                }
                throw failure
            }
        }
    }

    private suspend fun ensureHostLocked(): RpcHost {
        host?.let { return it }
        val reg = peerRegistration
        val masterTrust = rpcTrust
        if (reg != null && masterTrust != null) {
            val trustStore = LocalRpcTrustStore(masterTrust)
            val parentJob = scope.coroutineContext[Job] ?: hostJob
            val ingress = LocalRpcMasterSessionIngress(
                registration = reg,
                cleanupScope = hostScope,
                parent = parentJob,
                ownsRegistration = false,
                selfRegistrationHandler = selfRegistrationHandler,
                isRemoteSignInAllowed = isRemoteSignInAllowed,
            )
            val created = try {
                RpcHost.create(platform(), hostScope) {
                    this.appId = this@LocalRpcDirectHostOwner.appId
                    this.deviceName = this@LocalRpcDirectHostOwner.deviceName
                    this.lan = this@LocalRpcDirectHostOwner.activeLan
                    this.trustStore = trustStore
                    this.logger = LocalRpcPosDiagP2pLogger
                    this.advertise = this@LocalRpcDirectHostOwner.advertise
                    this.allowNearbyPairing = false
                    ingress.install(this)
                }
            } catch (failure: Throwable) {
                withContext(NonCancellable) {
                    runCatching { ingress.closeOwned() }
                        .onFailure {
                            PosDiag.warn(
                                component = diagComponent,
                                event = "host_create_rollback_ingress_failed",
                                error = it,
                            )
                        }
                }
                throw failure
            }
            sessionIngress = ingress
            host = created
            return created
        }
        val trust = LocalRpcPinnedTrustStore(
            expectedAppId = appId,
            allowedPurposes = setOf(RpcTrustPurpose.HostClients),
            fingerprintsProvider = trustedClientsProvider,
            label = "$ownerLabel",
        )
        val fallbackReg = selfRegistrationHandler?.let { regHandler ->
            LocalRpcMasterSelfRegistrationIngress.forPinnedTrustedPeers(
                trustedClientsProvider = trustedClientsProvider,
                deviceIdForFingerprint = deviceIdForFingerprint,
                handler = regHandler,
                isRetired = { closed },
                isRemoteSignInAllowed = isRemoteSignInAllowed,
            )
        }
        val created = try {
            RpcHost.create(platform(), hostScope) {
                this.appId = this@LocalRpcDirectHostOwner.appId
                this.deviceName = this@LocalRpcDirectHostOwner.deviceName
                this.lan = this@LocalRpcDirectHostOwner.activeLan
                this.trustStore = trust
                this.logger = LocalRpcPosDiagP2pLogger
                this.advertise = this@LocalRpcDirectHostOwner.advertise
                this.allowNearbyPairing = false
                fallbackReg?.install(this)
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                fallbackReg?.let { ingress ->
                    runCatching { ingress.closeOwned() }
                        .onFailure {
                            PosDiag.warn(
                                component = diagComponent,
                                event = "host_create_rollback_fallback_reg_failed",
                                error = it,
                            )
                        }
                }
            }
            throw failure
        }
        fallbackSelfRegIngress = fallbackReg
        host = created
        return created
    }

    override fun toString(): String = "LocalRpcDirectHostOwner([REDACTED])"
}

/**
 * Pure-Kotlin direct LAN Client owner pinned strictly to the approved Master's [PeerFingerprint]
 * (currently backing `IosOriginalRpcClientOwner`).
 *
 * Serializes concurrent [connect] attempts and closes/clears the in-flight [RpcClient] if readiness
 * times out, fails, or is cancelled so no half-open connection leaks.
 */
internal class LocalRpcDirectClientOwner(
    scope: CoroutineScope,
    val appId: AppId,
    val deviceName: String,
    val lan: OrganizationLan,
    val approvedMasterFingerprint: PeerFingerprint,
    private val platform: () -> RpcPlatform,
    private val ownerLabel: String = "iOS RPC Client",
) {
    private val gate = Mutex()
    private val connectGate = Mutex()
    private val clientJob = SupervisorJob()
    private val clientScope = CoroutineScope(scope.coroutineContext.minusKey(Job) + clientJob)
    private val retired = CompletableDeferred<Unit>()
    private var closing: CompletableDeferred<Unit>? = null
    private var client: RpcClient? = null

    @Volatile
    private var closed = false

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                retired.await()
            } finally {
                withContext(NonCancellable) {
                    try {
                        close()
                    } catch (failure: Throwable) {
                        PosDiag.warn("ios.rpc.client", "client_owner_close_uncertain", error = failure)
                    }
                }
            }
        }
    }

    fun transportConnectedNow(): Boolean = !closed && client?.state?.value == RpcConnectionState.Ready

    suspend fun acquireIdentity(): RpcLocalIdentity = gate.withLock {
        check(!closed) { "$ownerLabel owner is closed" }
        ensureClientLocked().localIdentity
    }

    suspend fun startDiscovery(): Unit = gate.withLock {
        check(!closed) { "$ownerLabel owner is closed" }
        val active = ensureClientLocked()
        active.startDiscovery()
        check(active.discoveryState.value == FeatureState.Active) {
            "$ownerLabel discovery is unavailable"
        }
    }

    suspend fun connect(endpoint: RpcEndpoint) {
        connectGate.withLock {
            val active = gate.withLock {
                check(!closed) { "$ownerLabel owner is closed" }
                require(lan.allows(endpoint.address)) { "Host endpoint is outside approved private LAN" }
                ensureClientLocked().also {
                    it.connect(RpcSelectedHost(approvedMasterFingerprint, endpoint))
                }
            }
            var reachedReady = false
            try {
                if (active.state.value == RpcConnectionState.Connecting ||
                    active.state.value == RpcConnectionState.Negotiating
                ) {
                    withTimeoutOrNull(CONNECT_READY_TIMEOUT_MS) {
                        active.state.first {
                            closed || (it != RpcConnectionState.Connecting && it != RpcConnectionState.Negotiating)
                        }
                    }
                }
                check(!closed) { "$ownerLabel owner is closed" }
                val finalState = active.state.value
                val finalDiag = active.diagnostics.value.lastTransportFailureCode.name
                check(finalState == RpcConnectionState.Ready) {
                    "$ownerLabel connection did not reach Ready state (state=$finalState, diag=$finalDiag)"
                }
                reachedReady = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                if (!reachedReady) {
                    withContext(NonCancellable) {
                        val toClose = gate.withLock {
                            if (client === active) {
                                client = null
                                active
                            } else {
                                null
                            }
                        }
                        if (toClose != null) {
                            runCatching { toClose.close() }
                        }
                    }
                }
            }
        }
    }

    suspend fun close(): Unit = withContext(NonCancellable) {
        val existingClose: CompletableDeferred<Unit>?
        val ownedClose: CompletableDeferred<Unit>?
        val clientToClose: RpcClient?
        gate.withLock {
            val inFlight = closing
            if (inFlight != null) {
                existingClose = inFlight
                ownedClose = null
                clientToClose = null
            } else {
                val deferred = CompletableDeferred<Unit>()
                closing = deferred
                closed = true
                existingClose = null
                ownedClose = deferred
                clientToClose = client
                client = null
            }
        }
        if (existingClose != null) {
            existingClose.await()
            return@withContext
        }
        val deferred = checkNotNull(ownedClose)
        var firstFailure: Throwable? = null
        try {
            try {
                clientToClose?.close()
            } catch (failure: Throwable) {
                firstFailure = failure
            }
            try {
                clientJob.cancelAndJoin()
            } catch (failure: Throwable) {
                if (firstFailure == null) firstFailure = failure
            }
            retired.complete(Unit)
            val failure = firstFailure
            if (failure != null) {
                deferred.completeExceptionally(failure)
                throw failure
            }
            deferred.complete(Unit)
        } catch (failure: Throwable) {
            retired.complete(Unit)
            if (!deferred.isCompleted) deferred.completeExceptionally(failure)
            throw failure
        }
    }

    private suspend fun ensureClientLocked(): RpcClient {
        client?.let { return it }
        val pins = setOf(approvedMasterFingerprint)
        val trust = LocalRpcPinnedTrustStore(
            expectedAppId = appId,
            allowedPurposes = setOf(RpcTrustPurpose.SelectedHosts, RpcTrustPurpose.SelectedHostPreference),
            fingerprintsProvider = { pins },
            label = ownerLabel,
        )
        return RpcClient.create(platform(), clientScope) {
            this.appId = this@LocalRpcDirectClientOwner.appId
            this.deviceName = this@LocalRpcDirectClientOwner.deviceName
            this.lan = this@LocalRpcDirectClientOwner.lan
            this.trustStore = trust
            this.logger = LocalRpcPosDiagP2pLogger
            this.transportReconnect = false
        }.also { client = it }
    }

    override fun toString(): String = "LocalRpcDirectClientOwner([REDACTED])"

    private companion object {
        private const val CONNECT_READY_TIMEOUT_MS = 10_000L
    }
}
