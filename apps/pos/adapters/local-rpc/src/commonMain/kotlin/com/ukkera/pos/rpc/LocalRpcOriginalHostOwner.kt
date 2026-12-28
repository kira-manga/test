package com.ukkera.pos.rpc

import com.ukkera.pos.security.LocalMasterSdkOriginal
import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcTrustSetChanged
import com.ukkera.pos.diagnostics.PosDiag
import dev.p2pkit.rpc.RpcTrustPurpose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcLocalIdentity
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Native operational yield and same-Master trust only; no capture or custody-close API. */
internal interface LocalRpcOriginalHostSource {
    fun isCurrent(): Boolean
    suspend fun yieldOriginal(): LocalMasterSdkOriginal
    suspend fun trustStore(): RpcTrustStore
    suspend fun peerRegistration(): LocalMasterRpcPeerRegistration? = null
}

/**
 * Service-retained original Master identity reconstruction. Yield releases no native Master
 * resources. The exact official factory owns role acquisition/close; this owner only sequences
 * existing-original yield, same-Master trust and reconstruction. Explicit startup requires the
 * service-pushed peer registration and activates only this exact retained Host. Endpoint reads
 * use its actual numeric listener information; neither operation creates business authority.
 * The service must retain this resource before construction and drain it before native teardown.
 */
internal class LocalRpcOriginalHostOwner(
    applicationScope: CoroutineScope,
    private val parent: Job,
    private val source: LocalRpcOriginalHostSource,
    private val platform: () -> RpcPlatform,
    private val lan: OrganizationLan,
    private val advertise: Boolean = false,
    private val selfRegistrationHandler: LocalRpcSelfRegistrationHandler? = null,
) {
    private val gate = Mutex()
    // SDK role replacement and public observations share this gate. The native Master,
    // original SDK identity and service-pushed registration are retained for its lifetime.
    private val roleGate = Mutex()
    private val state = MutableStateFlow(LocalRpcFactoryPhase.NEW)
    val phase: StateFlow<LocalRpcFactoryPhase> = state.asStateFlow()
    private val originalData = MutableStateFlow<LocalMasterSdkOriginal?>(null)
    val original: StateFlow<LocalMasterSdkOriginal?> = originalData.asStateFlow()
    private val ownerJob = SupervisorJob()
    private val scope = CoroutineScope(applicationScope.coroutineContext.minusKey(Job) + ownerJob)
    private var acquisition: Deferred<RpcLocalIdentity>? = null
    private var starting: Deferred<Unit>? = null
    private var endpointRead: Deferred<RpcEndpoint>? = null
    private var closing: Deferred<Unit>? = null
    private var factory: LocalRpcFactoryOwner? = null
    private var factoryEntered = false
    private var retainedTrust: RpcTrustStore? = null
    private var retainedRegistration: LocalMasterRpcPeerRegistration? = null
    private var refreshing: Job? = null
    private var sessionIngress: LocalRpcMasterSessionIngress? = null
    private val retired = CompletableDeferred<Unit>()

    init {
        applicationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                retired.await()
            } finally {
                withContext(NonCancellable) {
                    try { closeOwned() }
                    catch (failure: Throwable) {
                        PosDiag.warn("rpc.host", "host_owner_close_uncertain", error = failure)
                    }
                }
            }
        }
    }

    suspend fun acquire(): RpcLocalIdentity {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            check(parent.isActive && source.isCurrent() && state.value in setOf(
                LocalRpcFactoryPhase.NEW, LocalRpcFactoryPhase.ACQUIRING, LocalRpcFactoryPhase.READY,
            )) { "Original RPC Host owner is unavailable" }
            acquisition ?: scope.async(start = CoroutineStart.LAZY) { acquireOwned() }.also {
                acquisition = it
                state.value = LocalRpcFactoryPhase.ACQUIRING
                it.start()
            }
        }
        val identity = pending.await()
        currentCoroutineContext().ensureActive()
        roleGate.withLock { gate.withLock { requireReady() } }
        return identity
    }

    /** Caller cancellation does not abandon the service-retained, single startup attempt. */
    suspend fun start() {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireAvailable()
            starting ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    acquire()
                    roleGate.withLock {
                        val retainedFactory = gate.withLock {
                            requireReady()
                            check(sessionIngress != null) { "Original Host peer registration is unavailable" }
                            checkNotNull(factory)
                        }
                        try { retainedFactory.startServingHost() }
                        catch (_: LocalMasterRpcTrustSetChanged) { replaceRunningHost() }
                        gate.withLock {
                            requireReady()
                            if (refreshing == null) refreshing = scope.launch(start = CoroutineStart.LAZY) {
                                refreshOwnedTrust()
                            }.also { it.start() }
                        }
                    }
                } catch (failure: Throwable) {
                    withContext(NonCancellable) { retireFailedOperation() }
                    throw failure
                }
            }.also { starting = it; it.start() }
        }
        pending.await()
        currentCoroutineContext().ensureActive()
        requireRunning()
    }

    /** Requires explicit startup; each completed read can be followed by a fresh SDK read. */
    suspend fun endpoint(): RpcEndpoint {
        currentCoroutineContext().ensureActive()
        val pending = gate.withLock {
            requireAvailable()
            val startup = checkNotNull(starting) { "Original RPC Host has not been started" }
            endpointRead?.takeUnless { it.isCompleted } ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    startup.await()
                    roleGate.withLock {
                        val retainedFactory = gate.withLock { requireReady(); checkNotNull(factory) }
                        val endpoint = retainedFactory.servingEndpoint()
                        gate.withLock { requireReady() }
                        endpoint
                    }
                } catch (failure: Throwable) {
                    withContext(NonCancellable) { retireFailedOperation() }
                    throw failure
                }
            }.also { endpointRead = it; it.start() }
        }
        val endpoint = pending.await()
        currentCoroutineContext().ensureActive()
        requireRunning()
        return endpoint
    }

    suspend fun closeOwned() {
        withContext(NonCancellable) {
            beginClose().await()
            ownerJob.cancelAndJoin()
        }
    }

    private suspend fun acquireOwned(): RpcLocalIdentity {
        try {
            gate.withLock { requireAcquiring() }
            val retainedOriginal = source.yieldOriginal()
            gate.withLock {
                requireAcquiring()
                originalData.value = retainedOriginal
            }
            // No service slot or native/Room loan is retained across SDK work. This adapter
            // is derived from the same actual Master, never supplied by a remote caller.
            val trust = source.trustStore()
            val registration = source.peerRegistration()
            gate.withLock {
                requireAcquiring()
                retainedTrust = trust
                retainedRegistration = registration
            }
            return constructRetainedHost(retainedOriginal, trust, registration)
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

    /** Called only for the first acquisition or while roleGate owns a closed prior role. */
    private suspend fun constructRetainedHost(retainedOriginal: LocalMasterSdkOriginal,
        trust: RpcTrustStore, registration: LocalMasterRpcPeerRegistration?): RpcLocalIdentity {
        val retainedFactory = gate.withLock {
            requireAcquiring()
            check(factory == null && !factoryEntered)
            factoryEntered = true // Retain even an unreturned constructor's uncertain fate.
            val ingress = registration?.let {
                LocalRpcMasterSessionIngress(
                    it,
                    scope,
                    parent,
                    ownsRegistration = false,
                    selfRegistrationHandler = selfRegistrationHandler,
                )
            }.also { sessionIngress = it }
            (if (ingress == null) LocalRpcFactoryOwner.reconstructHost(platform(), scope, retainedOriginal, lan, trust)
             else LocalRpcFactoryOwner.reconstructServingHost(platform(), scope, retainedOriginal, lan, trust, ingress, advertise,
                 { parent.isActive && source.isCurrent() && state.value == LocalRpcFactoryPhase.READY &&
                     sessionIngress === ingress }))
                .also { factory = it }
        }
        val identity = retainedFactory.acquire()
        gate.withLock { requireAcquiring(); state.value = LocalRpcFactoryPhase.READY }
        return identity
    }

    /** Synchronously reconciles the live serving Host trust table with the current Room census. */
    suspend fun syncTrustNow() {
        currentCoroutineContext().ensureActive()
        roleGate.withLock {
            val pair = gate.withLock {
                if (!parent.isActive || !source.isCurrent() || state.value != LocalRpcFactoryPhase.READY) return@withLock null
                val retainedFactory = factory ?: return@withLock null
                val original = originalData.value ?: return@withLock null
                retainedFactory to original
            } ?: return@withLock
            val (retainedFactory, original) = pair
            // Reload once directly via P2pKit RpcTrust.reloadFromStore() instead of calling
            // trust.load() twice under installationSlot contention (#882).
            val before = retainedFactory.servingTrustSnapshot()
            retainedFactory.reloadServingHostTrust()
            val loadedAfter = retainedFactory.servingTrustSnapshot()
            if (loadedAfter != before) {
                PosDiag.info(
                    component = "rpc.host",
                    event = "trust_reloaded",
                    fields = mapOf(
                        "peerCount" to loadedAfter.size.toString(),
                        "loadedCount" to loadedAfter.size.toString(),
                        "hostFpPrefix" to original.fingerprint.value.take(12),
                        "peersPrefix" to loadedAfter.joinToString(",") { it.value.take(12) },
                        "appId" to original.appId.value,
                        "sync" to "true",
                    ),
                )
            }
        }
    }

    /** Complete current native census only; no SDK pairing approval or remembered positive grant. */
    private suspend fun refreshOwnedTrust() {
        try {
            // Actual table invalidations are wake-up hints only. The complete current
            // native/protected census decides membership after every notification.
            val changes = gate.withLock { retainedTrust as? LocalRpcTrustStore } ?: return
            val wakeups = Channel<Unit>(Channel.CONFLATED)
            val collector = scope.launch {
                try {
                    changes.hostClientInvalidations.collect {
                        wakeups.trySend(Unit)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn(
                        component = "rpc.host",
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
                    // Periodic liveness check prevents a zombie RpcHost listener from staying open
                    // if the underlying Master retires or enters an unoperational state (#882).
                    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
                    val received = select {
                        wakeups.onReceiveCatching { it }
                        onTimeout(2_000L) { null }
                    }
                    if (received == null) {
                        val (stillReadyPhase, stillOperational) = gate.withLock {
                            val phaseReady = state.value == LocalRpcFactoryPhase.READY
                            val op = parent.isActive && source.isCurrent() &&
                                phaseReady &&
                                factory?.phase?.value == LocalRpcFactoryPhase.READY
                            phaseReady to op
                        }
                        if (!stillReadyPhase) break
                        if (!stillOperational) {
                            PosDiag.warn(
                                component = "rpc.host",
                                event = "host_source_no_longer_current_closing",
                            )
                            throw IllegalStateException("Original RPC Host source is no longer current")
                        }
                        continue
                    }
                    if (received.isClosed) {
                        received.exceptionOrNull()?.let { throw it }
                        break
                    }
                    var attempt = 0
                    while (true) {
                        val reloaded = try {
                            roleGate.withLock {
                                val (retainedFactory, original) = gate.withLock {
                                    requireReady()
                                    checkNotNull(factory) to checkNotNull(originalData.value)
                                }
                                val before = retainedFactory.servingTrustSnapshot()
                                retainedFactory.reloadServingHostTrust()
                                val loadedAfter = retainedFactory.servingTrustSnapshot()
                                if (loadedAfter != before) {
                                    PosDiag.info(
                                        component = "rpc.host",
                                        event = "trust_reloaded",
                                        fields = mapOf(
                                            "peerCount" to loadedAfter.size.toString(),
                                            "loadedCount" to loadedAfter.size.toString(),
                                            "hostFpPrefix" to original.fingerprint.value.take(12),
                                            "peersPrefix" to loadedAfter.joinToString(",") { it.value.take(12) },
                                            "appId" to original.appId.value,
                                        ),
                                    )
                                }
                            }
                            true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            val stillReady = gate.withLock {
                                parent.isActive && source.isCurrent() &&
                                    state.value == LocalRpcFactoryPhase.READY &&
                                    factory?.phase?.value == LocalRpcFactoryPhase.READY
                            }
                            if (!stillReady) throw failure
                            attempt++
                            val backoffMs = trustRefreshBackoffMillis(attempt)
                            PosDiag.warn(
                                component = "rpc.host",
                                event = "trust_refresh_transient_error",
                                fields = mapOf(
                                    "attempt" to attempt.toString(),
                                    "nextDelayMs" to backoffMs.toString(),
                                ),
                                error = failure,
                            )
                            false
                        }
                        if (reloaded) break
                        // Bounded convergence backoff (immediate burst retries, then 5s -> 15s -> 30s)
                        // so revoked peers cannot remain trusted indefinitely after transient errors.
                        // Wakes immediately on a newer invalidation or host close cancellation.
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
                component = "rpc.host",
                event = "trust_refresh_fatal_retire",
                error = failure,
            )
            withContext(NonCancellable) { retireFailedOperation() }
        }
    }

    private fun trustRefreshBackoffMillis(attempt: Int): Long = when {
        attempt < MAXIMUM_TRUST_REFRESH_BURST_RETRIES -> 500L * attempt
        attempt == MAXIMUM_TRUST_REFRESH_BURST_RETRIES -> 5_000L
        attempt == MAXIMUM_TRUST_REFRESH_BURST_RETRIES + 1 -> 15_000L
        else -> 30_000L
    }

    /** Startup-only recovery, before a first listener has been published. Running
     * trust changes use the same Host's supported complete-store reload above.
     * roleGate stays held until the replacement listener is running or ownership is retired.
     * Only a fully verified changed census permits another bounded reconstruction attempt.
     * Every preceding SDK role must report CLOSED before the same original can be reused. */
    private suspend fun replaceRunningHost() {
        repeat(MAXIMUM_TRUST_RECONSTRUCTIONS) { attempt ->
            val previous = gate.withLock {
                requireAvailable()
                val owned = checkNotNull(factory)
                state.value = LocalRpcFactoryPhase.ACQUIRING
                sessionIngress?.deny()
                owned
            }
            previous.close()
            gate.withLock {
                requireAcquiring()
                check(previous.phase.value == LocalRpcFactoryPhase.CLOSED && factory === previous)
                factory = null
                factoryEntered = false
                sessionIngress = null // Only confirmed SDK/native/callback cleanup permits replacement.
            }
            val (original, trust, registration) = gate.withLock {
                requireAcquiring()
                Triple(checkNotNull(originalData.value), checkNotNull(retainedTrust), checkNotNull(retainedRegistration))
            }
            constructRetainedHost(original, trust, registration)
            val replacement = gate.withLock { requireReady(); checkNotNull(factory) }
            try {
                replacement.startServingHost()
                gate.withLock { requireReady() }
                return
            } catch (changed: LocalMasterRpcTrustSetChanged) {
                if (attempt == MAXIMUM_TRUST_RECONSTRUCTIONS - 1) throw changed
            }
        }
    }

    private fun requireAcquiring() {
        check(parent.isActive && source.isCurrent() && state.value == LocalRpcFactoryPhase.ACQUIRING) {
            "Original RPC Host owner is retired"
        }
    }

    private fun requireAvailable() {
        check(parent.isActive && source.isCurrent() && state.value in setOf(
            LocalRpcFactoryPhase.NEW, LocalRpcFactoryPhase.ACQUIRING, LocalRpcFactoryPhase.READY,
        )) { "Original RPC Host owner is unavailable" }
    }

    private fun requireReady() {
        check(parent.isActive && source.isCurrent() && state.value == LocalRpcFactoryPhase.READY &&
            factory?.phase?.value == LocalRpcFactoryPhase.READY) { "Original RPC Host owner is retired" }
    }

    private suspend fun requireRunning() = roleGate.withLock {
        val retainedFactory = gate.withLock { requireReady(); checkNotNull(factory) }
        try {
            retainedFactory.assertServingHostRunning()
        } catch (failure: Throwable) {
            // A cancelled observer leaves valid owned startup intact. A known SDK loss
            // already retires the factory; retain/drain this original wrapper as well.
            if (retainedFactory.phase.value != LocalRpcFactoryPhase.READY) {
                withContext(NonCancellable) { retireFailedOperation() }
            }
            throw failure
        }
        gate.withLock { requireReady() }
    }

    private suspend fun retireFailedOperation() {
        gate.withLock {
            if (state.value != LocalRpcFactoryPhase.CLOSING && state.value != LocalRpcFactoryPhase.CLOSED) {
                state.value = LocalRpcFactoryPhase.UNCERTAIN
            }
        }
        beginClose()
    }

    private suspend fun beginClose(): Deferred<Unit> = gate.withLock {
        closing ?: scope.async<Unit>(start = CoroutineStart.LAZY) {
            gate.withLock { acquisition }?.join()
            val operations = gate.withLock { listOfNotNull<Job>(starting, endpointRead) }
            operations.forEach { it.join() }
            gate.withLock { refreshing }?.cancelAndJoin()
            try {
                // Whole-owner shutdown is the only path that retires the service-pushed
                // registration. A role refresh revokes/drains its exact sessions only.
                gate.withLock { retainedRegistration }?.awaitSessionRevocation()
                gate.withLock { sessionIngress }?.closeOwned()
                val retainedFactory = gate.withLock {
                    check(factory != null || !factoryEntered) { "Original RPC Host composition cleanup is uncertain" }
                    factory
                }
                retainedFactory?.close()
                gate.withLock {
                    factory = null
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
            sessionIngress?.deny()
            retainedRegistration?.retireAll()
            it.start()
        }
    }

    companion object {
        private const val MAXIMUM_TRUST_RECONSTRUCTIONS = 4
        private const val MAXIMUM_TRUST_REFRESH_BURST_RETRIES = 3
        fun retentionLifetime(applicationScope: CoroutineScope): Job =
            requireNotNull(applicationScope.coroutineContext[Job]) { "A retained application lifetime is required" }
                .also { require(it.isActive) { "The application lifetime is inactive" } }
    }
}
