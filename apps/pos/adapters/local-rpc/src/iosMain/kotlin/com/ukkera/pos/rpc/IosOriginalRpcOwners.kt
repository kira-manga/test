package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcTrust
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.FeatureState
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcClient
import dev.p2pkit.rpc.RpcConnectionState
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcHost
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPhysicalSession
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcReply
import dev.p2pkit.rpc.RpcSelectedHost
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.rpc.ios
import dev.p2pkit.transport.lan.OrganizationLan
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSBundle

/**
 * Inspects the active iOS app bundle Info.plist for the required P2pKit AuthenticatedV2 LAN
 * declarations (`NSLocalNetworkUsageDescription` and `NSBonjourServices` containing `_p2pkit2._tcp`)
 * (#436).
 */
public object IosLanPackagingCheck {
    public const val REQUIRED_BONJOUR_SERVICE: String = "_p2pkit2._tcp"

    public data class Snapshot(
        public val localNetworkUsageDescription: String?,
        public val bonjourServices: List<String>,
    ) {
        public val hasLocalNetworkUsageDescription: Boolean get() = !localNetworkUsageDescription.isNullOrBlank()
        public val hasRequiredBonjourService: Boolean get() = REQUIRED_BONJOUR_SERVICE in bonjourServices
        public val isComplete: Boolean get() = hasLocalNetworkUsageDescription && hasRequiredBonjourService
    }

    public fun observeMainBundle(): Snapshot {
        val bundle = NSBundle.mainBundle
        val usage = bundle.objectForInfoDictionaryKey("NSLocalNetworkUsageDescription") as? String
        val services = (bundle.objectForInfoDictionaryKey("NSBonjourServices") as? List<*>)
            ?.filterIsInstance<String>()
            .orEmpty()
        return Snapshot(usage, services)
    }
}

private class PinnedIosRpcTrustStore(
    private val expectedAppId: AppId,
    private val allowedPurposes: Set<RpcTrustPurpose>,
    private val fingerprintsProvider: () -> Set<PeerFingerprint>,
) : RpcTrustStore {
    override suspend fun load(appId: AppId, purpose: RpcTrustPurpose): Set<PeerFingerprint> {
        require(appId == expectedAppId) { "iOS RPC trust AppId mismatch" }
        require(purpose in allowedPurposes) { "Unsupported iOS RPC trust purpose: $purpose" }
        return fingerprintsProvider()
    }

    override suspend fun replace(appId: AppId, purpose: RpcTrustPurpose, fingerprints: Set<PeerFingerprint>) {
        require(appId == expectedAppId && purpose in allowedPurposes) { "Refusing iOS RPC trust mutation" }
        require(fingerprints == fingerprintsProvider()) { "iOS RPC trust pin set is immutable from transport" }
    }
}

/**
 * Genuine iOS LAN Host owner backed by official P2pKit `RpcPlatform.ios()` and `OrganizationLan`
 * (E3-032 / #436). Hosting on iOS is foreground-first; close drains and confirms teardown before
 * returning.
 */
public class IosOriginalRpcHostOwner(
    private val scope: CoroutineScope,
    public val appId: AppId,
    public val deviceName: String,
    public val lan: OrganizationLan,
    private val trustedClientsProvider: () -> Set<PeerFingerprint>,
    public val advertise: Boolean = true,
    private val selfRegistrationHandler: LocalRpcSelfRegistrationHandler? = null,
    private val deviceIdForFingerprint: ((PeerFingerprint) -> DomainId?)? = null,
    private val peerRegistration: LocalMasterRpcPeerRegistration? = null,
    private val rpcTrust: LocalMasterRpcTrust? = null,
) {
    private class IosRegScopeEntry(
        val physical: RpcPhysicalSession,
        val procedureName: String,
        val scope: RpcAuthorizationScope,
        val deviceId: DomainId,
        var handled: Boolean = false,
        var handledAt: TimeMark? = null,
    )

    private fun IosRegScopeEntry.isReclaimable(): Boolean =
        !scope.session.isActive ||
            !physical.isConnected ||
            (handled && handledAt?.elapsedNow()?.let { it >= HANDLED_REPLY_GRACE } == true)

    private val gate = Mutex()
    private val trustReloadLock = Mutex()
    private val regScopeLock = Mutex()
    private val activeRegScopes = mutableMapOf<RpcApplicationSession, IosRegScopeEntry>()
    private val submitCustody = LocalRpcBusinessRequestCustody(isRetired = { closed })
    private val hostJob = SupervisorJob()
    private val hostScope = CoroutineScope(scope.coroutineContext.minusKey(Job) + hostJob)
    private var sessionIngress: LocalRpcMasterSessionIngress? = null
    private var trustRefreshJob: Job? = null
    private var closing: CompletableDeferred<Unit>? = null
    private var host: RpcHost? = null
    private var started = false
    @kotlin.concurrent.Volatile
    private var closed = false

    public suspend fun acquireIdentity(): RpcLocalIdentity = gate.withLock {
        check(!closed) { "iOS RPC Host owner is closed" }
        ensureHostLocked().localIdentity
    }

    public suspend fun start(): RpcEndpoint = gate.withLock {
        check(!closed) { "iOS RPC Host owner is closed" }
        val active = ensureHostLocked()
        if (!started) {
            active.start()
            started = true
            startTrustRefreshLocked(active)
        }
        active.endpoint()
    }

    private fun startTrustRefreshLocked(activeHost: RpcHost) {
        val trust = rpcTrust ?: return
        if (trustRefreshJob != null) return
        trustRefreshJob = hostScope.launch {
            try {
                val wakeups = Channel<Unit>(Channel.CONFLATED)
                val collector = hostScope.launch {
                    try {
                        trust.hostClientInvalidations.collect {
                            wakeups.trySend(Unit)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn(
                            component = "ios.rpc.host",
                            event = "trust_invalidation_collector_error",
                            error = failure,
                        )
                        wakeups.close(failure)
                    } finally {
                        wakeups.close()
                    }
                }
                try {
                    while (true) {
                        val received = wakeups.receiveCatching()
                        if (received.isClosed) {
                            received.exceptionOrNull()?.let { throw it }
                            break
                        }
                        if (closed) break
                        var attempt = 0
                        while (!closed) {
                            val reloaded = try {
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
                                        component = "ios.rpc.host",
                                        event = "trust_reloaded",
                                    )
                                }
                                true
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Throwable) {
                                attempt++
                                val backoffMs = trustRefreshBackoffMillis(attempt)
                                PosDiag.warn(
                                    component = "ios.rpc.host",
                                    event = "trust_refresh_retry",
                                    fields = mapOf(
                                        "attempt" to attempt.toString(),
                                        "nextDelayMs" to backoffMs.toString(),
                                    ),
                                    error = failure,
                                )
                                false
                            }
                            if (reloaded || closed) break
                            // Bounded exponential convergence backoff (immediate burst retries, then
                            // 5s -> 15s -> 30s) so revoked peers cannot remain trusted indefinitely.
                            // Wakes immediately on newer invalidation or host close cancellation.
                            val backoffMs = trustRefreshBackoffMillis(attempt)
                            val wakeupResult = withTimeoutOrNull(backoffMs) {
                                wakeups.receiveCatching()
                            }
                            if (wakeupResult != null) {
                                if (wakeupResult.isClosed) {
                                    wakeupResult.exceptionOrNull()?.let { throw it }
                                    break
                                } else {
                                    attempt = 0
                                }
                            }
                        }
                    }
                } finally {
                    withContext(NonCancellable) {
                        collector.cancelAndJoin()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.error(
                    component = "ios.rpc.host",
                    event = "trust_refresh_fatal_retire",
                    error = failure,
                )
                runCatching { close() }
            }
        }
    }

    private fun trustRefreshBackoffMillis(attempt: Int): Long = when {
        attempt < 3 -> 300L * attempt
        attempt == 3 -> 5_000L
        attempt == 4 -> 15_000L
        else -> 30_000L
    }

    public suspend fun endpoint(): RpcEndpoint = gate.withLock {
        check(!closed && started) { "iOS RPC Host is not started" }
        checkNotNull(host).endpoint()
    }

    public suspend fun reloadTrust() {
        trustReloadLock.withLock {
            val active = gate.withLock {
                if (closed || !started) null else host
            } ?: return
            active.reloadTrustFromStore()
        }
    }

    public suspend fun close() {
        val callerJob = currentCoroutineContext()[Job]
        withContext(NonCancellable) {
            val existingClose: CompletableDeferred<Unit>?
            val ownedClose: CompletableDeferred<Unit>?
            val refreshToJoin: Job?
            val ingressToClose: LocalRpcMasterSessionIngress?
            val hostToClose: RpcHost?
            gate.withLock {
                val inFlight = closing
                if (inFlight != null) {
                    existingClose = inFlight
                    ownedClose = null
                    refreshToJoin = null
                    ingressToClose = null
                    hostToClose = null
                } else {
                    val deferred = CompletableDeferred<Unit>()
                    closing = deferred
                    closed = true
                    sessionIngress?.deny()
                    submitCustody.deny()
                    existingClose = null
                    ownedClose = deferred
                    refreshToJoin = trustRefreshJob
                    trustRefreshJob = null
                    ingressToClose = sessionIngress
                    sessionIngress = null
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
            try {
                if (refreshToJoin != null && refreshToJoin !== callerJob) {
                    refreshToJoin.cancelAndJoin()
                }
                regScopeLock.withLock { activeRegScopes.clear() }
                try {
                    ingressToClose?.closeOwned()
                } finally {
                    try {
                        hostToClose?.close()
                    } finally {
                        if (callerJob != null && (refreshToJoin === callerJob || hostJob.children.any { it === callerJob })) {
                            hostJob.cancel()
                        } else {
                            hostJob.cancelAndJoin()
                        }
                        submitCustody.destroyAfterDrain()
                    }
                }
                deferred.complete(Unit)
            } catch (failure: Throwable) {
                deferred.completeExceptionally(failure)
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
            )
            sessionIngress = ingress
            return RpcHost.create(RpcPlatform.ios(), hostScope) {
                this.appId = this@IosOriginalRpcHostOwner.appId
                this.deviceName = this@IosOriginalRpcHostOwner.deviceName
                this.lan = this@IosOriginalRpcHostOwner.lan
                this.trustStore = trustStore
                this.logger = LocalRpcPosDiagP2pLogger
                this.advertise = this@IosOriginalRpcHostOwner.advertise
                this.allowNearbyPairing = false
                ingress.install(this)
            }.also { host = it }
        }
        val trust = PinnedIosRpcTrustStore(
            expectedAppId = appId,
            allowedPurposes = setOf(RpcTrustPurpose.HostClients),
            fingerprintsProvider = trustedClientsProvider,
        )
        return RpcHost.create(RpcPlatform.ios(), hostScope) {
            this.appId = this@IosOriginalRpcHostOwner.appId
            this.deviceName = this@IosOriginalRpcHostOwner.deviceName
            this.lan = this@IosOriginalRpcHostOwner.lan
            this.trustStore = trust
            this.logger = LocalRpcPosDiagP2pLogger
            this.advertise = this@IosOriginalRpcHostOwner.advertise
            this.allowNearbyPairing = false
            val regHandler = this@IosOriginalRpcHostOwner.selfRegistrationHandler
            if (regHandler != null) {
                fun resolveTrustedDevice(fingerprint: PeerFingerprint?): DomainId? {
                    if (closed || fingerprint == null || fingerprint !in trustedClientsProvider()) return null
                    // Fail closed: never synthesize a random deviceId when admission mapping is absent.
                    return deviceIdForFingerprint?.invoke(fingerprint)
                }

                suspend fun admitScope(
                    procedureName: String,
                    callKey: String,
                    fingerprint: PeerFingerprint?,
                    peerMatches: Boolean,
                    physical: RpcPhysicalSession,
                ): RpcAuthorizationScope? {
                    if (closed || !peerMatches) return null
                    val fp = fingerprint ?: return null
                    val devId = resolveTrustedDevice(fp) ?: return null
                    val session = RpcApplicationSession(
                        fp,
                        "ios-reg",
                        "$callKey:${DomainId.random().value}",
                        30.seconds,
                    )
                    val scope = RpcAuthorizationScope(session, "pos.registration")
                    val published = regScopeLock.withLock {
                        activeRegScopes.entries.removeAll { it.value.isReclaimable() }
                        if (closed || activeRegScopes.size >= 64) {
                            false
                        } else {
                            activeRegScopes[session] = IosRegScopeEntry(physical, procedureName, scope, devId)
                            true
                        }
                    }
                    return if (published) scope else null
                }

                suspend fun authorizeScope(
                    expectedProcedure: String,
                    ctx: dev.p2pkit.rpc.RpcAuthorizationContext,
                ): Boolean {
                    if (closed ||
                        ctx.procedureName != expectedProcedure ||
                        ctx.procedureVersion != 1 ||
                        ctx.scope.resource != "pos.registration"
                    ) {
                        regScopeLock.withLock { activeRegScopes.remove(ctx.scope.session) }
                        return false
                    }
                    val entry = regScopeLock.withLock { activeRegScopes[ctx.scope.session] } ?: return false
                    val valid = entry.procedureName == expectedProcedure &&
                        ctx.scope === entry.scope &&
                        ctx.originalPhysicalSession === entry.physical &&
                        ctx.physicalSession === entry.physical &&
                        ctx.peer == entry.physical.peer &&
                        entry.physical.isConnected &&
                        entry.scope.session.isActive
                    if (!valid) regScopeLock.withLock { activeRegScopes.remove(ctx.scope.session) }
                    return valid
                }

                suspend fun claimHandlerEntry(
                    expectedProcedure: String,
                    ctx: dev.p2pkit.rpc.RpcCallContext,
                ): IosRegScopeEntry? {
                    if (closed) return null
                    val session = ctx.authorizationScope?.session ?: return null
                    val entry = regScopeLock.withLock {
                        val found = activeRegScopes[session] ?: return@withLock null
                        if (found.handled) return@withLock null
                        found.handled = true
                        found
                    } ?: return null
                    val valid = entry.procedureName == expectedProcedure &&
                        ctx.authorizationScope === entry.scope &&
                        ctx.physicalSession === entry.physical &&
                        ctx.peer == entry.physical.peer &&
                        entry.physical.isConnected &&
                        entry.scope.session.isActive
                    if (!valid) {
                        regScopeLock.withLock { activeRegScopes.remove(session) }
                        return null
                    }
                    return entry
                }

                suspend fun markHandlerCompleted(entry: IosRegScopeEntry) {
                    withContext(NonCancellable) {
                        regScopeLock.withLock {
                            entry.handledAt = TimeSource.Monotonic.markNow()
                        }
                    }
                }

                registerScopedWithPhysicalSession(
                    selfRegistrationBranchInfoProcedure,
                    authenticate = { ctx, req ->
                        if (!req.validateShape()) null
                        else admitScope(
                            selfRegistrationBranchInfoProcedure.name,
                            "branch",
                            ctx.peer.fingerprint,
                            ctx.peer == ctx.physicalSession.peer,
                            ctx.physicalSession,
                        )
                    },
                    authorize = { ctx -> authorizeScope(selfRegistrationBranchInfoProcedure.name, ctx) },
                    handler = { ctx, req ->
                        val entry = claimHandlerEntry(selfRegistrationBranchInfoProcedure.name, ctx)
                            ?: return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                        try {
                            if (!req.validateShape()) return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
                            val info = regHandler.branchInfo(entry.deviceId)
                                ?: return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                            RpcReply.Success(info)
                        } finally {
                            markHandlerCompleted(entry)
                        }
                    },
                )
                registerScopedWithPhysicalSession(
                    selfRegistrationSubmitProcedureWithCustody(submitCustody),
                    authenticate = { ctx, req ->
                        if (!req.claimForCallback()) return@registerScopedWithPhysicalSession null
                        try {
                            if (!req.validateShape()) null
                            else admitScope(
                                selfRegistrationSubmitProcedure.name,
                                "submit:${req.requestId}",
                                ctx.peer.fingerprint,
                                ctx.peer == ctx.physicalSession.peer,
                                ctx.physicalSession,
                            )
                        } finally {
                            req.destroy()
                            withContext(NonCancellable) {
                                req.awaitCleanup()
                                submitCustody.reap()
                            }
                        }
                    },
                    authorize = { ctx -> authorizeScope(selfRegistrationSubmitProcedure.name, ctx) },
                    handler = { ctx, req ->
                        if (!req.claimForCallback()) {
                            req.destroy()
                            return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                        }
                        var pwCopy: CharArray? = null
                        var claimedEntry: IosRegScopeEntry? = null
                        try {
                            val entry = claimHandlerEntry(selfRegistrationSubmitProcedure.name, ctx)
                                ?: return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                            claimedEntry = entry
                            if (!req.validateShape()) return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
                            pwCopy = req.copyPassword()
                                ?: return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
                            val handed = pwCopy
                            pwCopy = null
                            val res = regHandler.submitRegistration(
                                sourceDeviceId = entry.deviceId,
                                requestId = DomainId(req.requestId),
                                displayName = req.displayName,
                                login = req.login,
                                passwordCopy = handed,
                                requestedRole = req.requestedRole,
                                requestedActions = req.requestedActions,
                                sourceDeviceName = req.sourceDeviceName,
                            ) ?: return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                            RpcReply.Success(res)
                        } finally {
                            pwCopy?.fill('\u0000')
                            req.destroy()
                            withContext(NonCancellable) {
                                claimedEntry?.let { markHandlerCompleted(it) }
                                req.awaitCleanup()
                                submitCustody.reap()
                            }
                        }
                    },
                )
                registerScopedWithPhysicalSession(
                    selfRegistrationStatusProcedure,
                    authenticate = { ctx, req ->
                        if (!req.validateShape()) null
                        else admitScope(
                            selfRegistrationStatusProcedure.name,
                            "status:${req.requestId}",
                            ctx.peer.fingerprint,
                            ctx.peer == ctx.physicalSession.peer,
                            ctx.physicalSession,
                        )
                    },
                    authorize = { ctx -> authorizeScope(selfRegistrationStatusProcedure.name, ctx) },
                    handler = { ctx, req ->
                        val entry = claimHandlerEntry(selfRegistrationStatusProcedure.name, ctx)
                            ?: return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.UNAVAILABLE)
                        try {
                            if (!req.validateShape()) return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.INVALID_INPUT)
                            val res = regHandler.queryRegistrationStatus(entry.deviceId, DomainId(req.requestId))
                                ?: return@registerScopedWithPhysicalSession RpcReply.ApplicationError(LocalRpcSelfRegistrationError.NOT_FOUND)
                            RpcReply.Success(res)
                        } finally {
                            markHandlerCompleted(entry)
                        }
                    },
                )
            }
        }.also { host = it }
    }

    override fun toString(): String = "IosOriginalRpcHostOwner([REDACTED])"

    private companion object {
        private val HANDLED_REPLY_GRACE = 2.seconds
    }
}

/**
 * Genuine iOS LAN Client owner backed by official P2pKit `RpcPlatform.ios()` and pinned strictly
 * to the approved Master's [PeerFingerprint] (E3-033 / #436).
 */
public class IosOriginalRpcClientOwner(
    private val scope: CoroutineScope,
    public val appId: AppId,
    public val deviceName: String,
    public val lan: OrganizationLan,
    public val approvedMasterFingerprint: PeerFingerprint,
) {
    private val gate = Mutex()
    private val clientJob = SupervisorJob(scope.coroutineContext[Job])
    private val clientScope = CoroutineScope(scope.coroutineContext.minusKey(Job) + clientJob)
    private var client: RpcClient? = null
    @kotlin.concurrent.Volatile
    private var closed = false

    public fun transportConnectedNow(): Boolean = !closed && client?.state?.value == RpcConnectionState.Ready

    public suspend fun acquireIdentity(): RpcLocalIdentity = gate.withLock {
        check(!closed) { "iOS RPC Client owner is closed" }
        ensureClientLocked().localIdentity
    }

    public suspend fun startDiscovery(): Unit = gate.withLock {
        check(!closed) { "iOS RPC Client owner is closed" }
        val active = ensureClientLocked()
        active.startDiscovery()
        check(active.discoveryState.value == FeatureState.Active) {
            "iOS RPC Client discovery is unavailable"
        }
    }

    public suspend fun connect(endpoint: RpcEndpoint) {
        val active = gate.withLock {
            check(!closed) { "iOS RPC Client owner is closed" }
            require(lan.allows(endpoint.address)) { "Host endpoint is outside approved private LAN" }
            ensureClientLocked().also {
                it.connect(RpcSelectedHost(approvedMasterFingerprint, endpoint))
            }
        }
        if (active.state.value == RpcConnectionState.Connecting ||
            active.state.value == RpcConnectionState.Negotiating
        ) {
            withTimeoutOrNull(10_000L) {
                active.state.first {
                    closed || (it != RpcConnectionState.Connecting && it != RpcConnectionState.Negotiating)
                }
            }
        }
        check(!closed) { "iOS RPC Client owner is closed" }
        check(active.state.value == RpcConnectionState.Ready) {
            "iOS RPC Client connection did not reach Ready state (state=${active.state.value}, diag=${active.diagnostics.value.lastTransportFailureCode.name})"
        }
    }

    public suspend fun close(): Unit = withContext(NonCancellable) {
        gate.withLock {
            if (closed) return@withLock
            closed = true
            val existing = client
            client = null
            try {
                existing?.close()
            } finally {
                clientJob.cancelAndJoin()
            }
        }
    }

    private suspend fun ensureClientLocked(): RpcClient {
        client?.let { return it }
        val pins = setOf(approvedMasterFingerprint)
        val trust = PinnedIosRpcTrustStore(
            expectedAppId = appId,
            allowedPurposes = setOf(RpcTrustPurpose.SelectedHosts, RpcTrustPurpose.SelectedHostPreference),
            fingerprintsProvider = { pins },
        )
        return RpcClient.create(RpcPlatform.ios(), clientScope) {
            this.appId = this@IosOriginalRpcClientOwner.appId
            this.deviceName = this@IosOriginalRpcClientOwner.deviceName
            this.lan = this@IosOriginalRpcClientOwner.lan
            this.trustStore = trust
            this.logger = LocalRpcPosDiagP2pLogger
            this.transportReconnect = false
        }.also { client = it }
    }

    override fun toString(): String = "IosOriginalRpcClientOwner([REDACTED])"
}
