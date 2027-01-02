package com.ukkera.pos.rpc

import com.ukkera.pos.security.LocalDevicePairingProfileV2
import com.ukkera.pos.security.LocalDevicePairingApprovedMaster
import com.ukkera.pos.database.LocalMasterClientRpcBridgeV1
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LocalMasterRpcReadStage
import com.ukkera.pos.database.reportLocalMasterRpcReadFailure
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingSdkOriginal
import com.ukkera.pos.security.LocalMasterSdkOriginal
import dev.p2pkit.core.AppId
import dev.p2pkit.core.FeatureState
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcClient
import dev.p2pkit.rpc.RpcConnectionState
import dev.p2pkit.rpc.RpcDiscoveredHost
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcHost
import dev.p2pkit.rpc.RpcHostState
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcProcedure
import dev.p2pkit.rpc.RpcReply
import dev.p2pkit.rpc.RpcRetry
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.time.Duration.Companion.seconds

/** Identity ownership phase; READY does not itself assert activated transport. */
public enum class LocalRpcFactoryPhase { NEW, ACQUIRING, READY, CLOSING, CLOSED, UNCERTAIN }

/**
 * Retains one actual official RPC factory role for native identity acquisition/reconstruction.
 * All policy and lifetime handling is shared; the platform supplies its genuine RpcPlatform,
 * retained application lifetime, explicit LAN and local durable trust store.
 *
 * Its public identity-only boundary exposes no raw role or networking. Internal activation is
 * confined to the service-retained original Host and the qualified selected-original Client.
 * Public identity correspondence is not native custody, Master selection, device admission or
 * employee authority. Native composition must retain this owner before calling [acquire], and
 * independently persist/qualify its original before enabling RPC traffic.
 *
 * An abandoned waiter does not abandon construction or an admitted transport operation. Close
 * first denies publication, drains that acquisition/start/connect/endpoint work, and awaits the
 * exact role's close. An uncertain constructor without a returned handle or failed close remains
 * retained and unavailable; no automatic replacement is allocated.
 */
public class LocalRpcFactoryOwner private constructor(
    private val platform: RpcPlatform,
    applicationScope: CoroutineScope,
    private val appId: AppId,
    private val exactDeviceName: String,
    private val lan: OrganizationLan,
    private val trustStore: RpcTrustStore,
    private val host: Boolean,
    private val matchesOriginal: ((RpcLocalIdentity) -> Boolean)?,
    private val sessionIngress: LocalRpcMasterSessionIngress? = null,
    private val servingCurrent: (() -> Boolean)? = null,
    private val advertiseHost: Boolean = false,
) {
    private val gate: Mutex = Mutex()
    private val state: MutableStateFlow<LocalRpcFactoryPhase> = MutableStateFlow(LocalRpcFactoryPhase.NEW)
    public val phase: StateFlow<LocalRpcFactoryPhase> = state.asStateFlow()
    private val parent: Job = requireNotNull(applicationScope.coroutineContext[Job]) {
        "A retained application lifetime is required"
    }.also {
        require(it.isActive) { "The application lifetime is inactive" }
        LocalDevicePairingProfileV2.validateAcquisitionText(appId.value)
        LocalDevicePairingProfileV2.validateAcquisitionText(exactDeviceName)
    }
    // Independent of a requesting coroutine, but watched/drained by the retained parent lifetime.
    private val ownerJob: Job = SupervisorJob()
    private val scope: CoroutineScope = CoroutineScope(applicationScope.coroutineContext.minusKey(Job) + ownerJob)
    private var acquisition: Deferred<RpcLocalIdentity>? = null
    private var starting: Deferred<Unit>? = null
    private var endpointRead: Deferred<RpcEndpoint>? = null
    private var connecting: Deferred<Unit>? = null
    private var discoveryStarting: Deferred<Unit>? = null
    private var discoveredConnectionTarget: RpcDiscoveredHost? = null
    private var authenticationCalls: Int = 0 // Shared selected-Client call loans, including directory work.
    private var directoryBridge: LocalMasterClientRpcBridgeV1? = null
    private val authenticationDrained: CompletableDeferred<Unit> = CompletableDeferred()
    private var connectionTarget: RpcSelectedHost? = null
    private var closing: Deferred<Unit>? = null
    private var role: OwnedRole? = null
    // Published only after exact selected-original negotiation; never exposes the SDK role.
    private val selectedConnection = MutableStateFlow<OwnedRole.Client?>(null)
    private var constructorEntered: Boolean = false
    private val retired: CompletableDeferred<Unit> = CompletableDeferred()

    init {
        applicationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            ensureLocalRpcPlatformDiagnosticsStarted()
            try {
                retired.await()
            } finally {
                // Parent cancellation is a request for actual close, not proof of native cleanup.
                withContext(NonCancellable) {
                    try { closeOwned() }
                    catch (failure: Exception) {
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = if (host) "rpc.host" else "rpc.client",
                            event = "factory_close_uncertain",
                            error = failure,
                        )
                    }
                }
            }
        }
    }

    /** Read actual factory-owned identity, without activating any network or POS authority. */
    public suspend fun acquire(): RpcLocalIdentity {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(parent.isActive && state.value in setOf(LocalRpcFactoryPhase.NEW,
                LocalRpcFactoryPhase.ACQUIRING, LocalRpcFactoryPhase.READY)) { "RPC identity owner is unavailable" }
            acquisition ?: scope.async(start = CoroutineStart.LAZY) { acquireOwned() }.also {
                acquisition = it
                state.value = LocalRpcFactoryPhase.ACQUIRING
                it.start()
            }
        }
        val identity = pending.await()
        currentCoroutineContext().ensureActive()
        gate.withLock {
            check(parent.isActive && state.value == LocalRpcFactoryPhase.READY) { "RPC identity owner is retired" }
        }
        return identity
    }

    /** Only the privately retained original-service route can activate this exact Host. */
    internal suspend fun startServingHost() {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireAvailable()
            requireServingHost()
            starting ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    acquire()
                    val retained = gate.withLock {
                        requireReady()
                        requireServingHost()
                        checkNotNull(role as? OwnedRole.Host) { "Original RPC Host is unavailable" }
                    }
                    // This store only asserts the current complete durable native set. It
                    // cannot enroll peers or repair a stale SDK cache before activation.
                    trustStore.replace(appId, RpcTrustPurpose.HostClients, retained.trustedFingerprints)
                    gate.withLock { requireReady(); requireServingHost() }
                    val startMark = kotlin.time.TimeSource.Monotonic.markNow()
                    try {
                        retained.start()
                    } catch (startFailure: Throwable) {
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = "rpc.host",
                            event = "host_start_failed",
                            latencyMs = startMark.elapsedNow().inWholeMilliseconds,
                            fields = buildMap {
                                put("hostFpPrefix", retained.identity.fingerprint.value.take(12))
                                put("appId", appId.value)
                                put("advertise", advertiseHost.toString())
                                put("trustedCount", retained.trustedFingerprints.size.toString())
                                put("sdkState", retained.state.toString())
                                putRpcDiagnostics(startFailure, retained.diagnostics)
                                putAll(localRpcPlatformLanDiagSnapshot(lan))
                            },
                            error = startFailure,
                        )
                        throw startFailure
                    }
                    gate.withLock {
                        requireReady()
                        requireServingHost()
                        check(retained.state == RpcHostState.Running) { "Original RPC Host is not running" }
                    }
                } catch (failure: Throwable) {
                    retireFailedOperation()
                    throw failure
                }
            }.also { starting = it; it.start() }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        assertServingHostRunning()
    }

    /** Called by the retained original owner's refresh job after native settlement.
     * Reconcile this SAME running Host; the SDK preserves unchanged peers/scopes.
     * No native/Room loan or factory mutex spans SDK reconciliation/peer cleanup. */
    internal suspend fun reloadServingHostTrust() {
        currentCoroutineContext().ensureActive()
        val retained = gate.withLock {
            requireReady()
            requireServingHost()
            checkNotNull(role as? OwnedRole.Host).also {
                check(it.state == RpcHostState.Running) { "Original RPC Host is not running" }
            }
        }
        try {
            retained.reloadTrustFromStore()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            // Do not retire a still-running Host on recoverable transient trust-read errors so
            // LocalRpcOriginalHostOwner's bounded convergence backoff can retry and recover.
            val hostStopped = gate.withLock {
                role !== retained || retained.state != RpcHostState.Running
            }
            if (hostStopped) {
                withContext(NonCancellable) { retireFailedOperation() }
            }
            throw failure
        }
        val stillRunning = gate.withLock {
            requireReady()
            requireServingHost()
            role === retained && retained.state == RpcHostState.Running
        }
        if (!stillRunning) {
            withContext(NonCancellable) { retireFailedOperation() }
            error("Original RPC Host is not running")
        }
    }

    /** Observe the exact SDK role, including when an original-owner startup result was cached. */
    internal suspend fun assertServingHostRunning() {
        currentCoroutineContext().ensureActive()
        val running = gate.withLock {
            requireReady()
            requireServingHost()
            (role as? OwnedRole.Host)?.state == RpcHostState.Running
        }
        if (!running) {
            withContext(NonCancellable) { retireFailedOperation() }
            error("Original RPC Host is not running")
        }
        currentCoroutineContext().ensureActive()
    }

    /** Fresh numeric information from the same explicitly started, retained official Host. */
    internal suspend fun servingEndpoint(): RpcEndpoint {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireAvailable()
            requireServingHost()
            val startup = checkNotNull(starting) { "Original RPC Host has not been started" }
            endpointRead?.takeUnless { it.isCompleted } ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    startup.await()
                    val retained = gate.withLock {
                        requireReady()
                        requireServingHost()
                        checkNotNull(role as? OwnedRole.Host) { "Original RPC Host is unavailable" }
                    }
                    val endpoint = retained.endpoint()
                    gate.withLock {
                        requireReady()
                        requireServingHost()
                        check(retained.state == RpcHostState.Running) { "Original RPC Host is not running" }
                    }
                    endpoint
                } catch (failure: Throwable) {
                    retireFailedOperation()
                    throw failure
                }
            }.also { endpointRead = it; it.start() }
        }
        val endpoint = pending.await()
        currentCoroutineContext().ensureActive()
        assertServingHostRunning()
        return endpoint
    }

    /** Advisory discovery on the same retained original Client; it creates no trust or session. */
    internal suspend fun startSelectedClientDiscovery(): Flow<List<RpcDiscoveredHost>> {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireAvailable()
            check(!host && trustStore is LocalRpcSelectedMasterTrustStore) { "Selected-original RPC Client is unavailable" }
            discoveryStarting ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    acquire()
                    val retained = gate.withLock { requireReady(); checkNotNull(role as? OwnedRole.Client) }
                    val startMark = kotlin.time.TimeSource.Monotonic.markNow()
                    try {
                        retained.startDiscovery()
                    } catch (discoveryFailure: Throwable) {
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = "rpc.client",
                            event = "discovery_start_failed",
                            latencyMs = startMark.elapsedNow().inWholeMilliseconds,
                            fields = buildMap {
                                put("clientFpPrefix", retained.identity.fingerprint.value.take(12))
                                put("appId", appId.value)
                                put("sdkState", retained.state.toString())
                                put("connFailures", retained.diagnostics.connectionFailures.toString())
                                put("protoFailures", retained.diagnostics.protocolFailures.toString())
                                putRpcDiagnostics(discoveryFailure, retained.diagnostics)
                                putAll(localRpcPlatformLanDiagSnapshot(lan))
                            },
                            error = discoveryFailure,
                        )
                        throw discoveryFailure
                    }
                    gate.withLock { requireReady() }
                } catch (failure: Throwable) {
                    retireFailedOperation()
                    throw failure
                }
            }.also { discoveryStarting = it; it.start() }
        }
        pending.await()
        return gate.withLock { requireReady(); checkNotNull(role as? OwnedRole.Client).discoveryHosts }
    }

    /** A discovered address is resolved only by the SDK, against the approved original pin. */
    internal suspend fun connectDiscoveredHost(host: RpcDiscoveredHost, expectedFingerprint: PeerFingerprint) {
        currentCoroutineContext().ensureActive()
        require(host.fingerprint == expectedFingerprint) { "Discovered Master differs from the paired original" }
        val pending = gate.withLock {
            requireAvailable()
            check(!this.host && trustStore is LocalRpcSelectedMasterTrustStore && connectionTarget == null) {
                "Selected-original RPC Client is unavailable"
            }
            discoveredConnectionTarget?.let { original ->
                check(original.peer.id == host.peer.id && original.fingerprint == host.fingerprint) {
                    "Original discovered Master selection differs"
                }
            }
            connecting ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    acquire()
                    val retained = gate.withLock { requireReady(); checkNotNull(role as? OwnedRole.Client) }
                    trustStore.replace(appId, RpcTrustPurpose.SelectedHosts, setOf(expectedFingerprint))
                    gate.withLock { requireReady() }
                    val startMark = kotlin.time.TimeSource.Monotonic.markNow()
                    try {
                        retained.connect(host)
                    } catch (connectFailure: Throwable) {
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = "rpc.client",
                            event = "connect_discovered_failed",
                            latencyMs = startMark.elapsedNow().inWholeMilliseconds,
                            fields = buildMap {
                                put("clientFpPrefix", retained.identity.fingerprint.value.take(12))
                                put("targetFpPrefix", expectedFingerprint.value.take(12))
                                put("appId", appId.value)
                                put("sdkState", retained.state.toString())
                                put("connFailures", retained.diagnostics.connectionFailures.toString())
                                put("protoFailures", retained.diagnostics.protocolFailures.toString())
                                putRpcDiagnostics(connectFailure, retained.diagnostics)
                                putAll(localRpcPlatformLanDiagSnapshot(lan))
                            },
                            error = connectFailure,
                        )
                        throw connectFailure
                    }
                    trustStore.replace(appId, RpcTrustPurpose.SelectedHosts, setOf(expectedFingerprint))
                    gate.withLock {
                        requireReady()
                        val observed = retained.state
                        check(observed == RpcConnectionState.Ready) { "Original RPC Client is not connected: $observed" }
                        selectedConnection.value = retained
                    }
                } catch (failure: Throwable) {
                    retireFailedOperation()
                    throw failure
                }
            }.also { discoveredConnectionTarget = host; connecting = it; it.start() }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        trustStore.replace(appId, RpcTrustPurpose.SelectedHosts, setOf(expectedFingerprint))
        assertSelectedClientConnected()
    }

    /** One exact numeric selection, only with the internally qualified original-Master store. */
    internal suspend fun connectSelectedHost(selectedHost: RpcSelectedHost) {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireAvailable()
            check(!host && trustStore is LocalRpcSelectedMasterTrustStore && discoveredConnectionTarget == null) {
                "Selected-original RPC Client is unavailable"
            }
            connectionTarget?.let { original ->
                check(original.fingerprint == selectedHost.fingerprint &&
                    original.endpoint.address == selectedHost.endpoint.address &&
                    original.endpoint.port == selectedHost.endpoint.port) { "Original Master selection differs" }
            }
            connecting ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    acquire()
                    val retained = gate.withLock {
                        requireReady()
                        checkNotNull(role as? OwnedRole.Client) { "Selected-original RPC Client is unavailable" }
                    }
                    trustStore.replace(appId, RpcTrustPurpose.SelectedHosts, setOf(selectedHost.fingerprint))
                    gate.withLock { requireReady() }
                    val startMark = kotlin.time.TimeSource.Monotonic.markNow()
                    try {
                        retained.connect(selectedHost)
                    } catch (connectFailure: Throwable) {
                        com.ukkera.pos.diagnostics.PosDiag.warn(
                            component = "rpc.client",
                            event = "connect_selected_failed",
                            latencyMs = startMark.elapsedNow().inWholeMilliseconds,
                            fields = buildMap {
                                put("clientFpPrefix", retained.identity.fingerprint.value.take(12))
                                put("targetFpPrefix", selectedHost.fingerprint.value.take(12))
                                put("appId", appId.value)
                                put("endpoint", "${selectedHost.endpoint.address}:${selectedHost.endpoint.port}")
                                put("sdkState", retained.state.toString())
                                put("connFailures", retained.diagnostics.connectionFailures.toString())
                                put("protoFailures", retained.diagnostics.protocolFailures.toString())
                                putRpcDiagnostics(connectFailure, retained.diagnostics)
                                putAll(localRpcPlatformLanDiagSnapshot(lan))
                            },
                            error = connectFailure,
                        )
                        throw connectFailure
                    }
                    // The selected native owner must still be current after actual negotiation.
                    trustStore.replace(appId, RpcTrustPurpose.SelectedHosts, setOf(selectedHost.fingerprint))
                    gate.withLock {
                        requireReady()
                        val observed = retained.state
                        check(observed == RpcConnectionState.Ready) { "Original RPC Client is not connected: $observed" }
                        selectedConnection.value = retained
                    }
                } catch (failure: Throwable) {
                    retireFailedOperation()
                    throw failure
                }
            }.also { connectionTarget = selectedHost; connecting = it; it.start() }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        trustStore.replace(appId, RpcTrustPurpose.SelectedHosts, setOf(selectedHost.fingerprint))
        val ready = gate.withLock {
            requireReady()
            (role as? OwnedRole.Client)?.state == RpcConnectionState.Ready
        }
        if (!ready) {
            withContext(NonCancellable) { retireFailedOperation() }
            error("Original RPC Client is not connected")
        }
        currentCoroutineContext().ensureActive()
    }

    /** Local lifetime sample, not admission/session/permission authority or a connection attempt. */
    internal fun selectedClientConnectedNow(): Boolean = parent.isActive &&
        state.value == LocalRpcFactoryPhase.READY && selectedConnection.value?.state == RpcConnectionState.Ready

    /** Failure-only fixed observations. No messages, identities, payloads or state repair. */
    internal fun reportSelectedClientFailure(failure: Throwable?) {
        try {
            reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_DIRECTORY_CALL, failure)
            reportLocalMasterRpcReadFailure(if (state.value == LocalRpcFactoryPhase.READY)
                LocalMasterRpcReadStage.CLIENT_FACTORY_READY else LocalMasterRpcReadStage.CLIENT_FACTORY_NOT_READY, null)
            if (!parent.isActive) reportLocalMasterRpcReadFailure(LocalMasterRpcReadStage.CLIENT_PARENT_ENDED, null)
            val client = selectedConnection.value
            val stage = when (client?.state) {
                RpcConnectionState.Ready -> LocalMasterRpcReadStage.CLIENT_SDK_READY
                RpcConnectionState.Disconnected -> LocalMasterRpcReadStage.CLIENT_SDK_DISCONNECTED
                RpcConnectionState.Closed -> LocalMasterRpcReadStage.CLIENT_SDK_CLOSED
                RpcConnectionState.Failed -> LocalMasterRpcReadStage.CLIENT_SDK_FAILED
                else -> LocalMasterRpcReadStage.CLIENT_SDK_OTHER
            }
            reportLocalMasterRpcReadFailure(stage, null)
            client?.diagnostics?.let { diagnostics ->
                if (diagnostics.protocolFailures > 0) reportLocalMasterRpcReadFailure(
                    LocalMasterRpcReadStage.CLIENT_SDK_PROTOCOL_FAILURE_RECORDED, null)
                if (diagnostics.connectionFailures > 0) reportLocalMasterRpcReadFailure(
                    LocalMasterRpcReadStage.CLIENT_SDK_CONNECTION_FAILURE_RECORDED, null)
            }
        } catch (_: Throwable) { /* Observation cannot change the actual failure. */ }
    }

    /** Observe the existing exact connection; this cannot start a connection or repair trust. */
    internal suspend fun assertSelectedClientConnected() {
        currentCoroutineContext().ensureActive()
        gate.withLock { requireSelectedClientConnected() }
        currentCoroutineContext().ensureActive()
    }

    /**
     * Private common call loan from the selected-original owner. Close denies new loans and drains
     * every admitted invocation before touching the exact SDK role. The outer original owner
     * separately retains complete result mapping/delivery, including abandoned interactive callers.
     */
    internal suspend fun callSelectedClientAuthentication(
        request: LocalRpcAuthenticationRequest,
    ): LocalRpcAuthenticationResponse? {
        var admitted = false
        var codec: ClientAuthenticationCodec? = null
        try {
            currentCoroutineContext().ensureActive()
            require(request.validateShape()) { "Authentication request is unavailable" }
            val retained = gate.withLock {
                requireSelectedClientConnected()
                checkNotNull(role as? OwnedRole.Client).also {
                    authenticationCalls++
                    admitted = true
                }
            }
            val exchangeCodec = ClientAuthenticationCodec(request).also { codec = it }
            val reply = retained.authenticationCall(exchangeCodec.procedure, request)
            withContext(NonCancellable) {
                gate.withLock { releaseAuthenticationCall() }
                admitted = false
            }
            gate.withLock {
                currentCoroutineContext().ensureActive()
                requireSelectedClientOwnerNotClosed(retained)
            }
            return when (reply) {
                is RpcReply.Success -> exchangeCodec.transfer(reply.value)
                is RpcReply.ApplicationError -> null
            }
        } finally {
            // Includes an SDK-decoded result abandoned by its own timeout/cancellation boundary.
            codec?.destroy()
            request.destroy()
            if (admitted) withContext(NonCancellable) { gate.withLock { releaseAuthenticationCall() } }
        }
    }

    /** Fresh identity-only probe on the existing route; it never issues or renews a login. */
    internal suspend fun callSelectedClientIdentity(
        request: LocalRpcCurrentIdentityRequest,
    ): LocalRpcCurrentIdentityResponse? {
        var admitted = false
        try {
            currentCoroutineContext().ensureActive()
            require(request.access.size == 52) { "Self-session access is unavailable" }
            val retained = gate.withLock {
                requireSelectedClientConnected()
                checkNotNull(role as? OwnedRole.Client).also { authenticationCalls++; admitted = true }
            }
            val shared = currentIdentityProcedure
            val owned = RpcProcedure(shared.name, shared.version,
                object : KSerializer<LocalRpcCurrentIdentityRequest> by shared.request {
                    override fun serialize(encoder: Encoder, value: LocalRpcCurrentIdentityRequest) {
                        check(value === request) { "Self-session request ownership differs" }
                        try { shared.request.serialize(encoder, value) } finally { value.destroy() }
                    }
                }, shared.response, shared.applicationError, shared.retrySafety,
                shared.requestLimitBytes, shared.responseLimitBytes, shared.errorLimitBytes)
            val reply = retained.identityCall(owned, request)
            gate.withLock {
                currentCoroutineContext().ensureActive()
                requireSelectedClientOwnerNotClosed(retained)
            }
            return when (reply) {
                is RpcReply.Success -> reply.value
                is RpcReply.ApplicationError -> null
            }
        } finally {
            request.destroy()
            if (admitted) withContext(NonCancellable) { gate.withLock { releaseAuthenticationCall() } }
        }
    }

    internal suspend fun callSelectedClientBranchInfo(): LocalRpcBranchInfoResponse? {
        var admitted = false
        try {
            currentCoroutineContext().ensureActive()
            val retained = gate.withLock {
                requireSelectedClientConnected()
                checkNotNull(role as? OwnedRole.Client).also { authenticationCalls++; admitted = true }
            }
            val reply = retained.branchInfoCall(LocalRpcBranchInfoRequest())
            gate.withLock {
                currentCoroutineContext().ensureActive()
                requireSelectedClientOwnerNotClosed(retained)
            }
            return when (reply) {
                is RpcReply.Success -> reply.value
                is RpcReply.ApplicationError -> null
            }
        } finally {
            if (admitted) withContext(NonCancellable) { gate.withLock { releaseAuthenticationCall() } }
        }
    }

    internal suspend fun callSelectedClientSubmitSelfRegistration(
        request: LocalRpcSelfRegistrationSubmitRequest,
    ): LocalRpcSelfRegistrationStatusResponse? {
        var admitted = false
        try {
            currentCoroutineContext().ensureActive()
            require(request.validateShape()) { "Self-registration submit request is invalid" }
            val retained = gate.withLock {
                requireSelectedClientConnected()
                checkNotNull(role as? OwnedRole.Client).also { authenticationCalls++; admitted = true }
            }
            val reply = retained.selfRegistrationSubmitCall(request)
            gate.withLock {
                currentCoroutineContext().ensureActive()
                requireSelectedClientOwnerNotClosed(retained)
            }
            return when (reply) {
                is RpcReply.Success -> reply.value
                is RpcReply.ApplicationError -> null
            }
        } finally {
            request.destroy()
            if (admitted) withContext(NonCancellable) { gate.withLock { releaseAuthenticationCall() } }
        }
    }

    internal suspend fun callSelectedClientSelfRegistrationStatus(
        request: LocalRpcSelfRegistrationStatusRequest,
    ): LocalRpcSelfRegistrationStatusResponse? =
        (callSelectedClientSelfRegistrationStatusOutcome(request) as? LocalRpcSelfRegistrationStatusOutcome.Status)?.response

    internal suspend fun callSelectedClientSelfRegistrationStatusOutcome(
        request: LocalRpcSelfRegistrationStatusRequest,
    ): LocalRpcSelfRegistrationStatusOutcome {
        var admitted = false
        try {
            currentCoroutineContext().ensureActive()
            require(request.validateShape()) { "Self-registration status request is invalid" }
            val retained = gate.withLock {
                requireSelectedClientConnected()
                checkNotNull(role as? OwnedRole.Client).also { authenticationCalls++; admitted = true }
            }
            val reply = retained.selfRegistrationStatusCall(request)
            gate.withLock {
                currentCoroutineContext().ensureActive()
                requireSelectedClientOwnerNotClosed(retained)
            }
            return when (reply) {
                is RpcReply.Success -> LocalRpcSelfRegistrationStatusOutcome.Status(reply.value)
                is RpcReply.ApplicationError -> if (reply.error == LocalRpcSelfRegistrationError.NOT_FOUND) {
                    LocalRpcSelfRegistrationStatusOutcome.NotFound
                } else {
                    LocalRpcSelfRegistrationStatusOutcome.TransientUnavailable
                }
            }
        } finally {
            if (admitted) withContext(NonCancellable) { gate.withLock { releaseAuthenticationCall() } }
        }
    }

    /** The SDK role stays private; only its owning module's fixed invocation bridge receives it. */
    internal suspend fun retainSupplierBridge(original: LocalDevicePairingSdkOriginal,
        approved: LocalDevicePairingApprovedMaster, lifetime: Job, connectionId: DomainId): LocalMasterClientRpcBridgeV1 =
        retainDirectoryBridge(original, approved, lifetime, connectionId, LocalMasterRpcWorkflowProfile.SUPPLIERS)

    /** One immutable directory selection belongs to the exact retained selected Client. */
    internal suspend fun retainDirectoryBridge(original: LocalDevicePairingSdkOriginal,
        approved: LocalDevicePairingApprovedMaster, lifetime: Job, connectionId: DomainId,
        profile: LocalMasterRpcWorkflowProfile): LocalMasterClientRpcBridgeV1 =
        gate.withLock {
            currentCoroutineContext().ensureActive()
            requireSelectedClientConnected()
            val retained = directoryBridge
            if (retained != null) {
                check(retained.profile == profile) { "Directory bridge profile differs" }
                check(retained.isCurrent()) { "Directory bridge owner differs" }
                retained
            } else checkNotNull(role as? OwnedRole.Client)
                .directoryBridge(original, approved, lifetime, connectionId, profile).also { directoryBridge = it }
        }

    internal suspend fun <T : Any> withSupplierBridge(bridge: LocalMasterClientRpcBridgeV1,
        call: suspend (LocalMasterClientRpcBridgeV1) -> T): T {
        currentCoroutineContext().ensureActive()
        check(bridge.profile == LocalMasterRpcWorkflowProfile.SUPPLIERS) { "Supplier bridge profile differs" }
        return withDirectoryBridge(bridge, call)
    }

    internal suspend fun <T : Any> withDirectoryBridge(bridge: LocalMasterClientRpcBridgeV1,
        call: suspend (LocalMasterClientRpcBridgeV1) -> T): T {
        var admitted = false
        try {
            val retained = gate.withLock {
                currentCoroutineContext().ensureActive()
                requireSelectedClientConnected()
                check(directoryBridge === bridge && bridge.isCurrent()) { "Directory bridge owner differs" }
                checkNotNull(role as? OwnedRole.Client).also { authenticationCalls++; admitted = true }
            }
            val result = call(bridge)
            gate.withLock {
                currentCoroutineContext().ensureActive()
                requireSelectedClientOwnerNotClosed(retained)
                check(directoryBridge === bridge) { "Directory bridge owner differs" }
            }
            return result
        } finally {
            if (admitted) withContext(NonCancellable) { gate.withLock { releaseAuthenticationCall() } }
        }
    }

    /** Caller cancellation cannot abandon actual close or release uncertain native ownership. */
    public suspend fun close() {
        val caller = currentCoroutineContext()
        withContext(NonCancellable) { closeOwned() }
        caller.ensureActive()
    }

    private suspend fun acquireOwned(): RpcLocalIdentity {
        try {
            gate.withLock {
                check(parent.isActive && state.value == LocalRpcFactoryPhase.ACQUIRING)
                constructorEntered = true
            }
            val created = if (host) {
                OwnedRole.Host(RpcHost.create(platform, scope) {
                    appId = this@LocalRpcFactoryOwner.appId
                    deviceName = exactDeviceName
                    lan = this@LocalRpcFactoryOwner.lan
                    trustStore = this@LocalRpcFactoryOwner.trustStore
                    logger = LocalRpcPosDiagP2pLogger
                    advertise = advertiseHost
                    allowNearbyPairing = false
                    sessionIngress?.install(this)
                })
            } else {
                OwnedRole.Client(RpcClient.create(platform, scope) {
                    appId = this@LocalRpcFactoryOwner.appId
                    deviceName = exactDeviceName
                    lan = this@LocalRpcFactoryOwner.lan
                    trustStore = this@LocalRpcFactoryOwner.trustStore
                    logger = LocalRpcPosDiagP2pLogger
                    transportReconnect = false
                })
            }
            // Retain the exact returned role before inspecting its identity or publishing a result.
            gate.withLock { role = created }
            val actual = created.identity
            check(actual.appId == appId && actual.deviceName == exactDeviceName) { "RPC identity differs" }
            check(matchesOriginal?.invoke(actual) != false) { "Original RPC identity differs" }
            gate.withLock {
                check(parent.isActive && state.value == LocalRpcFactoryPhase.ACQUIRING) { "RPC identity owner is retired" }
                state.value = LocalRpcFactoryPhase.READY
            }
            return actual
        } catch (failure: Throwable) {
            gate.withLock {
                if (state.value != LocalRpcFactoryPhase.CLOSING) state.value = LocalRpcFactoryPhase.UNCERTAIN
            }
            // A returned rejected role can be closed; an unreturned factory cannot prove teardown.
            // The same original close worker owns cleanup, including after lost delivery.
            // Schedule, never await our own acquisition from its cleanup worker.
            beginClose()
            throw failure
        }
    }

    private suspend fun closeOwned() {
        val pending = beginClose()
        pending.await()
        ownerJob.cancelAndJoin()
    }

    private fun requireAvailable() {
        check(parent.isActive && state.value in setOf(LocalRpcFactoryPhase.NEW,
            LocalRpcFactoryPhase.ACQUIRING, LocalRpcFactoryPhase.READY)) { "RPC identity owner is unavailable" }
    }

    private fun requireReady() {
        check(parent.isActive && state.value == LocalRpcFactoryPhase.READY) { "RPC identity owner is retired" }
    }

    /** Exact official role's currently loaded pins; native authority is read separately. */
    internal suspend fun servingTrustSnapshot(): Set<PeerFingerprint> = gate.withLock {
        requireReady()
        requireServingHost()
        checkNotNull(role as? OwnedRole.Host).trustedFingerprints
    }

    private fun requireServingHost() {
        check(host && sessionIngress != null && sessionIngress.isCurrentForServing() && trustStore is LocalRpcTrustStore &&
            servingCurrent?.invoke() == true) { "Original-service RPC Host is unavailable" }
    }

    private fun requireSelectedClientConnected() {
        requireReady()
        check(!host && trustStore is LocalRpcSelectedMasterTrustStore &&
            (connectionTarget != null || discoveredConnectionTarget != null) &&
            connecting?.isCompleted == true && connecting?.isCancelled == false &&
            (role as? OwnedRole.Client)?.state == RpcConnectionState.Ready) {
            "Selected-original RPC Client is not connected"
        }
    }

    /** Post-call check for an already-decoded reply on the pinned client generation: allows
     * delivery if the link dropped after the reply arrived, while still failing closed if the
     * owner was explicitly closed, denied, or replaced. */
    private fun requireSelectedClientOwnerNotClosed(retained: OwnedRole.Client) {
        requireReady()
        check(!host && trustStore is LocalRpcSelectedMasterTrustStore &&
            (connectionTarget != null || discoveredConnectionTarget != null) &&
            connecting?.isCompleted == true && connecting?.isCancelled == false &&
            closing == null && role === retained) {
            "Selected original RPC Client is retired"
        }
    }

    private fun releaseAuthenticationCall() {
        check(authenticationCalls > 0) { "Authentication call ownership differs" }
        authenticationCalls--
        if (closing != null && authenticationCalls == 0) authenticationDrained.complete(Unit)
    }

    private suspend fun retireFailedOperation() {
        gate.withLock {
            if (state.value != LocalRpcFactoryPhase.CLOSING && state.value != LocalRpcFactoryPhase.CLOSED) {
                state.value = LocalRpcFactoryPhase.UNCERTAIN
            }
        }
        // Do not await the cleanup worker from an operation that cleanup itself drains.
        beginClose()
    }

    private suspend fun beginClose(): Deferred<Unit> = gate.withLock {
        closing ?: scope.async<Unit>(start = CoroutineStart.LAZY) {
            val creating = gate.withLock { acquisition }
            // Do not cancel factory work: it can own resources before returning a handle.
            creating?.join()
            val operations = gate.withLock { listOfNotNull<Job>(starting, endpointRead, connecting, discoveryStarting) }
            operations.forEach { it.join() }
            gate.withLock { if (authenticationCalls == 0) authenticationDrained.complete(Unit) }
            authenticationDrained.await()
            val retainedRole = gate.withLock { role }
            try {
                check(retainedRole != null || !constructorEntered) { "RPC construction cleanup is uncertain" }
                sessionIngress?.closeOwned()
                retainedRole?.close()
                gate.withLock {
                    role = null
                    state.value = LocalRpcFactoryPhase.CLOSED
                }
                retired.complete(Unit)
            } catch (failure: Throwable) {
                gate.withLock { state.value = LocalRpcFactoryPhase.UNCERTAIN }
                throw failure
            }
        }.also {
            closing = it
            selectedConnection.value = null
            directoryBridge?.deny()
            state.value = LocalRpcFactoryPhase.CLOSING
            sessionIngress?.deny()
            it.start()
        }
    }

    override fun toString(): String = "LocalRpcFactoryOwner([REDACTED])"

    public companion object {
        public fun captureHost(platform: RpcPlatform, applicationScope: CoroutineScope, appId: AppId,
            exactDeviceName: String, lan: OrganizationLan, trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            LocalRpcFactoryOwner(platform, applicationScope, appId, exactDeviceName, lan, trustStore, true, null)

        public fun captureClient(platform: RpcPlatform, applicationScope: CoroutineScope, appId: AppId,
            exactDeviceName: String, lan: OrganizationLan, trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            LocalRpcFactoryOwner(platform, applicationScope, appId, exactDeviceName, lan, trustStore, false, null)

        /** Private original-service serving route; callers cannot install arbitrary callbacks. */
        internal fun reconstructServingHost(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: LocalMasterSdkOriginal, lan: OrganizationLan, trustStore: RpcTrustStore,
            ingress: LocalRpcMasterSessionIngress, isCurrent: () -> Boolean): LocalRpcFactoryOwner =
            reconstructServingHost(platform, applicationScope, original, lan, trustStore, ingress, false, isCurrent)

        internal fun reconstructServingHost(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: LocalMasterSdkOriginal, lan: OrganizationLan, trustStore: RpcTrustStore,
            ingress: LocalRpcMasterSessionIngress, advertise: Boolean, isCurrent: () -> Boolean): LocalRpcFactoryOwner =
            LocalRpcFactoryOwner(platform, applicationScope, original.appId, original.exactDeviceName,
                lan, trustStore, true, { actual ->
                    original.matchesSdkTransportIdentity(actual.appId, actual.peerId, actual.fingerprint,
                        actual.pairingQr) && actual.deviceName == original.exactDeviceName
                }, ingress, isCurrent, advertise)

        /** A real Master original, never a substituted Client pairing descriptor or native key. */
        public fun reconstructHost(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: LocalMasterSdkOriginal, lan: OrganizationLan,
            trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            LocalRpcFactoryOwner(platform, applicationScope, original.appId, original.exactDeviceName,
                lan, trustStore, true, { actual ->
                    original.matchesSdkTransportIdentity(actual.appId, actual.peerId, actual.fingerprint,
                        actual.pairingQr) && actual.deviceName == original.exactDeviceName
                })

        /** Exact original DATA/name readback; custody, admission and current authority remain separate. */
        public fun reconstructHost(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: LocalDevicePairingSdkOriginal, lan: OrganizationLan,
            trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            reconstructHost(platform, applicationScope, original.identity, original.exactDeviceName,
                lan, trustStore)

        /** Exact original DATA/name readback; this does not select or trust a Master. */
        public fun reconstructClient(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: LocalDevicePairingSdkOriginal, lan: OrganizationLan,
            trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            reconstructClient(platform, applicationScope, original.identity, original.exactDeviceName,
                lan, trustStore)

        public fun reconstructHost(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: LocalDevicePairingSdkIdentityV2, exactOriginalDeviceName: String,
            lan: OrganizationLan, trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            LocalRpcFactoryOwner(platform, applicationScope, original.appId, exactOriginalDeviceName,
                lan, trustStore, true, nativeExpectation(original))

        public fun reconstructClient(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: LocalDevicePairingSdkIdentityV2, exactOriginalDeviceName: String,
            lan: OrganizationLan, trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            LocalRpcFactoryOwner(platform, applicationScope, original.appId, exactOriginalDeviceName,
                lan, trustStore, false, nativeExpectation(original))

        /** Same-process original DATA from an actual factory; not durable native admission. */
        public fun reconstructHost(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: RpcLocalIdentity, lan: OrganizationLan, trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            LocalRpcFactoryOwner(platform, applicationScope, original.appId, original.deviceName,
                lan, trustStore, true, snapshotExpectation(original))

        /** Same-process original DATA from an actual factory; not a selected-Master trust grant. */
        public fun reconstructClient(platform: RpcPlatform, applicationScope: CoroutineScope,
            original: RpcLocalIdentity, lan: OrganizationLan, trustStore: RpcTrustStore): LocalRpcFactoryOwner =
            LocalRpcFactoryOwner(platform, applicationScope, original.appId, original.deviceName,
                lan, trustStore, false, snapshotExpectation(original))

        private fun nativeExpectation(original: LocalDevicePairingSdkIdentityV2): (RpcLocalIdentity) -> Boolean =
            { actual -> original.matchesSdkTransportIdentity(actual.appId, actual.peerId,
                actual.fingerprint, actual.pairingQr) }

        private fun snapshotExpectation(original: RpcLocalIdentity): (RpcLocalIdentity) -> Boolean =
            { actual -> actual.appId == original.appId && actual.peerId == original.peerId &&
                actual.fingerprint == original.fingerprint && actual.pairingQr == original.pairingQr &&
                actual.deviceName == original.deviceName }
    }
}

private sealed interface OwnedRole {
    val identity: RpcLocalIdentity
    suspend fun close()

    class Host(private val value: RpcHost): OwnedRole {
        override val identity: RpcLocalIdentity get() = value.localIdentity
        val state: RpcHostState get() = value.state.value
        val diagnostics: dev.p2pkit.rpc.RpcDiagnostics get() = value.diagnostics.value
        val trustedFingerprints: Set<PeerFingerprint> get() = value.trust.fingerprints().toSet()
        suspend fun start() { value.start() }
        suspend fun reloadTrustFromStore() { value.reloadTrustFromStore() }
        suspend fun endpoint(): RpcEndpoint = value.endpoint()
        override suspend fun close() { value.close() }
    }
    class Client(private val value: RpcClient): OwnedRole {
        override val identity: RpcLocalIdentity get() = value.localIdentity
        val state: RpcConnectionState get() = value.state.value
        val diagnostics: dev.p2pkit.rpc.RpcDiagnostics get() = value.diagnostics.value
        suspend fun connect(host: RpcSelectedHost) {
            value.connect(host)
            awaitNegotiated()
        }
        suspend fun connect(host: RpcDiscoveredHost) {
            value.connect(host)
            awaitNegotiated()
        }
        private suspend fun awaitNegotiated() {
            if (value.state.value == RpcConnectionState.Connecting || value.state.value == RpcConnectionState.Negotiating) {
                withTimeoutOrNull(10_000) {
                    value.state.first { it != RpcConnectionState.Connecting && it != RpcConnectionState.Negotiating }
                }
            }
        }
        suspend fun startDiscovery() {
            value.startDiscovery()
            check(value.discoveryState.value == FeatureState.Active) { "Original Client discovery is unavailable" }
        }
        // Claim expiry/renewal need not change the public Peer descriptor. Read only the
        // SDK's current verified-claim snapshot; connect still performs its own fresh check.
        // Transient non-active discoveryState (e.g. Wi-Fi multicast blip) emits emptyList()
        // instead of crashing the advisory observer.
        val discoveryHosts: Flow<List<RpcDiscoveredHost>> get() = flow {
            while (true) {
                currentCoroutineContext().ensureActive()
                if (value.discoveryState.value == FeatureState.Active) {
                    emit(value.discoveredHosts())
                } else {
                    emit(emptyList())
                }
                delay(1_000)
            }
        }.distinctUntilChanged()
        private suspend inline fun <T> timedClientCall(procedureName: String, block: () -> T): T {
            val mark = kotlin.time.TimeSource.Monotonic.markNow()
            return try {
                val res = block()
                val elapsed = mark.elapsedNow().inWholeMilliseconds
                com.ukkera.pos.diagnostics.PosActionTrace.recordRpc(procedureName, elapsed, ok = true)
                if (elapsed >= 200L) {
                    com.ukkera.pos.diagnostics.PosDiag.warn(
                        component = "rpc.client.control",
                        event = "slow_call",
                        latencyMs = elapsed,
                        fields = mapOf("procedure" to procedureName),
                    )
                }
                res
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                val elapsed = mark.elapsedNow().inWholeMilliseconds
                com.ukkera.pos.diagnostics.PosActionTrace.recordRpc(procedureName, elapsed, ok = false)
                com.ukkera.pos.diagnostics.PosDiag.warn(
                    component = "rpc.client.control",
                    event = "call_failed",
                    latencyMs = elapsed,
                    fields = buildMap {
                        put("procedure", procedureName)
                        put("sdkState", value.state.value.toString())
                        putRpcDiagnostics(failure, value.diagnostics.value)
                    },
                    error = failure,
                )
                throw failure
            }
        }
        suspend fun authenticationCall(
            procedure: RpcProcedure<LocalRpcAuthenticationRequest, LocalRpcAuthenticationResponse, LocalRpcAuthenticationError>,
            request: LocalRpcAuthenticationRequest,
        ): RpcReply<LocalRpcAuthenticationResponse, LocalRpcAuthenticationError> =
            // Native authentication can own a 30-second service operation after admission.
            // Use the official SDK's supported 30-second maximum instead of its
            // 10-second default. This changes neither native deadlines nor retry identity:
            // there is still one original execution and a timeout stays uncertain.
            timedClientCall(procedure.name) {
                value.call(procedure, request, timeout = 30.seconds, retry = RpcRetry.RecoverOnly(maxAttempts = 1))
            }
        suspend fun identityCall(
            procedure: RpcProcedure<LocalRpcCurrentIdentityRequest, LocalRpcCurrentIdentityResponse, LocalRpcSessionError>,
            request: LocalRpcCurrentIdentityRequest,
        ): RpcReply<LocalRpcCurrentIdentityResponse, LocalRpcSessionError> =
            timedClientCall(procedure.name) {
                value.call(procedure, request, timeout = 30.seconds, retry = RpcRetry.RecoverOnly(maxAttempts = 1))
            }
        suspend fun branchInfoCall(
            request: LocalRpcBranchInfoRequest,
        ): RpcReply<LocalRpcBranchInfoResponse, LocalRpcSelfRegistrationError> =
            timedClientCall(selfRegistrationBranchInfoProcedure.name) {
                value.call(selfRegistrationBranchInfoProcedure, request, timeout = 15.seconds, retry = RpcRetry.RecoverOnly(maxAttempts = 1))
            }
        suspend fun selfRegistrationSubmitCall(
            request: LocalRpcSelfRegistrationSubmitRequest,
        ): RpcReply<LocalRpcSelfRegistrationStatusResponse, LocalRpcSelfRegistrationError> =
            timedClientCall(selfRegistrationSubmitProcedure.name) {
                value.call(selfRegistrationSubmitProcedure, request, timeout = 15.seconds, retry = RpcRetry.RecoverOnly(maxAttempts = 1))
            }
        suspend fun selfRegistrationStatusCall(
            request: LocalRpcSelfRegistrationStatusRequest,
        ): RpcReply<LocalRpcSelfRegistrationStatusResponse, LocalRpcSelfRegistrationError> =
            timedClientCall(selfRegistrationStatusProcedure.name) {
                value.call(selfRegistrationStatusProcedure, request, timeout = 15.seconds, retry = RpcRetry.RecoverOnly(maxAttempts = 1))
            }
        fun directoryBridge(original: LocalDevicePairingSdkOriginal, approved: LocalDevicePairingApprovedMaster,
            lifetime: Job, connectionId: DomainId, profile: LocalMasterRpcWorkflowProfile): LocalMasterClientRpcBridgeV1 =
            LocalMasterClientRpcBridgeV1.bind(value, original, approved, lifetime, connectionId, profile)
        override suspend fun close() { value.close() }
    }
}

/** Per-call ownership wrappers preserve the selected procedure's exact wire identity and codecs. */
internal class ClientAuthenticationCodec(private val request: LocalRpcAuthenticationRequest) {
    private sealed interface DecodedOwnership {
        data object Open : DecodedOwnership
        class Held(val response: LocalRpcAuthenticationResponse) : DecodedOwnership
        data object Closed : DecodedOwnership
    }
    private val decoded = MutableStateFlow<DecodedOwnership>(DecodedOwnership.Open)
    // Missing CURRENT v2 remains unavailable; no automatic v1 fallback or reinvocation.
    private val shared = if (request.action == LocalRpcAuthenticationAction.CURRENT)
        authenticationCurrentProcedure else authenticationExchangeProcedure
    val procedure = RpcProcedure(
        name = shared.name, version = shared.version,
        request = object : KSerializer<LocalRpcAuthenticationRequest> by shared.request {
            override fun serialize(encoder: Encoder, value: LocalRpcAuthenticationRequest) {
                check(value === request) { "Authentication request ownership differs" }
                try { shared.request.serialize(encoder, value) } finally { value.destroy() }
            }
        },
        response = object : KSerializer<LocalRpcAuthenticationResponse> by shared.response {
            override fun deserialize(decoder: Decoder): LocalRpcAuthenticationResponse {
                val response = shared.response.deserialize(decoder)
                if (!response.matchesAction(request.action)) {
                    response.destroy()
                    throw SerializationException("Authentication response action differs")
                }
                if (!decoded.compareAndSet(DecodedOwnership.Open, DecodedOwnership.Held(response))) {
                    response.destroy()
                    throw SerializationException("Authentication response ownership differs")
                }
                return response
            }
        },
        applicationError = shared.applicationError, retrySafety = shared.retrySafety,
        requestLimitBytes = shared.requestLimitBytes, responseLimitBytes = shared.responseLimitBytes,
        errorLimitBytes = shared.errorLimitBytes,
    )

    fun transfer(response: LocalRpcAuthenticationResponse): LocalRpcAuthenticationResponse {
        val held = decoded.value
        check(held is DecodedOwnership.Held && held.response === response &&
            decoded.compareAndSet(held, DecodedOwnership.Closed)) { "Authentication response ownership differs" }
        return response
    }

    fun destroy() {
        try {
            // One-way state has at most two competing transitions: Open -> Held -> Closed.
            repeat(2) {
                val owned = decoded.value
                if (owned === DecodedOwnership.Closed) return
                if (decoded.compareAndSet(owned, DecodedOwnership.Closed)) {
                    (owned as? DecodedOwnership.Held)?.response?.destroy()
                    return
                }
            }
            check(decoded.value === DecodedOwnership.Closed) { "Authentication response ownership differs" }
        } finally {
            request.destroy()
        }
    }
}
