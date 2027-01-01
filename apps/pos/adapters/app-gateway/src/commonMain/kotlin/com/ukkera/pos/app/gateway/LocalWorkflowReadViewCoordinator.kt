package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.LocalWorkflowReadUpdate
import com.ukkera.pos.app.rootReadSelection
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalConfigurationQueryV1
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesBatchClient
import com.ukkera.pos.database.LocalMasterChangesBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesClient
import com.ukkera.pos.database.LocalMasterChangesFailureV1
import com.ukkera.pos.database.LocalMasterChangesPullBatchClient
import com.ukkera.pos.database.LocalMasterChangesPullBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesPullItemV1
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterLanBusinessRpcKeysV1
import com.ukkera.pos.database.LocalMasterProjectionCacheV1
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Maps an imperative UI read using ONE Master batch observation. Discovery results are never
 * published; response-dependent selectors trigger a fresh whole batch and a complete remap.
 * This layer has no mutation/ACK API and cannot replay financial work during recovery.
 */
internal class LocalWorkflowReadViewCoordinator(
    private val client: LocalMasterChangesClient,
    private val store: LocalClientReadViewStore,
    private val profile: LocalMasterRpcWorkflowProfile,
    private val allowMasterLocalOnlyFallback: Boolean = false,
) {
    private data class SelectorCacheBinding(
        val connectionId: DomainId,
        val scope: com.ukkera.pos.security.BranchScope,
        val actorId: DomainId,
        val deviceId: DomainId,
        val policyRevision: Revision,
    )
    private val lifetimeId = DomainId.random()
    private var retainedQuery: LocalWorkflowQuery? = null
    private var selectorCacheBinding: SelectorCacheBinding? = null
    private var lastSelectorSessionGeneration: Long = 0L
    /** Per-session selector template map (ReadRequest keys only, never private data/cursors),
     * bound to exact (connectionId, scope, actorId, deviceId, policyRevision) with monotonic
     * session generation. Survives empty-selection tabs, denied tabs, and same-policy proactive
     * token rotation so revisiting tabs avoids redundant K-selector discovery bursts (#901, LT-05). */
    private val knownSelectorsByQuery = LinkedHashMap<LocalWorkflowQuery, List<ReadRequest>>(16)

    suspend fun read(access: GatewayAccess, query: LocalWorkflowQuery,
        render: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage): LocalWorkflowPage =
        read(access, query, render) { true }

    private suspend fun read(access: GatewayAccess, query: LocalWorkflowQuery,
        render: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage,
        allowMasterLocalFallback: Boolean = true,
        pollingAllowed: () -> Boolean): LocalWorkflowPage {
        repeat(3) {
            try { return readOnce(access, query, render, allowMasterLocalFallback, pollingAllowed) }
            catch (refused: ReadRefused) { throw refused.failure }
            catch (_: MissingCut) {
                if (query != query.rootReadSelection()) throw GatewayFailure(LocalServiceProblem.READ_RESTART_REQUIRED)
            }
        }
        throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
    }

    private suspend fun readOnce(access: GatewayAccess, query: LocalWorkflowQuery,
        render: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage,
        allowMasterLocalFallback: Boolean,
        pollingAllowed: () -> Boolean): LocalWorkflowPage {
        access.checkCurrent()
        requirePolling(pollingAllowed)
        val previous = stored()
        if (previous != null && !bound(previous, access)) invalidate(clearSelectors = false)
        val currentBinding = SelectorCacheBinding(
            connectionId = access.lease.credentials.connectionId,
            scope = access.view.scope,
            actorId = access.view.actorId,
            deviceId = access.view.deviceId,
            policyRevision = access.view.policy.revision,
        )
        if (selectorCacheBinding != currentBinding || access.view.generation.value < lastSelectorSessionGeneration) {
            knownSelectorsByQuery.clear()
            selectorCacheBinding = currentBinding
        }
        lastSelectorSessionGeneration = access.view.generation.value
        val currentBatch = previous?.takeIf { bound(it, access) }
        val expectedCut = if (query != query.rootReadSelection()) {
            if (retainedQuery?.rootReadSelection() != query.rootReadSelection() || currentBatch == null)
                throw GatewayFailure(LocalServiceProblem.READ_RESTART_REQUIRED)
            currentBatch.pages.first().snapshot().cursor
        } else null
        val selections = mutableListOf<ReadRequest>()
        if (retainedQuery == query) currentBatch?.pages?.forEach { selections += it.selection() }
        var seededFromKnownSelectors = false
        if (selections.isEmpty()) {
            val cachedSelectors = knownSelectorsByQuery[query]
            if (cachedSelectors != null) {
                try {
                    cachedSelectors.forEach { request ->
                        requireInstalled(access, request)
                        addSelection(selections, request)
                    }
                    seededFromKnownSelectors = selections.isNotEmpty()
                } catch (_: ReadRefused) {
                    knownSelectorsByQuery.remove(query)
                    selections.clear()
                } catch (_: GatewayFailure) {
                    knownSelectorsByQuery.remove(query)
                    selections.clear()
                }
            }
        }
        var discoveredSnapshots: List<LocalMasterChangesReplyV1.Snapshot>? = null
        if (selections.isEmpty()) {
            val fixed = fixedPaidSaleSelection(access, query) ?: fixedWarehouseSelection(access, query)
            if (fixed == null) {
                try {
                    val collected = mutableListOf<LocalMasterChangesReplyV1.Snapshot>()
                    discover(access, query, expectedCut, selections, collected, render, pollingAllowed)
                    if (collected.isNotEmpty() && collected.size == selections.size &&
                        isCoherentSnapshotList(collected, access)
                    ) {
                        discoveredSnapshots = collected
                    }
                } catch (localOnly: MasterLocalOnlyRead) {
                    if (!allowMasterLocalFallback) throw localOnly
                    invalidate(clearSelectors = false)
                    return render(access, query)
                }
            } else {
                requireInstalled(access, fixed)
                addSelection(selections, fixed)
            }
        }
        // A selection-only UI exposes no private typed projection. Current session observation
        // still precedes this pure rendering, and no fictitious cursor is created.
        if (selections.isEmpty()) {
            invalidate(clearSelectors = false)
            return render(access, query)
        }
        repeat(MAX_CLIENT_READ_VIEW_SELECTORS_V1 + 1) {
            access.checkCurrent()
            requirePolling(pollingAllowed)
            val snapshots = discoveredSnapshots?.takeIf { it.size == selections.size }?.also {
                discoveredSnapshots = null
            } ?: try {
                snapshotBatch(access, selections)
            } catch (failure: GatewayFailure) {
                val selectorAttributable = failure.problem in setOf(
                    LocalServiceProblem.DENIED,
                    LocalServiceProblem.INVALID_INPUT,
                    LocalServiceProblem.NOT_IMPLEMENTED,
                    LocalServiceProblem.READ_CAPACITY_REQUIRED,
                )
                if (seededFromKnownSelectors) {
                    seededFromKnownSelectors = false
                    knownSelectorsByQuery.remove(query)
                    if (!selectorAttributable) throw failure
                    // Cached dynamic selector may have been deleted or become unauthorized/stale;
                    // evict and fall back cleanly to fresh discovery (#901).
                    selections.clear()
                    val recovered = mutableListOf<LocalMasterChangesReplyV1.Snapshot>()
                    try {
                        discover(access, query, expectedCut, selections, recovered, render, pollingAllowed)
                    } catch (localOnly: MasterLocalOnlyRead) {
                        if (!allowMasterLocalFallback) throw localOnly
                        invalidate(clearSelectors = false)
                        return render(access, query)
                    }
                    if (selections.isEmpty()) {
                        invalidate(clearSelectors = false)
                        return render(access, query)
                    }
                    if (recovered.isNotEmpty() && recovered.size == selections.size && isCoherentSnapshotList(recovered, access)) {
                        recovered
                    } else {
                        snapshotBatch(access, selections)
                    }
                } else {
                    throw failure
                }
            }
            seededFromKnownSelectors = false
            if (expectedCut != null && snapshots.any { !sameClientReadCut(expectedCut, it.cursor) })
                throw GatewayFailure(LocalServiceProblem.READ_RESTART_REQUIRED)
            val previousCut = currentBatch?.pages?.firstOrNull()?.snapshot()?.cursor
            if (previousCut != null && snapshots.any {
                    it.cursor.authority == previousCut.authority && it.cursor.sequence < previousCut.sequence
                }) throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            val used = mutableListOf<Int>()
            try {
                val page = render(access.withReadOverride { request ->
                    requireInstalled(access, request)
                    checkMasterLocalOnly(access, request)
                    val index = selections.indexOfFirst { sameSelection(it, request) }
                    if (index < 0) throw MissingSelection(request)
                    if (index !in used) used += index
                    LocalMasterProjectionCacheV1.copy(snapshots[index]).data
                }, query)
                access.checkCurrent()
                require(used.isNotEmpty())
                val batch = StoredClientReadViewBatchV1(store.owner, access.lease.credentials.connectionId,
                    lifetimeId, used.map { index -> StoredClientReadViewV1.from(selections[index], snapshots[index]) })
                batch.validate(store.owner)
                currentCoroutineContext().ensureActive()
                // Shield routine UI tab-switch cancellation around the durable native head rotation:
                // direct cancellation of ProtectedClientReadViews.replace must keep failing closed,
                // while a cancelled read here waits for the accepted native commit before rethrowing.
                val written = withContext(NonCancellable) { store.replace(batch) }
                if (written != JournalWrite.DURABLE)
                    throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                currentCoroutineContext().ensureActive()
                access.checkCurrent()
                retainedQuery = query
                if (knownSelectorsByQuery.size >= 16 && query !in knownSelectorsByQuery) {
                    val oldest = knownSelectorsByQuery.entries.iterator()
                    if (oldest.hasNext()) { oldest.next(); oldest.remove() }
                }
                knownSelectorsByQuery[query] = used.map { index -> selections[index] }
                return page
            } catch (localOnly: MasterLocalOnlyRead) {
                if (!allowMasterLocalFallback) throw localOnly
                invalidate(clearSelectors = false)
                return render(access, query)
            } catch (missing: MissingSelection) {
                addSelection(selections, missing.request)
            }
        }
        throw GatewayFailure(LocalServiceProblem.RETRY_LATER)
    }

    /** Pull EVERY contributing selector: a clock-sensitive secondary projection may change
     * even when the anchor and durable branch sequence do not. */
    suspend fun poll(access: GatewayAccess, query: LocalWorkflowQuery,
        render: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage,
        pollingAllowed: () -> Boolean): LocalWorkflowReadUpdate? = try {
        pollOnce(access, query, render, pollingAllowed)
    } catch (_: PollingDeferred) {
        null
    } catch (_: MasterLocalOnlyRead) {
        null
    }

    private suspend fun pollOnce(access: GatewayAccess, query: LocalWorkflowQuery,
        render: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage,
        pollingAllowed: () -> Boolean): LocalWorkflowReadUpdate? {
        access.checkCurrent()
        requirePolling(pollingAllowed)
        val batch = stored()
        if (batch == null || retainedQuery != query)
            return LocalWorkflowReadUpdate.Available(read(access, query, render, allowMasterLocalFallback = false, pollingAllowed = pollingAllowed))
        if (!bound(batch, access)) {
            if (sameActorPolicyRenewedSession(batch, access)) {
                invalidate(clearSelectors = false)
                return LocalWorkflowReadUpdate.Available(
                    read(access, query, render, allowMasterLocalFallback = false, pollingAllowed = pollingAllowed),
                )
            }
            invalidate(clearSelectors = true)
            return LocalWorkflowReadUpdate.Unavailable(LocalServiceProblem.SESSION_ENDED)
        }
        var changed = false
        val pullBatchClient = client as? LocalMasterChangesPullBatchClient
        if (batch.pages.size > 1 && pullBatchClient != null && profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
            requirePolling(pollingAllowed)
            val pullItems = batch.pages.map { page ->
                LocalMasterChangesPullItemV1(page.selection(), page.snapshot().cursor)
            }
            when (val reply = pullBatchClient.pullBatch(access.lease.credentials, profile, pullItems)) {
                is LocalMasterChangesPullBatchReplyV1.Results -> {
                    if (reply.replies.size != batch.pages.size)
                        throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                    for (index in batch.pages.indices) {
                        val original = batch.pages[index].snapshot()
                        when (val itemReply = reply.replies[index]) {
                            is LocalMasterChangesReplyV1.Unchanged -> {
                                if (itemReply.cursor != original.cursor)
                                    throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                            }
                            is LocalMasterChangesReplyV1.Snapshot -> {
                                if (itemReply.cursor.authority == original.cursor.authority &&
                                    itemReply.cursor.sequence < original.cursor.sequence
                                ) throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                                changed = true
                            }
                            is LocalMasterChangesReplyV1.Unavailable ->
                                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                        }
                    }
                }
                is LocalMasterChangesPullBatchReplyV1.Unavailable -> {
                    if (reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED) {
                        access.lease.invalidateCachedView()
                        changed = true
                    } else {
                        if (reply.reason == LocalMasterChangesFailureV1.AUTHORIZATION_DENIED) {
                            access.lease.invalidateCachedView()
                        }
                        throw GatewayFailure(changesProblem(reply.reason))
                    }
                }
            }
            access.checkCurrent()
        } else {
            for (page in batch.pages) {
                requirePolling(pollingAllowed)
                val original = page.snapshot()
                when (val reply = client.pull(access.lease.credentials, profile, page.selection(), original.cursor)) {
                    is LocalMasterChangesReplyV1.Unchanged -> {
                        // Never retain an advancing cursor without a new page, even if a peer labels
                        // it Unchanged. Clock-only projection changes require a replacement too.
                        if (reply.cursor != original.cursor)
                            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                    }
                    is LocalMasterChangesReplyV1.Snapshot -> {
                        if (reply.cursor.authority == original.cursor.authority && reply.cursor.sequence < original.cursor.sequence)
                            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
                        changed = true; break
                    }
                    is LocalMasterChangesReplyV1.Unavailable -> {
                        if (reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED) {
                            access.lease.invalidateCachedView()
                            changed = true; break
                        }
                        if (reply.reason == LocalMasterChangesFailureV1.AUTHORIZATION_DENIED) {
                            access.lease.invalidateCachedView()
                        }
                        throw GatewayFailure(changesProblem(reply.reason))
                    }
                }
                access.checkCurrent()
            }
        }
        access.checkCurrent()
        if (!changed) return null
        if (query != query.rootReadSelection()) {
            invalidate(clearSelectors = false)
            return LocalWorkflowReadUpdate.RestartRequired
        }
        return LocalWorkflowReadUpdate.Available(read(access, query, render, allowMasterLocalFallback = false, pollingAllowed = pollingAllowed))
    }

    /**
     * Clears the durable read-view batch. By default preserves per-session ReadRequest selector
     * templates (which hold no private data or cursors) for the same policy binding so revisiting
     * tabs after denied/empty tabs or same-policy proactive refresh avoids 3-RPC discovery bursts (LT-05).
     */
    suspend fun invalidate(clearSelectors: Boolean = false) {
        retainedQuery = null
        if (clearSelectors) {
            selectorCacheBinding = null
            lastSelectorSessionGeneration = 0L
            knownSelectorsByQuery.clear()
        }
        currentCoroutineContext().ensureActive()
        val written = withContext(NonCancellable) { store.replace(null) }
        if (written != JournalWrite.DURABLE)
            throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        currentCoroutineContext().ensureActive()
    }

    private fun sameActorPolicyRenewedSession(batch: StoredClientReadViewBatchV1, access: GatewayAccess): Boolean {
        if (batch.owner != store.owner || batch.clientLifetimeId != lifetimeId ||
            batch.connectionId != access.lease.credentials.connectionId) return false
        return batch.pages.all { page ->
            val cursor = page.snapshot().cursor
            cursor.scope == access.view.scope && cursor.actorId == access.view.actorId &&
                cursor.deviceId == access.view.deviceId && cursor.profile == profile &&
                cursor.policyRevision == access.view.policy.revision &&
                cursor.sessionGeneration.value < access.view.generation.value
        }
    }

    /**
     * Returns a defensive copy of a selector's Master-verified projection from the current
     * session- and policy-bound read view batch, or null if absent/unbound. Never substitutes
     * for Master mutation authorization.
     */
    suspend fun retainedRead(access: GatewayAccess, request: ReadRequest): ReadReply.Data? {
        val batch = try {
            stored()
        } catch (_: GatewayFailure) {
            null
        } ?: return null
        if (!bound(batch, access)) return null
        val match = batch.pages.firstOrNull { sameSelection(it.selection(), request) } ?: return null
        return try {
            LocalMasterProjectionCacheV1.copy(match.snapshot()).data
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun stored(): StoredClientReadViewBatchV1? = when (val result = store.load()) {
        is JournalRead.Value -> result.value?.also { it.validate(store.owner) }
        JournalRead.Unavailable -> throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
    }

    private fun bound(batch: StoredClientReadViewBatchV1, access: GatewayAccess): Boolean {
        if (batch.owner != store.owner || batch.clientLifetimeId != lifetimeId ||
            batch.connectionId != access.lease.credentials.connectionId) return false
        return batch.pages.all { page ->
            val cursor = page.snapshot().cursor
            cursor.scope == access.view.scope && cursor.actorId == access.view.actorId &&
                cursor.deviceId == access.view.deviceId && cursor.sessionId == access.view.sessionId &&
                cursor.sessionGeneration == access.view.generation && cursor.policyRevision == access.view.policy.revision &&
                cursor.profile == profile
        }
    }

    private suspend fun discover(access: GatewayAccess, query: LocalWorkflowQuery,
        expected: LocalMasterChangeCursorV1?, selections: MutableList<ReadRequest>,
        collected: MutableList<LocalMasterChangesReplyV1.Snapshot>,
        render: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage,
        pollingAllowed: () -> Boolean) {
        var cut = expected
        var failure: GatewayFailure? = null
        render(access.withReadOverride { request ->
            access.checkCurrent()
            if (!pollingAllowed()) {
                failure?.let { throw ReadRefused(it) }
                throw PollingDeferred()
            }
            requireInstalled(access, request)
            checkMasterLocalOnly(access, request)
            val existingIdx = selections.indexOfFirst { sameSelection(it, request) }
            if (existingIdx >= 0 && existingIdx < collected.size) {
                return@withReadOverride LocalMasterProjectionCacheV1.copy(collected[existingIdx]).data
            }
            addSelection(selections, request)
            when (val reply = client.snapshot(access.lease.credentials, profile, request, cut)) {
                is LocalMasterChangesReplyV1.Snapshot -> {
                    if (cut != null && !sameClientReadCut(checkNotNull(cut), reply.cursor))
                        throw MissingCut()
                    cut = reply.cursor
                    collected += reply
                    LocalMasterProjectionCacheV1.copy(reply).data
                }
                is LocalMasterChangesReplyV1.Unchanged -> throw MissingCut()
                is LocalMasterChangesReplyV1.Unavailable -> {
                    if (reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED ||
                        reply.reason == LocalMasterChangesFailureV1.AUTHORIZATION_DENIED) {
                        access.lease.invalidateCachedView()
                    }
                    if (reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED) throw MissingCut()
                    val refused = GatewayFailure(changesProblem(reply.reason))
                    failure = refused
                    throw refused
                }
            }
        }, query)
        // Some existing mappings show partial read-only information on a dependency refusal.
        // Such a page is not eligible for publication as one complete synchronized view.
        failure?.let { throw it }
        access.checkCurrent()
    }

    private fun isCoherentSnapshotList(
        snapshots: List<LocalMasterChangesReplyV1.Snapshot>,
        access: GatewayAccess,
    ): Boolean {
        if (snapshots.isEmpty()) return false
        val first = snapshots.first()
        return snapshots.all { snapshot ->
            try {
                LocalMasterProjectionCacheV1.copy(snapshot)
                sameClientReadCut(first.cursor, snapshot.cursor) &&
                    snapshot.data.observedAt == first.data.observedAt &&
                    snapshot.cursor.profile == profile &&
                    snapshot.cursor.scope == store.owner.scope &&
                    snapshot.cursor.actorId == store.owner.actorId &&
                    snapshot.cursor.deviceId == store.owner.deviceId &&
                    snapshot.cursor.sessionId == access.view.sessionId &&
                    snapshot.cursor.sessionGeneration == access.view.generation &&
                    snapshot.cursor.policyRevision == access.view.policy.revision
            } catch (_: Exception) {
                false
            }
        }
    }

    /** The root paid-sale search has exactly one selector even before any data is read.
     * The normal authenticated batch still renders and publishes the view. */
    private fun fixedPaidSaleSelection(access: GatewayAccess, query: LocalWorkflowQuery): ReadRequest? {
        if (profile != LocalMasterRpcWorkflowProfile.LAN_BUSINESS || access.installed.isRestricted ||
            query.reference != null || query.cursor != null ||
            (query.workflow != LocalWorkflow.ORDERS && query.workflow != LocalWorkflow.CHECKOUT) ||
            !query.search.startsWith("sale:")) return null
        return paidSaleReadRequest(searchedId(query.search.removePrefix("sale:")))
    }

    /** The root warehouse directory page has exactly one deterministic selector.
     * The normal authenticated snapshot still runs and renders/publishes the view. */
    private fun fixedWarehouseSelection(access: GatewayAccess, query: LocalWorkflowQuery): ReadRequest? {
        if (profile != LocalMasterRpcWorkflowProfile.WAREHOUSES || !access.installed.isWarehouseOnly ||
            query.workflow != LocalWorkflow.SETUP || query.reference != null || query.cursor != null ||
            query.purchasing != null) return null
        return ReadRequest(LocalConfigurationProfile.QUERY,
            LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, limit = 25)))
    }

    private suspend fun snapshotBatch(access: GatewayAccess, selections: List<ReadRequest>): List<LocalMasterChangesReplyV1.Snapshot> {
        val result = if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
            val batchClient = client as? LocalMasterChangesBatchClient
                ?: throw GatewayFailure(LocalServiceProblem.NOT_CONFIGURED)
            when (val reply = batchClient.snapshotBatch(access.lease.credentials, profile, selections.toList())) {
                is LocalMasterChangesBatchReplyV1.Snapshot -> reply.snapshots
                is LocalMasterChangesBatchReplyV1.Unavailable -> {
                    if (reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED ||
                        reply.reason == LocalMasterChangesFailureV1.AUTHORIZATION_DENIED) {
                        access.lease.invalidateCachedView()
                    }
                    if (reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED) throw MissingCut()
                    throw GatewayFailure(changesProblem(reply.reason))
                }
            }
        } else {
            // Existing narrow audiences retain their original one-shot/display lifetimes.
            // Never manufacture multi-selector consistency through sequential calls.
            if (selections.size != 1) throw GatewayFailure(LocalServiceProblem.NOT_CONFIGURED)
            when (val reply = client.snapshot(access.lease.credentials, profile, selections.single())) {
                is LocalMasterChangesReplyV1.Snapshot -> listOf(reply)
                is LocalMasterChangesReplyV1.Unavailable -> {
                    if (reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED ||
                        reply.reason == LocalMasterChangesFailureV1.AUTHORIZATION_DENIED) {
                        access.lease.invalidateCachedView()
                    }
                    if (reply.reason == LocalMasterChangesFailureV1.CURSOR_EXPIRED) throw MissingCut()
                    throw GatewayFailure(changesProblem(reply.reason))
                }
                is LocalMasterChangesReplyV1.Unchanged -> throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
            }
        }
        access.checkCurrent()
        if (result.size != selections.size || result.isEmpty()) throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        val first = result.first()
        result.forEach { snapshot ->
            LocalMasterProjectionCacheV1.copy(snapshot)
            if (!sameClientReadCut(first.cursor, snapshot.cursor) || snapshot.data.observedAt != first.data.observedAt ||
                snapshot.cursor.profile != profile || snapshot.cursor.scope != store.owner.scope ||
                snapshot.cursor.actorId != store.owner.actorId || snapshot.cursor.deviceId != store.owner.deviceId ||
                snapshot.cursor.sessionId != access.view.sessionId || snapshot.cursor.sessionGeneration != access.view.generation ||
                snapshot.cursor.policyRevision != access.view.policy.revision)
                throw GatewayFailure(LocalServiceProblem.STORAGE_UNCERTAIN)
        }
        return result
    }

    private fun addSelection(selections: MutableList<ReadRequest>, request: ReadRequest) {
        if (selections.any { sameSelection(it, request) }) return
        if (selections.size == MAX_CLIENT_READ_VIEW_SELECTORS_V1 ||
            selections.sumOf { it.payload.size.toLong() } + request.payload.size > 65_536)
            throw GatewayFailure(LocalServiceProblem.READ_CAPACITY_REQUIRED)
        selections += ReadRequest(request.query, request.payload)
    }

    // Yield only between protected reads. An accepted read keeps its normal result,
    // authorization failure and cleanup. Deferral retains the last coherent projection.
    private fun requirePolling(pollingAllowed: () -> Boolean) {
        if (!pollingAllowed()) throw PollingDeferred()
    }

    private fun checkMasterLocalOnly(access: GatewayAccess, request: ReadRequest) {
        // An unrestricted Master cohost UI installs Master-only reads outside the LAN-business
        // RPC vocabulary (e.g. manager order review/reassignment, branch pricing). Keep them on
        // direct kernel-authorized reads instead of routing them through LAN_BUSINESS changes.
        if (allowMasterLocalOnlyFallback && !access.installed.isRestricted && profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            !LocalMasterLanBusinessRpcKeysV1.accepts(request.query)) throw MasterLocalOnlyRead()
    }

    private class PollingDeferred : Throwable()
    private class MasterLocalOnlyRead : Throwable()
    private class MissingSelection(val request: ReadRequest) : Throwable()
    private class ReadRefused(val failure: GatewayFailure) : Throwable()
    /** Bypasses partial-projection Exception handlers in existing imperative mappings. */
    private class MissingCut : Throwable()

    companion object {
        private fun requireInstalled(access: GatewayAccess, request: ReadRequest) {
            try { access.installed.requireRead(request) }
            catch (failure: GatewayFailure) { throw ReadRefused(failure) }
        }
        private fun sameSelection(a: ReadRequest, b: ReadRequest): Boolean = a.query == b.query && a.payload == b.payload
    }
}

internal fun changesProblem(reason: LocalMasterChangesFailureV1): LocalServiceProblem = when (reason) {
    LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, LocalMasterChangesFailureV1.WRONG_SCOPE -> LocalServiceProblem.DENIED
    LocalMasterChangesFailureV1.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
    LocalMasterChangesFailureV1.SERVICE_BUSY -> LocalServiceProblem.RETRY_LATER
    LocalMasterChangesFailureV1.CURSOR_EXPIRED -> LocalServiceProblem.READ_RESTART_REQUIRED
    LocalMasterChangesFailureV1.CAPACITY_EXCEEDED -> LocalServiceProblem.READ_CAPACITY_REQUIRED
    LocalMasterChangesFailureV1.UNKNOWN_QUERY -> LocalServiceProblem.NOT_IMPLEMENTED
    LocalMasterChangesFailureV1.MALFORMED_REQUEST -> LocalServiceProblem.INVALID_INPUT
    LocalMasterChangesFailureV1.WRITER_NOT_QUALIFIED -> LocalServiceProblem.UNAVAILABLE
}
