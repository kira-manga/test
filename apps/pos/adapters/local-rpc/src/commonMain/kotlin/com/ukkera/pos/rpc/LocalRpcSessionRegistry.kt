package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterRpcPeerRegistration
import com.ukkera.pos.database.LocalMasterRpcRegisteredPeer
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcApplicationSession
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcPhysicalSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One-shot handler-verified projection cut for LAN_BUSINESS Success fast-path (#901). */
internal class VerifiedChangesCut(
    val procedure: String,
    val resource: String,
    val projection: PayloadDigest,
    val historyGeneration: Long,
    val observedAt: LocalAuthenticationObservation?,
)

/** One-shot handler-verified lookup disclosure cut for LAN_BUSINESS Success fast-path. */
internal class VerifiedBusinessSuccess(
    val procedure: String,
    val resource: String,
    val historyGeneration: Long,
    val observedAt: LocalAuthenticationObservation?,
)

/** One-shot authorized snapshot batch prefetched in authenticateChangesOwned so the immediately
 * following LAN_BUSINESS changesReply handler skips running an identical second Room query
 * whenever historyGeneration is unchanged and the session remains live. */
internal class PrefetchedChangesBatch(
    val procedure: String,
    val resource: String,
    val projection: PayloadDigest,
    val historyGeneration: Long,
    val observedAt: LocalAuthenticationObservation?,
    val snapshots: List<LocalMasterChangesReplyV1.Snapshot>,
)

/** Bounded lock-free-friendly per-resource one-shot slot map so concurrent RPCs sharing a
 * [LocalRpcSessionEntry] (e.g., TAB_READ + BACKGROUND_POLL) never clobber each other's cuts. */
internal class BoundedResourceSlotMap<V>(private val maxEntries: Int = 16) {
    private val map = LinkedHashMap<String, V>(maxEntries)
    private val mutex = Mutex()

    suspend fun put(resource: String, value: V) {
        mutex.withLock {
            if (map.size >= maxEntries && resource !in map) {
                val oldest = map.entries.iterator()
                if (oldest.hasNext()) { oldest.next(); oldest.remove() }
            }
            map[resource] = value
        }
    }

    suspend fun get(resource: String): V? = mutex.withLock { map[resource] }

    suspend fun remove(resource: String): V? = mutex.withLock { map.remove(resource) }
}

/** Active session entry owned by [LocalRpcSessionRegistry]. */
internal class LocalRpcSessionEntry(
    val physical: RpcPhysicalSession,
    val sessionId: DomainId,
    val peer: LocalMasterRpcRegisteredPeer,
    val binding: LocalRpcIdentityBinding,
    val scope: RpcAuthorizationScope,
    val businessBearerDigest: PayloadDigest? = null,
    /** A bounded per-request employee-creation scope; never reused as an identity entry. */
    val creation: Boolean = false,
    val changesProfile: LocalMasterRpcWorkflowProfile? = null,
    val operationProfile: LocalMasterRpcWorkflowProfile? = null,
    val physicalInteractive: Boolean = false,
) {
    val verifiedChangesCuts = BoundedResourceSlotMap<VerifiedChangesCut>(maxEntries = 16)
    val prefetchedChangesBatches = BoundedResourceSlotMap<PrefetchedChangesBatch>(maxEntries = 16)
    val verifiedBusinessSuccesses = BoundedResourceSlotMap<VerifiedBusinessSuccess>(maxEntries = 16)
    val scoped: Boolean
        get() = operationProfile != null || creation || changesProfile != null || physicalInteractive
}

/**
 * Owns the bounded session entry table, callback slot accounting, periodic expiry reaper,
 * and coordinated drain/revocation lifecycle for [LocalRpcMasterSessionIngress].
 */
internal class LocalRpcSessionRegistry(
    private val registration: LocalMasterRpcPeerRegistration,
    cleanupScope: CoroutineScope,
    private val parent: Job,
    private val maxLogins: Int,
    maxCallbacks: Int,
    private val onCleanupFailure: () -> Unit,
    private val onPeriodicReap: suspend () -> Unit,
    private val onExpiredSession: suspend (RpcApplicationSession) -> Unit,
) {
    private val gate = Mutex()
    private val entries = mutableListOf<LocalRpcSessionEntry>()
    private val maintenanceGate = Mutex()
    private val failedCleanups = mutableListOf<LocalRpcIdentityBinding>()
    private var cleanupFailure: Throwable? = null
    private val callbackGate = RpcCallbackGate(
        maxCallbacks = maxCallbacks,
        isRetired = { !parent.isActive },
        onCleanupFailure = { failure ->
            cleanupFailure = failure
            onCleanupFailure()
        },
    )

    private val cleanupJob: Job = cleanupScope.launch(start = CoroutineStart.LAZY) {
        try {
            while (isActive && !isRetired()) {
                delay(1000)
                discardExpiredEntries()
                onPeriodicReap()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            PosDiag.error(
                component = "rpc.master.session",
                event = "cleanup_job_fatal_deny",
                error = failure,
            )
            cleanupFailure = failure
            onCleanupFailure()
        }
    }

    fun startCleanup() {
        cleanupJob.start()
    }

    fun markRetired() {
        callbackGate.markRetired()
    }

    // Cleanup has its own lifetime so it survives application cancellation. Callback
    // authority does not: consult the actual retained application Job synchronously.
    fun isRetired(): Boolean = callbackGate.isLocallyRetired() || !parent.isActive

    suspend fun <T> withCallback(
        refuse: () -> T,
        cleanup: suspend () -> Unit = {},
        work: suspend () -> T,
    ): T = callbackGate.withCallback(refuse = refuse, cleanup = cleanup, work = work)

    suspend fun discardExpiredEntries() = maintenanceGate.withLock {
        val expired = gate.withLock {
            entries.filter { !it.scope.session.isActive || !it.physical.isConnected }
        }
        for (entry in expired) {
            registration.revokeApplicationSession(entry.scope.session)
            entry.binding.releaseExpiredApplicationSession()
            onExpiredSession(entry.scope.session)
            gate.withLock { entries.remove(entry) }
        }
    }

    suspend fun findFirst(
        requireActive: Boolean = false,
        predicate: (LocalRpcSessionEntry) -> Boolean,
    ): LocalRpcSessionEntry? = gate.withLock {
        if (requireActive && isRetired()) null else entries.firstOrNull(predicate)
    }

    suspend fun findLast(predicate: (LocalRpcSessionEntry) -> Boolean): LocalRpcSessionEntry? =
        gate.withLock { entries.lastOrNull(predicate) }

    suspend fun filterIfActive(
        skip: Boolean = false,
        predicate: (LocalRpcSessionEntry) -> Boolean,
    ): List<LocalRpcSessionEntry> = gate.withLock {
        if (isRetired() || skip) emptyList() else entries.filter(predicate)
    }

    suspend fun hasNone(predicate: (LocalRpcSessionEntry) -> Boolean): Boolean =
        gate.withLock { entries.none(predicate) }

    suspend fun hasCapacity(): Boolean = gate.withLock {
        !isRetired() && entries.size + failedCleanups.size < maxLogins
    }

    suspend fun publishEntry(
        peer: LocalMasterRpcRegisteredPeer,
        scope: RpcAuthorizationScope,
        duplicateCheck: ((List<LocalRpcSessionEntry>) -> Boolean)? = null,
        create: () -> LocalRpcSessionEntry,
    ): Boolean = gate.withLock {
        if (isRetired() || !peer.isCurrent() || !scope.session.isActive ||
            entries.size + failedCleanups.size >= maxLogins
        ) {
            false
        } else if (duplicateCheck != null && duplicateCheck(entries)) {
            false
        } else {
            entries.add(create())
            true
        }
    }

    suspend fun recordFailedCleanup(binding: LocalRpcIdentityBinding) {
        gate.withLock { failedCleanups.add(binding) }
    }

    suspend fun snapshotActiveSessions(): List<RpcApplicationSession> =
        gate.withLock { entries.map { it.scope.session } }

    suspend fun stopCleanupJob() {
        cleanupJob.cancelAndJoin()
    }

    suspend fun awaitCallbacksDrained() {
        // RPC closes links but does not join application callbacks. Drain our exact owned work.
        callbackGate.awaitDrained()
    }

    suspend fun retireAllBindingsAndClear(onAfterRetire: suspend () -> Unit) {
        maintenanceGate.withLock {
            val owned = gate.withLock { entries.map { it.binding } + failedCleanups }
            var firstFailure: Throwable? = null
            for (binding in owned) {
                try {
                    binding.retire()
                } catch (failure: Throwable) {
                    if (firstFailure == null) firstFailure = failure
                }
            }
            (firstFailure ?: cleanupFailure)?.let { throw it }
            gate.withLock {
                entries.clear()
                failedCleanups.clear()
            }
            onAfterRetire()
        }
    }
}
