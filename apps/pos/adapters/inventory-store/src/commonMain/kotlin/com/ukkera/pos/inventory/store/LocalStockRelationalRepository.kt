package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.RetainedAggregateWrite
import com.ukkera.pos.database.RetainedCommandFrameV2
import com.ukkera.pos.database.RetainedCommandIdentityV2
import com.ukkera.pos.database.RetainedOriginalReadSite
import com.ukkera.pos.database.RetainedOriginalV2
import com.ukkera.pos.database.RetainedStreamedCommand
import com.ukkera.pos.database.RuntimeHistoricalStreamedProducer
import com.ukkera.pos.database.StockIndexRecordV2
import com.ukkera.pos.database.StockPageCursor
import com.ukkera.pos.database.StockQueryV2
import com.ukkera.pos.database.StockRelationalAccess
import com.ukkera.pos.database.StockRelationalKindsV2
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.database.StreamedCommandSink
import com.ukkera.pos.database.StreamedSourceObservationV2
import com.ukkera.pos.database.requireStockRelational
import com.ukkera.pos.inventory.InventoryHoldRecord
import com.ukkera.pos.inventory.InventoryAllocationRecord
import com.ukkera.pos.inventory.InventoryMembershipStream
import com.ukkera.pos.inventory.InventoryPoolProjection
import com.ukkera.pos.inventory.InventoryPositionAvailability
import com.ukkera.pos.inventory.InventoryRelationalPlanner
import com.ukkera.pos.inventory.InventoryReservationHeader
import com.ukkera.pos.inventory.InventoryIssueSlice
import com.ukkera.pos.inventory.StockPosition
import com.ukkera.pos.inventory.StockPositionKey
import com.ukkera.pos.inventory.StockPoolKey
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity

/** Part of LocalStockRepository's one facade, not a second stock database/service. */
internal class LocalStockRelationalRepository(
    internal val facade: LocalStockRepository,
    verifiers: List<LocalStockRelationalCompositeVerifier>,
) {
    private val producers: Map<CommandKey, LocalStockRelationalCompositeVerifier>
    init {
        val pairs = verifiers.flatMap { verifier -> verifier.commands.toSet().map { it to verifier } }
        localStockCheck(pairs.map { it.first }.distinct().size == pairs.size && pairs.all {
            it.first == LocalStockRelationalProfileV2.FOOD_COMMAND || it.first == LocalStockRelationalProfileV2.COLLECTION_COMMAND ||
                it.first == LocalStockRelationalProfileV2.RETURN_COMMAND || it.first == LocalStockRelationalProfileV2.PRODUCTION_COMMAND ||
                it.first == LocalStockRelationalProfileV2.FLOOR_TABLE_OPS_COMMAND || it.first == LocalStockRelationalProfileV2.SUPPLIER_RETURN_COMMAND
        })
        producers = pairs.toMap()
    }
    fun hasProducer(command: CommandKey): Boolean = command in producers
    suspend fun open(view: CommandReadView, sink: StreamedCommandSink? = null, active: Boolean = true,
        producerProof: StockReadProducerProof? = null, paymentNodeReads: Boolean = true): LocalStockRelationalRead {
        val result = LocalStockRelationalRead(this, view, view.requireStockRelational(), sink, producerProof, paymentNodeReads)
        if (active) result.requireActivated()
        return result
    }
    suspend fun requireNonstockSources(view: CommandReadView, owner: RetainedStreamedCommand, original: RetainedOriginalV2,
        sources: List<StreamedSourceObservationV2.Aggregate>) {
        if (sources.isEmpty()) return
        (producers[owner.identity.producer.command] ?: unavailableProducer()).requireOriginalSources(facade, view, original, sources)
    }
    /** Register an actual required original, never a reconstructed historical read facade. */
    suspend fun requireCompleteOriginal(owner: RetainedStreamedCommand,
        actual: RetainedStreamedCommand, traversal: StockOriginalTraversal) {
        val previous = (traversal.original(owner, actual.identity.producer.operationId) as? RetainedOriginalV2.Streamed)?.evidence
            ?: unavailableProducer()
        traversal.requireSame(previous, actual)
        traversal.requireComplete(owner, previous)
    }
    suspend fun requireComplete(original: RetainedStreamedCommand,
        historicalVerifier: RuntimeHistoricalStreamedProducer? = null): LocalStockRelationalInspection =
        inspectComplete(original, retainCompleted = false, StockReplayBudget(), null, historicalVerifier).root

    /** Keep only the completed root's literal replay for the final native deadline
     * check, which runs after the whole producer graph has closed. Verify the actual
     * root and every fragment again before the native decision can be accepted. */
    suspend fun requireCompleteWithHistoricalDeadline(original: RetainedStreamedCommand,
        verifier: RuntimeHistoricalStreamedProducer, verifyDeadline: suspend (LocalStockRelationalInspection) -> Unit) {
        val inspection = inspectComplete(original, retainCompleted = false, StockReplayBudget(), null,
            historicalVerifier = verifier, retainRootReplay = true).root
        try {
            verifyDeadline(inspection)
            if (inspection.replayBytes > 0L) inspection.requireFreshTraversal()
        } finally { inspection.releaseReplay() }
    }

    internal data class CompletedInspectionBatch(
        val root: LocalStockRelationalInspection,
        val closed: List<LocalStockRelationalInspection>,
        val streamedWrappers: Map<OperationId, RetainedOriginalV2.Streamed>,
    )

    /** Literal inspections escape only after the normally CLOSED entire graph. The private
     * read scope may retain them alongside their exact immutable originals, never a pass
     * supplied by the caller or data from an incompletely qualified ancestor. */
    suspend fun requireCompleteRetainingInspections(original: RetainedStreamedCommand, replay: StockReplayBudget,
        prior: StockReadProducerProof): CompletedInspectionBatch =
        inspectComplete(original, retainCompleted = true, replay, prior)

    private suspend fun inspectComplete(original: RetainedStreamedCommand, retainCompleted: Boolean, replay: StockReplayBudget,
        prior: StockReadProducerProof?, historicalVerifier: RuntimeHistoricalStreamedProducer? = null,
        retainRootReplay: Boolean = false): CompletedInspectionBatch {
        val traversal = StockOriginalTraversal(original, replay, prior, historicalVerifier)
        var result: LocalStockRelationalInspection? = null
        val completed = mutableListOf<LocalStockRelationalInspection>()
        try {
            traversal.begin()
            while (true) {
                val required = traversal.next() ?: break
                val inspection = requireOneComplete(required, traversal)
                if (required === original) result = inspection
                traversal.complete(required)
                if (retainCompleted) completed += inspection
                else if (required !== original) inspection.releaseReplay()
            }
            // No inspection may be reused while any queued ancestor, cycle or resource
            // closure remains unchecked. Closing invalidates the traversal's lookup API.
            val closedWrappers = if (retainCompleted) traversal.takeStreamedWrappers() else emptyMap()
            traversal.close()
            // Only an explicit read proof owns retained replay beyond this traversal.
            // An unretained root may still expose literal inspection methods, which
            // continue through their original complete core scans on the active loan.
            if (!retainCompleted && !retainRootReplay) result?.releaseReplay()
            return CompletedInspectionBatch(result ?: inconsistentStock(), completed, closedWrappers)
        } catch (failure: Throwable) {
            completed.clear()
            traversal.fail()
            throw failure
        }
    }
    private suspend fun requireOneComplete(original: RetainedStreamedCommand,
        traversal: StockOriginalTraversal): LocalStockRelationalInspection {
        val inspection = requireStockRelationalPosting(original, this, traversal)
        if (original.identity.producer.command == LocalStockRelationalProfileV2.COMMAND) {
            when (val request = LocalStockRelationalCommandsV2.decode(original.normalized)) {
                is LocalStockRelationalCommand.InitializeFresh -> requireFreshStockProducer(original, inspection, request)
                is LocalStockRelationalCommand.Receive, is LocalStockRelationalCommand.ReceivePo ->
                    requireReceivingStockProducer(original, inspection, facade.receivingAuthority(), request)
                is LocalStockRelationalCommand.Inspect ->
                    requireInspectionStockProducer(original, inspection, facade.receivingAuthority(), request)
                is LocalStockRelationalCommand.CaptureCount, is LocalStockRelationalCommand.PostCount ->
                    requireCountStockProducer(original, inspection, facade.receivingAuthority(), request)
                is LocalStockRelationalCommand.Transfer ->
                    requireTransferStockProducer(original, inspection, facade.receivingAuthority(), request)
                is LocalStockRelationalCommand.ActivateInterBranchRoute,
                is LocalStockRelationalCommand.DispatchInterBranch,
                is LocalStockRelationalCommand.ReceiveInterBranch,
                is LocalStockRelationalCommand.RecordInterBranchReceipt,
                is LocalStockRelationalCommand.SettleInterBranchShortage ->
                    requireInterBranchStockProducer(original, inspection, facade.receivingAuthority(), facade.interBranchAuthority(), request)
                is LocalStockRelationalCommand.Recall, is LocalStockRelationalCommand.Expire -> {
                    requireStockRelationalTransitions(original, inspection)
                    requireLocalStockRelationalProducer(original, inspection)
                }
            }
        } else if (original.identity.producer.command == LocalStockRelationalProfileV2.PRODUCTION_COMMAND ||
            original.identity.producer.command == LocalStockRelationalProfileV2.SUPPLIER_RETURN_COMMAND) {
            (producers[original.identity.producer.command] ?: throw LocalStockRejected(LocalStockFailure.PRODUCER_UNAVAILABLE))
                .requireComplete(original, inspection)
        } else {
            requireStockRelationalTransitions(original, inspection)
            (producers[original.identity.producer.command] ?: throw LocalStockRejected(LocalStockFailure.PRODUCER_UNAVAILABLE))
                .requireComplete(original, inspection)
        }
        localStockCheck(inspection.resourceClosureChecked, LocalStockFailure.STORAGE_INCONSISTENT)
        // Close the exact decoded stream against every current fragment, chain
        // commitment and EOF. The owning loan may share this with its mandatory
        // check before returning an already-established literal batch.
        original.requireSameLiteralStreamInBatch()
        return inspection
    }
}

/**
 * One closed, loan-bound complete-producer traversal. Required originals are processed by the
 * repository's iterative queue, never by recursive commerce callbacks. Only exact genuine
 * identities may share one completion inside this proof. A private protected read scope may
 * retain exact immutable identities only after the WHOLE graph closes normally; no current
 * rows or grants are retained. The commerce request envelope (4096 originals / 64 MiB) is cumulative
 * over the whole mixed legacy/normalized subtree, not freshly available at each handoff.
 * Physical stock frames remain streamed and are not converted into a lot/holder/row cap.
 */
internal class StockOriginalTraversal(root: RetainedStreamedCommand,
    private val replay: StockReplayBudget,
    private var prior: StockReadProducerProof?, private var historicalVerifier: RuntimeHistoricalStreamedProducer?) {
    private val scope = root.identity.scope
    // Only begin needs the root handle. Closed ancestor inspections must not keep
    // a different, potentially unretained root alive outside the read-scope budget.
    private var initialRoot: RetainedStreamedCommand? = root
    private class Required(val original: RetainedStreamedCommand) {
        val dependencies = mutableSetOf<OperationId>()
        var complete = false
    }
    private val required = linkedMapOf<OperationId, Required>()
    private val pending = ArrayDeque<Required>()
    private var current: Required? = null
    private var open = false
    private var closed = false
    private var completedCleanly = false
    internal val isOpen: Boolean get() = open && !closed
    internal val isCompletedCleanly: Boolean get() = completedCleanly && closed && !open
    private var calls = 0
    private var bytes = 0L
    private val replayHolders = mutableListOf<LocalStockRelationalInspection>()
    private data class HydrationMeasurement(val identity: RetainedCommandIdentityV2, val journalHash: PayloadDigest, val bytes: Long)
    private val measuredOriginals = mutableMapOf<OperationId, HydrationMeasurement>()
    private val streamedWrappers = mutableMapOf<OperationId, RetainedOriginalV2.Streamed>()

    /** Inspection replays are only established while THIS traversal is open; a closed or failed
     * traversal's inspections keep (or fall back to) per-access full core traversals. */
    val replayOpen: Boolean get() = open && !closed
    internal fun requireCurrentProducer(original: RetainedStreamedCommand) {
        localStockCheck(replayOpen && current?.original === original)
    }
    suspend fun reserveReplay(inspection: LocalStockRelationalInspection, amount: Long): Boolean {
        if (!replayOpen) return false
        requireCurrentProducer(inspection.original)
        while (!replay.reserve(amount)) {
            // Earlier completed graphs use this same budget. Give the current node
            // room before it falls back to a full scan for each nested lookup.
            val released = replayHolders.firstOrNull { candidate ->
                candidate.canReleaseReplay && required[candidate.operationId]?.complete == true
            }
            if (released != null) {
                replayHolders.remove(released)
                released.original.observeReadSite(RetainedOriginalReadSite.REPLAY_EVICTED)
                released.releaseReplay()
            } else if (prior?.releaseCompletedReplay() != true) return false
        }
        replayHolders += inspection
        return true
    }
    fun releaseReplay(amount: Long) { replay.release(amount) }

    suspend fun begin() {
        localStockCheck(!open && !closed && required.isEmpty())
        open = true
        val root = initialRoot ?: inconsistentStock()
        call()
        charge(root)
        val first = Required(root)
        required[root.identity.producer.operationId] = first
        pending.addLast(first)
        initialRoot = null
    }
    fun next(): RetainedStreamedCommand? {
        localStockCheck(open && !closed && current == null)
        val next = pending.removeFirstOrNull() ?: return null
        localStockCheck(!next.complete)
        current = next
        return next.original
    }
    fun complete(original: RetainedStreamedCommand) {
        val node = current ?: inconsistentStock()
        localStockCheck(open && !closed && node.original === original && !node.complete)
        node.complete = true
        current = null
    }
    fun takeStreamedWrappers(): Map<OperationId, RetainedOriginalV2.Streamed> {
        localStockCheck(open && !closed && current == null && pending.isEmpty() && required.values.all { it.complete })
        return streamedWrappers.toMap().also { streamedWrappers.clear() }
    }
    fun close() {
        localStockCheck(open && !closed && current == null && pending.isEmpty() && required.values.all { it.complete })
        // Retained (closed-graph) inspections now belong to the caller's read scope budget.
        replayHolders.clear()
        clear()
        completedCleanly = true
    }
    fun fail() {
        // No replay of an unaccepted graph survives the failure.
        completedCleanly = false
        val holders = replayHolders.toList()
        replayHolders.clear()
        clear()
        for (holder in holders) holder.releaseReplay()
    }
    private fun clear() {
        open = false; closed = true; initialRoot = null; current = null; prior = null; historicalVerifier = null
        required.clear(); pending.clear(); measuredOriginals.clear(); streamedWrappers.clear()
    }
    private fun requireOwner(value: RetainedStreamedCommand): Required {
        val node = current ?: inconsistentStock()
        localStockCheck(open && !closed && node.original === value)
        return node
    }
    /** Every lookup is a real owner.original traversal on the same active core loan. */
    suspend fun original(owner: RetainedStreamedCommand, id: OperationId,
        observe: ((RetainedCommandFrameV2) -> Unit)? = null): RetainedOriginalV2? {
        requireOwner(owner)
        call()
        localStockCheck(id != owner.identity.producer.operationId)
        var tallyEligible = true
        var measured: Long? = null
        val previous = measuredOriginals[id]
        val actual = if (previous != null && observe == null) owner.original(id)
        else owner.originalSelectingVerifiedFrames(id) { frame ->
            observe?.invoke(frame)
            if (previous == null) {
                if (frame is RetainedCommandFrameV2.Source && frame.value is StreamedSourceObservationV2.StockItemAbsent) {
                    // Preserve the original second pass's refusal order and sticky failure.
                    tallyEligible = false
                } else if (tallyEligible) {
                    measured = minOf(MAX_HYDRATION_BYTES + 1, (measured ?: 0L) + hydrationBytes(frame))
                }
            }
        }
        when (actual) {
            is RetainedOriginalV2.Legacy -> {
                val value = actual.evidence
                localStockCheck(value.scope == scope && value.operationId == id &&
                    (value.assignmentId != owner.identity.assignmentId || value.authorityEpoch != owner.identity.authorityEpoch ||
                        value.sequence < owner.identity.sequence))
                data(8_192L + value.normalized.size + value.result.size)
                for (write in value.aggregateWrites) data(write.payload.size.toLong() + 512)
                for (claim in value.claimChanges) data(128L + claim.key.namespace.length + claim.key.key.length)
                for (job in value.jobs) data(job.body.size.toLong() + 128)
            }
            is RetainedOriginalV2.Streamed -> {
                val value = actual.evidence
                localStockCheck(value.identity.scope == scope && value.identity.producer.operationId == id &&
                    (value.identity.assignmentId != owner.identity.assignmentId || value.identity.authorityEpoch != owner.identity.authorityEpoch ||
                        value.identity.sequence < owner.identity.sequence))
                // The real lookup above has checked the original pair and complete
                // stream on this loan. Reuse only its byte tally, bound to the exact
                // identity and hash of that closed root. Every call pays the full charge.
                val total = previous?.takeIf { it.identity == value.identity && it.journalHash == value.journalHash }?.bytes
                    ?: measured?.takeIf { tallyEligible }?.let { sourceHeaderBytes(value) + it }
                if (total != null && total <= MAX_HYDRATION_BYTES - bytes) {
                    data(total)
                    if (previous == null && measuredOriginals.size < MAX_MEASURED_ORIGINALS)
                        measuredOriginals[id] = HydrationMeasurement(value.identity, value.journalHash, total)
                } else charge(value)
                if (id !in streamedWrappers) streamedWrappers[id] = actual
            }
            null -> data(512)
        }
        return actual
    }
    fun requireSame(left: RetainedStreamedCommand, right: RetainedStreamedCommand) {
        localStockCheck(left.identity == right.identity && left.journalHash == right.journalHash &&
            left.normalized == right.normalized && left.result == right.result)
    }
    suspend fun requireComplete(owner: RetainedStreamedCommand, original: RetainedStreamedCommand) {
        val from = requireOwner(owner)
        val id = original.identity.producer.operationId
        val ownerId = owner.identity.producer.operationId
        localStockCheck(id != ownerId && original.identity.scope == scope)
        val existing = required[id]
        if (existing != null) requireSame(existing.original, original)
        // A complete node may later acquire an incoming edge; detect cycles across the WHOLE
        // required graph, not only the current queue item or a favorable already-seen prefix.
        localStockCheck(!reaches(id, ownerId))
        from.dependencies += id
        if (existing == null && prior?.matchesCompleted(original) != true &&
            historicalVerifier?.let { owner.hasJoinedEarlierProducer(original, it) } != true) {
            val next = Required(original)
            required[id] = next
            pending.addLast(next)
            owner.observeQueuedStockProducer(original)
        }
        // An already closed predecessor proved ALL of its dependencies on this
        // loan before this traversal started. A back edge into the current graph
        // would already have needed and checked these same immutable originals.
    }
    private fun reaches(start: OperationId, target: OperationId): Boolean {
        val visited = mutableSetOf<OperationId>()
        val queue = ArrayDeque<OperationId>()
        queue.addLast(start)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (id == target) return true
            if (visited.add(id)) required[id]?.dependencies?.forEach { queue.addLast(it) }
        }
        return false
    }
    private fun call() {
        if (calls >= 4_096) throw LocalStockHydrationCapacityUnavailable()
        calls++
    }
    private fun data(amount: Long) {
        localStockCheck(amount >= 0)
        if (amount > MAX_HYDRATION_BYTES - bytes) throw LocalStockHydrationCapacityUnavailable()
        bytes += amount
    }

    private fun sourceHeaderBytes(original: RetainedStreamedCommand): Long =
        512L + original.normalized.size + original.result.size

    private suspend fun charge(original: RetainedStreamedCommand) {
        data(sourceHeaderBytes(original))
        // A capacity failure takes the original path, including its reader/loan failure behavior.
        original.frames { frame -> data(hydrationBytes(frame)) }
    }

    private fun hydrationBytes(frame: RetainedCommandFrameV2): Long = when (frame) {
        is RetainedCommandFrameV2.Write -> if (frame.value.key.kind in StockRelationalKindsV2.all) 0 else
            frame.value.payload.size.toLong() + 512
        is RetainedCommandFrameV2.Claim -> if (frame.value.key.namespace in stockOwnedClaimNamespaces) 0 else
            128L + frame.value.key.namespace.length + frame.value.key.key.length
        is RetainedCommandFrameV2.Job -> frame.value.body.size.toLong() + 128
        is RetainedCommandFrameV2.Effect -> if (frame.value.kind == LocalStockRelationalProfileV2.EFFECT_KIND ||
            frame.value.kind == STOCK_ACTION_EFFECT_V2) 0 else frame.value.payload.size.toLong() + 128
        is RetainedCommandFrameV2.Source -> when (val source = frame.value) {
            is StreamedSourceObservationV2.Aggregate -> if (source.key.kind in StockRelationalKindsV2.all) 0 else
                source.payload.size.toLong() + 512
            is StreamedSourceObservationV2.Current -> source.payload.size.toLong() + 512
            is StreamedSourceObservationV2.CurrentAbsent -> 256
            is StreamedSourceObservationV2.StockItemAbsent -> inconsistentStock()
            is StreamedSourceObservationV2.Claim -> if (source.key.namespace in stockOwnedClaimNamespaces) 0 else
                128L + source.key.namespace.length + source.key.key.length
            else -> 0
        }
        else -> 0
    }

    private companion object {
        const val MAX_HYDRATION_BYTES = 64L * 1_024 * 1_024
        const val MAX_MEASURED_ORIGINALS = 128
    }
}

/** Immutable completed-producer pool shared ONLY across proofs on the same active core loan
 * inside one literal revalidation batch. Cleared when its owning scope exits. */
internal class StockCompletedProducerPool {
    val replay = StockReplayBudget()
    val unretainedReplays = mutableSetOf<LocalStockRelationalInspection>()
    val completed = linkedMapOf<OperationId, RetainedStreamedCommand>()
    val streamedOriginals = linkedMapOf<OperationId, RetainedOriginalV2.Streamed>()
    val inspections = linkedMapOf<OperationId, LocalStockRelationalInspection>()
    val replayedSources = mutableSetOf<OperationId>()
    var bytes = 0L

    fun close() {
        for (value in inspections.values) value.releaseReplay()
        for (value in unretainedReplays) value.releaseReplay()
        replayedSources.clear()
        unretainedReplays.clear(); inspections.clear(); streamedOriginals.clear(); completed.clear(); bytes = 0L
    }
}

/** Private internal carrier so an enclosing original-read batch on the exact same view
 * and repository can share its completed immutable producer pool with a nested relational read. */
public interface RelationalStockOriginalReadCarrier {
    public val relationalStockOriginals: LocalStockOriginalRead?
}

/** Completed immutable producer proofs within ONE explicit protected stock read. Actual
 * originals, current rows/claims/ranges and selected writes are still read on the
 * same active loan. This is private bookkeeping, never a supplied producer pass.
 * The bounded optimization falls back to full proof rather than adding a row cap. */
internal class StockReadProducerProof(
    private val repository: LocalStockRelationalRepository,
    private val shareClosedDirectSources: Boolean = false,
    private val batchRevalidation: Boolean = false,
    internal val pool: StockCompletedProducerPool = StockCompletedProducerPool(),
    private val ownsPool: Boolean = true,
) {
    private val replay get() = pool.replay
    private val unretainedReplays get() = pool.unretainedReplays
    private val completed get() = pool.completed
    private val streamedOriginals get() = pool.streamedOriginals
    private val inspections get() = pool.inspections
    private val replayedSources get() = pool.replayedSources
    private val closedDirectSources = mutableSetOf<OperationId>()
    private var visitingPaymentNode = false
    private var bytes: Long
        get() = pool.bytes
        set(value) { pool.bytes = value }
    private var open = true

    suspend fun requireComplete(original: RetainedStreamedCommand) {
        if (!matchesCompleted(original)) inspectComplete(original)
    }

    // The caller just reopened the actual original on this same core loan.
    // Compare its full identity and exact bodies to a normally closed graph.
    // Accepting an already proved dependency retains its literal read and checks.
    fun matchesCompleted(original: RetainedStreamedCommand): Boolean {
        localStockCheck(open)
        val previous = completed[original.identity.producer.operationId] ?: return false
        localStockCheck(previous.identity == original.identity && previous.journalHash == original.journalHash &&
            previous.normalized == original.normalized && previous.result == original.result, LocalStockFailure.STORAGE_INCONSISTENT)
        return true
    }

    suspend fun inspectComplete(original: RetainedStreamedCommand): LocalStockRelationalInspection {
        localStockCheck(open)
        val id = original.identity.producer.operationId
        val previous = completed[id]
        if (previous != null) {
            localStockCheck(previous.identity == original.identity && previous.journalHash == original.journalHash &&
                previous.normalized == original.normalized && previous.result == original.result,
                LocalStockFailure.STORAGE_INCONSISTENT)
            inspections[id]?.let { retained ->
                if (retained.replayBytes > 0L) {
                    inspections.remove(id)
                    inspections[id] = retained
                }
                if (batchRevalidation && retained.replayBytes > 0L) {
                    // Within the protected batch, require the actual active loan and unchanged
                    // root on every reuse and re-establish the complete fragments before return.
                    retained.original.requireCurrent()
                    replayedSources += id
                } else {
                    retained.requireFreshTraversal()
                }
                return retained
            }
        }
        // Keep every eligible literal inspection from this normally CLOSED graph. A
        // later ancestor request otherwise has a completed identity but repeats the full
        // graph just to obtain the inspection. Actual lookups/direct sources stay below
        // in the read facade, regardless of which closed inspection is retained here.
        val batch = repository.requireCompleteRetainingInspections(original, replay, this)
        val inspection = batch.root
        localStockCheck(open)
        for (value in batch.closed) {
            val evidence = value.original
            val operationId = evidence.identity.producer.operationId
            val previous = completed[operationId]
            if (previous != null) {
                localStockCheck(previous.identity == evidence.identity && previous.journalHash == evidence.journalHash &&
                    previous.normalized == evidence.normalized && previous.result == evidence.result,
                    LocalStockFailure.STORAGE_INCONSISTENT)
                inspections.remove(operationId)?.takeIf { it !== value && it !== inspection }?.releaseReplay()
                inspections[operationId] = value
            } else {
                val size = 512L + evidence.normalized.size + evidence.result.size
                // A fixed count discarded qualified small roots long before reaching
                // the byte budget. Charge every identity and both retained bodies.
                if (size <= 8L * 1_024 * 1_024 - bytes) {
                    completed[operationId] = evidence
                    inspections[operationId] = value
                    bytes += size
                } else if (value !== inspection) value.releaseReplay()
                else if (value.replayBytes > 0L) unretainedReplays += value
            }
        }
        for (wrapper in batch.streamedWrappers.values) {
            rememberStreamedOriginal(wrapper)
        }
        return inspection
    }

    internal fun rememberStreamedOriginal(original: RetainedOriginalV2.Streamed) {
        localStockCheck(open)
        val evidence = original.evidence
        val id = evidence.identity.producer.operationId
        val previous = completed[id] ?: return
        localStockCheck(previous.identity == evidence.identity && previous.journalHash == evidence.journalHash &&
            previous.normalized == evidence.normalized && previous.result == evidence.result,
            LocalStockFailure.STORAGE_INCONSISTENT)
        if (id !in streamedOriginals) {
            streamedOriginals[id] = original
        }
    }

    /** Same-batch reuse returning the exact retained `RetainedOriginalV2.Streamed` wrapper
     * acquired on this active loan, so `checkDirectSources` can also run `requireNonstockSources`
     * without re-reading an already-completed streamed producer from SQLite. */
    internal suspend fun reusableBatchStreamedOriginal(id: OperationId): RetainedOriginalV2.Streamed? {
        localStockCheck(open)
        if (!batchRevalidation || !shareClosedDirectSources) return null
        val wrapper = streamedOriginals[id] ?: return null
        val original = reusableBatchOriginal(id) ?: return null
        val evidence = wrapper.evidence
        localStockCheck(evidence.identity == original.identity && evidence.journalHash == original.journalHash &&
            evidence.normalized == original.normalized && evidence.result == original.result,
            LocalStockFailure.STORAGE_INCONSISTENT)
        if (evidence !== original) {
            evidence.requireCurrentInLiteralBatch()
        }
        return wrapper
    }

    /** Reuse an already-completed, replay-backed original within the same active
     * `withCompletedProducerProof` literal-revalidation batch (`batchRevalidation &&
     * shareClosedDirectSources`). Still requires active-loan/batch root continuity
     * via `requireCurrentInLiteralBatch()` and records `replayedSources += id` so
     * `requireReplayedSources()` re-verifies every reused `journal_envelope` +
     * `journal_fragment_v2` byte against SQLite before the batch returns. */
    internal suspend fun reusableBatchOriginal(id: OperationId): RetainedStreamedCommand? {
        localStockCheck(open)
        if (!batchRevalidation || !shareClosedDirectSources) return null
        val retained = inspections[id] ?: return null
        if (retained.replayBytes == 0L) return null
        val previous = completed[id] ?: return null
        val original = retained.original
        localStockCheck(previous.identity == original.identity && previous.journalHash == original.journalHash &&
            previous.normalized == original.normalized && previous.result == original.result,
            LocalStockFailure.STORAGE_INCONSISTENT)
        inspections.remove(id)
        inspections[id] = retained
        original.requireCurrentInLiteralBatch()
        replayedSources += id
        return original
    }

    /** O(1) direct-source write verification against an already-closed replay-backed producer. */
    internal suspend fun requireDirectWritesFromReplay(
        original: RetainedStreamedCommand,
        sources: List<StreamedSourceObservationV2.Aggregate>,
    ): Boolean {
        localStockCheck(open)
        val id = original.identity.producer.operationId
        val inspection = inspections[id] ?: return false
        if (inspection.replayBytes == 0L) return false
        val selectedOriginal = inspection.original
        localStockCheck(selectedOriginal.identity == original.identity && selectedOriginal.journalHash == original.journalHash &&
            selectedOriginal.normalized == original.normalized && selectedOriginal.result == original.result,
            LocalStockFailure.STORAGE_INCONSISTENT)
        localStockCheck(sources.isNotEmpty() && sources.size <= 16)
        val selected = linkedMapOf<AggregateKey, StreamedSourceObservationV2.Aggregate>()
        for (source in sources) {
            val prior = selected.put(source.key, source)
            localStockCheck(prior == null || prior == source, LocalStockFailure.STORAGE_INCONSISTENT)
        }
        inspections.remove(id)
        inspections[id] = inspection
        val checked = inspection.requireDirectWritesFromReplay(selected)
        if (checked) {
            original.observeReadSite(RetainedOriginalReadSite.SOURCE_FRAMES_HIT)
            replayedSources += id
        }
        return checked
    }

    /** O(1) single-write verification against an already-closed replay-backed producer. */
    internal suspend fun requireOriginalWriteFromReplay(
        original: RetainedStreamedCommand,
        key: AggregateKey,
        generation: com.ukkera.pos.types.Revision,
        schema: String,
        payload: com.ukkera.pos.database.StoredBytes,
        digest: com.ukkera.pos.security.PayloadDigest,
    ): Boolean {
        localStockCheck(open)
        val id = original.identity.producer.operationId
        val inspection = inspections[id] ?: return false
        if (inspection.replayBytes == 0L) return false
        val selectedOriginal = inspection.original
        localStockCheck(selectedOriginal.identity == original.identity && selectedOriginal.journalHash == original.journalHash &&
            selectedOriginal.normalized == original.normalized && selectedOriginal.result == original.result,
            LocalStockFailure.STORAGE_INCONSISTENT)
        inspections.remove(id)
        inspections[id] = inspection
        val checked = inspection.requireOriginalWriteFromReplay(key, generation, schema, payload, digest)
        if (checked) {
            original.observeReadSite(RetainedOriginalReadSite.SOURCE_FRAMES_HIT)
            replayedSources += id
        }
        return checked
    }

    /** Repeat exact write/source selection on the already decoded full stream. A hit
     * is possible only after the installed producer and all its required nodes closed.
     * The inspection checks the active loan and exact stored root around every replay.
     * A miss or a stream over the replay budget uses the original full traversal. */
    suspend fun sourceFrames(original: RetainedStreamedCommand,
        consume: suspend (RetainedCommandFrameV2) -> Unit) {
        localStockCheck(open)
        val id = original.identity.producer.operationId
        val inspection = inspections[id]
        if (inspection == null || inspection.replayBytes == 0L) {
            original.observeReadSite(RetainedOriginalReadSite.SOURCE_FRAMES_MISS)
            original.frames(consume)
            return
        }
        val selected = inspection.original
        localStockCheck(selected.identity == original.identity && selected.journalHash == original.journalHash &&
            selected.normalized == original.normalized && selected.result == original.result,
            LocalStockFailure.STORAGE_INCONSISTENT)
        inspections.remove(id)
        inspections[id] = inspection
        original.observeReadSite(RetainedOriginalReadSite.SOURCE_FRAMES_HIT)
        inspection.frames(consume)
        replayedSources += id
    }

    /** Reuse a completed direct-source crosswalk in its enclosing operation or
     * one payment node. Different payment nodes have independent callbacks. */
    suspend fun requireDirectSources(original: RetainedStreamedCommand, paymentNodeReads: Boolean, verify: suspend () -> Unit) {
        localStockCheck(open)
        val id = original.identity.producer.operationId
        val previous = completed[id]
        if (!(shareClosedDirectSources || (visitingPaymentNode && paymentNodeReads)) || previous == null) {
            verify()
            return
        }
        localStockCheck(previous.identity == original.identity && previous.journalHash == original.journalHash &&
            previous.normalized == original.normalized && previous.result == original.result,
            LocalStockFailure.STORAGE_INCONSISTENT)
        if (id in closedDirectSources) {
            original.requireCurrent()
            replayedSources += id
        } else {
            verify()
            closedDirectSources += id
        }
    }

    suspend fun <T> withPaymentNode(use: suspend () -> T): T {
        localStockCheck(open && batchRevalidation && !shareClosedDirectSources &&
            !visitingPaymentNode && closedDirectSources.isEmpty())
        visitingPaymentNode = true
        try { return use() }
        finally {
            visitingPaymentNode = false
            closedDirectSources.clear()
        }
    }

    /** Drop literal replay only from a previously closed graph. Preserve the
     * completed identity, and settle any deferred full-fragment check before
     * dropping the replay which caused it. An active nested callback keeps its
     * reservation until it returns. The new node never takes extra capacity. */
    suspend fun releaseCompletedReplay(): Boolean {
        localStockCheck(open)
        val entry = inspections.entries.firstOrNull { it.value.canReleaseReplay } ?: return false
        if (entry.key in replayedSources) {
            entry.value.requireFreshTraversal()
            replayedSources.remove(entry.key)
        }
        entry.value.original.observeReadSite(RetainedOriginalReadSite.REPLAY_EVICTED)
        entry.value.releaseReplay()
        return true
    }

    /** Re-establish exact native fragments, ordering and EOF before the enclosing
     * operation can accept the result of any replay. An exact original already
     * established in a live literal batch shares that batch's mandatory close. */
    suspend fun requireReplayedSources() {
        localStockCheck(open)
        for (id in replayedSources) checkNotNull(inspections[id]).original.requireSameLiteralStreamInBatch()
        replayedSources.clear()
    }

    fun close() {
        open = false
        closedDirectSources.clear()
        if (ownsPool) pool.close()
    }
}

/** Retained inspection-replay memory envelope shared by one traversal or one protected read
 * scope. Exhaustion only selects the original per-access full traversal; it never refuses. */
internal class StockReplayBudget(private var remaining: Long = 32L * 1_024 * 1_024) {
    fun reserve(amount: Long): Boolean {
        localStockCheck(amount >= 0)
        if (amount > remaining) return false
        remaining -= amount
        return true
    }
    fun release(amount: Long) { localStockCheck(amount >= 0); remaining += amount }
}

/** Original-only facade for one protected scope, never a current-stock reader or grant. */
public class LocalStockOriginalRead internal constructor(
    private val repository: LocalStockRepository,
    private val owner: CommandReadView,
    private val relational: LocalStockRelationalRepository,
    private val batchRevalidation: Boolean = false,
    private val borrowedProof: StockReadProducerProof? = null,
) {
    private val proof = borrowedProof ?: StockReadProducerProof(relational, batchRevalidation = batchRevalidation)
    private var reader: LocalStockRelationalRead? = null
    private var open = true
    private var reading = false

    private suspend fun owningReader(): LocalStockRelationalRead {
        localStockCheck(open)
        return reader ?: relational.open(owner, active = false, producerProof = proof,
            paymentNodeReads = borrowedProof == null).also { reader = it }
    }

    internal suspend fun requireLoan() { owningReader() }

    internal suspend fun sharedCompletedPool(access: StockRelationalAccess, stock: LocalStockRepository): StockCompletedProducerPool? =
        if (open && batchRevalidation && repository === stock && owner.requireStockRelational() === access) proof.pool else null

    /** A second facade on the exact same original-read owner. Its own direct
     * source callbacks still run even during a payment node in the first
     * facade. Share only completed producer graphs and their closing checks. */
    public suspend fun <T> withSharedCompletedProducers(view: CommandReadView,
        consume: suspend (LocalStockOriginalRead) -> T): T {
        localStockCheck(open && !reading && batchRevalidation && borrowedProof == null && owner === view)
        val related = LocalStockOriginalRead(repository, owner, relational, batchRevalidation = true, borrowedProof = proof)
        try {
            val result = consume(related)
            related.completeBatch()
            return result
        } finally { related.close() }
    }

    /** All callbacks in this node capture dependencies for the same payment original.
     * Reuse follows exact original/typed closure and defers literal fragment revalidation
     * to the enclosing batch. Each selected current or historical row still rejoins. */
    public suspend fun <T> withPaymentNode(view: CommandReadView, use: suspend () -> T): T {
        localStockCheck(open && !reading && borrowedProof == null && owner === view)
        return proof.withPaymentNode(use)
    }

    /** Reopen the real original, match all identity/body fields and recheck its direct
     * sources. Only completed immutable proof may be shared on this exact core loan. */
    public suspend fun requireProducer(view: CommandReadView, stock: LocalStockRepository,
        original: RetainedStreamedCommand): LocalStockRelationalInspection =
        withReader(view, stock) { read -> read.requireOriginalProducer(original) }

    /** Match the exact writes of an already selected payment predecessor during its
     * genuine retained lookup. The installed producer and its direct sources still
     * close before the selected rows can satisfy a financial proof. */
    public suspend fun requirePaymentProducerWrites(view: CommandReadView, stock: LocalStockRepository,
        expected: RetainedStreamedCommand, rows: Map<AggregateKey, StreamedSourceObservationV2.Current>) {
        localStockCheck(rows.isNotEmpty() && rows.all { (key, row) -> key == row.key })
        val selected = ArrayList<RetainedCommandFrameV2.Write>()
        var collected = false
        val actual = qualifyPaymentOriginal(view, stock, expected.identity.producer.operationId, select = { frame ->
            collected = true
            if (frame is RetainedCommandFrameV2.Write && frame.value.key in rows) selected += frame
        }, before = {})
        localStockCheck(actual.identity == expected.identity && actual.journalHash == expected.journalHash &&
            actual.normalized == expected.normalized && actual.result == expected.result, LocalStockFailure.STORAGE_INCONSISTENT)
        val found = mutableSetOf<AggregateKey>()
        fun match(frame: RetainedCommandFrameV2) {
            val write = (frame as? RetainedCommandFrameV2.Write)?.value ?: return
            val expectedRow = rows[write.key] ?: return
            localStockCheck(found.add(write.key), LocalStockFailure.STORAGE_INCONSISTENT)
            requireSameWrite(write, expectedRow.key, expectedRow.generation, expectedRow.schema, expectedRow.payload, expectedRow.payloadHash)
        }
        if (collected) selected.forEach(::match) else actual.frames { match(it) }
        localStockCheck(found == rows.keys, LocalStockFailure.STORAGE_INCONSISTENT)
    }

    /** The selection and the complete producer proof use the same actual retained read. */
    internal suspend fun qualifyPaymentOriginal(view: CommandReadView, stock: LocalStockRepository,
        operationId: OperationId, select: (RetainedCommandFrameV2) -> Unit,
        before: (RetainedStreamedCommand) -> Unit): RetainedStreamedCommand =
        withReader(view, stock) { read ->
            read.requireQualifiedSelectedOriginal(operationId, select, before)
        }

    private suspend fun <T> withReader(view: CommandReadView, stock: LocalStockRepository,
        use: suspend (LocalStockRelationalRead) -> T): T {
        localStockCheck(open && !reading && stock === repository)
        reading = true
        try {
            val read = owningReader()
            localStockCheck(view.requireStockRelational() === read.access)
            val qualified = if (batchRevalidation) {
                read.access.originals.withLiteralRevalidationBatch { use(read) }
            } else use(read)
            if (!batchRevalidation) proof.requireReplayedSources()
            localStockCheck(open)
            return qualified
        }
        finally { reading = false }
    }

    /** Re-establish the literal fragments used since the previous check before an
     * enclosing proof returns. The owning scope also checks any final reads. */
    public suspend fun completeBatch() {
        localStockCheck(open && !reading && batchRevalidation)
        proof.requireReplayedSources()
    }

    internal fun close() {
        open = false
        reader = null
        if (borrowedProof == null) proof.close()
    }
}

/**
 * Read facade confined by the actual core loan on EVERY access. No adapter-owned validation
 * cache survives invalidation/exit: each original is traversed on the active loan. One explicit
 * protected stock read may share already-complete immutable producer proof; it retains no
 * current-row, claim, range or selected-write result and clears every entry before returning.
 */
public class LocalStockRelationalRead internal constructor(
    private val repository: LocalStockRelationalRepository,
    internal val view: CommandReadView,
    internal val access: StockRelationalAccess,
    internal val sink: StreamedCommandSink?,
    producerProof: StockReadProducerProof? = null,
    private val paymentNodeReads: Boolean = true,
) {
    public val scope: BranchScope get() = view.scope
    private var stockReadProducerProof: StockReadProducerProof? = producerProof

    /** Reuse completed immutable producers only within this reader's active loan. Every
     * current observation and selected original write is still checked by its normal reader. */
    public suspend fun <T> withCompletedProducerProof(block: suspend () -> T): T {
        localStockCheck(stockReadProducerProof == null)
        val borrowedPool = (view as? RelationalStockOriginalReadCarrier)?.relationalStockOriginals
            ?.sharedCompletedPool(access, repository.facade)
        val proof = if (borrowedPool != null) {
            StockReadProducerProof(repository, shareClosedDirectSources = true, batchRevalidation = true,
                pool = borrowedPool, ownsPool = false)
        } else {
            StockReadProducerProof(repository, shareClosedDirectSources = true, batchRevalidation = true)
        }
        stockReadProducerProof = proof
        try {
            return access.originals.withLiteralRevalidationBatch {
                val result = block()
                proof.requireReplayedSources()
                result
            }
        } finally { stockReadProducerProof = null; proof.close() }
    }

    private suspend fun sourceFrames(original: RetainedStreamedCommand,
        consume: suspend (RetainedCommandFrameV2) -> Unit) {
        val proof = stockReadProducerProof
        if (proof == null) original.frames(consume) else proof.sourceFrames(original, consume)
    }

    private suspend fun requireCompleteProducer(original: RetainedStreamedCommand) {
        val proof = stockReadProducerProof
        if (proof == null) repository.requireComplete(original) else proof.requireComplete(original)
    }

    /** Read-only alias sink for the bounded payment reader; never an acceptance predicate. */
    internal var paymentResourceObserver: (suspend (RecoveryResourceKey) -> Unit)? = null

    internal suspend fun requireActivated() { requireNormalizedStockCurrent(this) }

    /** Scalar current stock generation, not catalog revision. Null is only an actual new SKU
     * identity after permanent-claim agreement, never a fabricated zero stocked quantity. */
    public suspend fun itemVersion(skuId: DomainId): LocalStockItemVersion {
        val row = record(LocalStockRelationalProfileV2.itemKey(skuId))
        localStockCheck(claim(LocalStockStoreProfile.itemClaim(skuId)) == row?.key?.id)
        localStockCheck(row == null || row.body is StockRelationalBody.Item)
        return LocalStockItemVersion(skuId, row?.generation)
    }

    public suspend fun position(key: StockPositionKey): StockPosition? {
        val row = record(LocalStockRelationalProfileV2.positionKey(key)) ?: return null
        val position = (row.body as? StockRelationalBody.Position)?.value ?: inconsistentStock()
        requireRelationalStockSerialPosition(this, repository.facade, position, row)
        return position
    }

    public suspend fun pool(key: StockPoolKey): InventoryPoolProjection? =
        record(LocalStockRelationalProfileV2.poolKey(key))?.let { (it.body as? StockRelationalBody.Pool)?.value ?: inconsistentStock() }

    public suspend fun reservation(id: DomainId): InventoryReservationHeader? =
        reservationWithMembers(id, { _, _ -> }, { })

    /**
     * One actual header and complete member range on this loan. Consumers see checked members,
     * but only normal return proves both terminal counts. No proof or row cache is retained.
     */
    public suspend fun reservationWithMembers(id: DomainId,
        allocation: suspend (InventoryReservationHeader, InventoryAllocationRecord) -> Unit,
        hold: suspend (InventoryHoldRecord) -> Unit): InventoryReservationHeader? {
        val source = reservationRecord(id) ?: return null
        val header = (source.body as StockRelationalBody.Reservation).value
        reservationMembers(source, { allocation(header, it) }, hold)
        return header
    }

    public suspend fun issue(id: DomainId): LocalStockIssueHeader? {
        val record = record(LocalStockRelationalProfileV2.issueKey(id)) ?: return null
        val issue = (record.body as? StockRelationalBody.Issue)?.value ?: inconsistentStock()
        localStockCheck(claim(LocalStockStoreProfile.sourceClaim(id)) == id, LocalStockFailure.STORAGE_INCONSISTENT)
        var count = 0L
        var total = com.ukkera.pos.types.Money(issue.originalValue.currency, 0)
        issueAllocations(id) { slice -> count = stockCheckedAdd(count, 1); total += slice.originalValue }
        localStockCheck(count == issue.allocationCount && total == issue.originalValue, LocalStockFailure.STORAGE_INCONSISTENT)
        if (issue.purpose == com.ukkera.pos.inventory.ValueIssuePurpose.RETAIL)
            requireStockRetailIssueHistory(stockHistoryAccess(this), id)
        return issue
    }

    /** Held settled-writer cut only, inside this same active ordinary Return preparation cut. */
    public suspend fun selectsSettledRetailReturnIssue(): Boolean = access.requireReturnIssueCut()

    /**
     * Held settled-writer cut for an ordinary Return pre-check: the authenticated header, its
     * exact latest writer, the genuine first paid Collection and each present selected slice at
     * the cut, without replaying earlier restorations. Null only when the header or every
     * selected slice is absent; the caller then runs its unchanged full-history read, which can
     * only refuse there and keeps its exact reason. A cut that does not close always fails.
     */
    public suspend fun settledRetailReturnIssue(issueId: DomainId,
        allocationIds: List<DomainId>): LocalStockSettledRetailReturnIssue? {
        localStockCheck(access.requireReturnIssueCut(), LocalStockFailure.PRODUCER_UNAVAILABLE)
        localStockCheck(allocationIds.isNotEmpty() && allocationIds.size <= LocalStockRelationalProfileV2.MAX_RETAIL_RETURN_SELECTIONS &&
            allocationIds.distinct().size == allocationIds.size)
        record(LocalStockRelationalProfileV2.issueKey(issueId)) ?: return null
        val rows = allocationIds.sortedBy { it.value }.mapNotNull { record(LocalStockRelationalProfileV2.issueSliceKey(issueId, it)) }
        if (rows.isEmpty()) return null
        val anchor = (rows.first().body as? StockRelationalBody.IssueSlice)?.value ?: inconsistentStock()
        val cutAccess = stockRetailIssueCutAccess(this)
        val cut = requireStockRetailIssueCut(cutAccess, issueId, anchor.allocation.allocationId)
        return LocalStockSettledRetailReturnIssue(cut.header, cut.first,
            rows.map { requireStockRetailSliceCut(cutAccess, it, issueId) })
    }

    /** Immutable first issue producer, not the later kitchen acknowledgement row producer. */
    public suspend fun issueOriginal(id: DomainId): LocalStockIssueOriginal? {
        val current = issue(id) ?: return null
        var producer: com.ukkera.pos.database.StreamedProducerIdentityV2? = null
        query(StockQueryV2.IssueValues(id)) { index ->
            val row = record(index.identity.key) ?: inconsistentStock()
            val event = row.body as? StockRelationalBody.ValueEvent
            if (event?.event == StockValueEventKind.ISSUE) {
                localStockCheck(event.issueId == id && event.sourceId == id && row.generation == com.ukkera.pos.types.Revision(1) && row.previous == null &&
                    (producer == null || producer == row.producer), LocalStockFailure.STORAGE_INCONSISTENT)
                producer = row.producer
            }
        }
        val selected = producer ?: inconsistentStock()
        val first = if (current.purpose == com.ukkera.pos.inventory.ValueIssuePurpose.RETAIL &&
            access.requireReturnPreparationCut()) retainedStockOriginal(selected.operationId)
        else original(selected.operationId)
        localStockCheck(first.identity.producer == selected)
        return stockIssueOriginal(first, id, current)
    }

    public suspend fun allocations(reservationId: DomainId, consume: suspend (InventoryAllocationRecord) -> Unit) {
        reservationMembers(reservationId, consume, { })
    }

    /** Complete actual per-reservation reasons, with both member counts and permanent claims checked. */
    public suspend fun holds(reservationId: DomainId, consume: suspend (InventoryHoldRecord) -> Unit) {
        reservationMembers(reservationId, { }, consume)
    }

    private suspend fun reservationMembers(reservationId: DomainId,
        allocation: suspend (InventoryAllocationRecord) -> Unit, hold: suspend (InventoryHoldRecord) -> Unit) {
        val source = reservationRecord(reservationId) ?: missingStock()
        reservationMembers(source, allocation, hold)
    }

    private suspend fun reservationMembers(source: StockRelationalRecordV2,
        allocation: suspend (InventoryAllocationRecord) -> Unit, hold: suspend (InventoryHoldRecord) -> Unit) {
        val header = (source.body as StockRelationalBody.Reservation).value
        val reservationId = header.id
        var allocations = 0L; var holds = 0L
        query(StockQueryV2.ReservationMembers(reservationId)) { index ->
            val record = record(index.identity.key) ?: inconsistentStock()
            when (val body = record.body) {
                is StockRelationalBody.Allocation -> {
                    requireAllocation(source.body, body.value)
                    allocations = stockCheckedAdd(allocations, 1); allocation(body.value)
                }
                is StockRelationalBody.Hold -> {
                    localStockCheck(body.value.reservationId == reservationId, LocalStockFailure.STORAGE_INCONSISTENT)
                    holds = stockCheckedAdd(holds, 1); hold(body.value)
                }
                else -> inconsistentStock()
            }
        }
        localStockCheck(allocations == header.allocationCount && holds == header.holdCount, LocalStockFailure.STORAGE_INCONSISTENT)
    }

    public suspend fun issueAllocations(issueId: DomainId, consume: suspend (InventoryIssueSlice) -> Unit) {
        query(StockQueryV2.IssueValues(issueId)) { index ->
            val record = record(index.identity.key) ?: inconsistentStock()
            when (val body = record.body) {
                is StockRelationalBody.IssueSlice -> {
                    localStockCheck(body.value.issueId == issueId, LocalStockFailure.STORAGE_INCONSISTENT)
                    consume(body.value)
                }
                is StockRelationalBody.ValueEvent -> {
                    localStockCheck(body.issueId == issueId)
                    if (body.event == StockValueEventKind.RESTORE)
                        localStockCheck(claim(LocalStockStoreProfile.sourceClaim(body.sourceId)) == body.sourceId)
                }
                is StockRelationalBody.ValueSlice -> localStockCheck(body.issueId == issueId)
                else -> inconsistentStock()
            }
        }
    }

    internal suspend fun paymentReservation(id: DomainId): LocalStockPaymentCut {
        val source = reservationRecord(id) ?: missingStock()
        val header = (source.body as StockRelationalBody.Reservation).value
        val allocations = linkedMapOf<DomainId, InventoryAllocationRecord>()
        val own = linkedMapOf<StockPositionKey, Quantity>()
        reservationMembers(source, { record ->
            val allocation = record.allocation
            localStockCheck(allocations.put(allocation.allocationId, record) == null)
            own[allocation.position] = own[allocation.position]?.plus(allocation.quantity) ?: allocation.quantity
        }, { })
        // Both member counts and each permanent claim were checked by the
        // normally completed reservation range above. Keep its exact selection
        // only for the position ranges of this same protected read.
        val selected = SelectedReservationMembers(source, allocations)
        val positions = linkedMapOf<StockPositionKey, Pair<InventoryPositionAvailability, Quantity>>()
        for ((position, quantity) in own) positions[position] = availability(position, selected) to quantity
        val items = own.keys.map { it.pool.skuId }.distinct().sortedBy { it.value }.map { itemVersion(it) }
        localStockCheck(items.all { it.storageRevision != null })
        return LocalStockPaymentCut(header, allocations.values.toList(), items, positions)
    }

    private class SelectedReservationMembers(val source: StockRelationalRecordV2,
        val allocations: Map<DomainId, InventoryAllocationRecord>)

    public suspend fun availability(position: StockPositionKey): InventoryPositionAvailability = availability(position, null)

    private suspend fun availability(position: StockPositionKey,
        selected: SelectedReservationMembers?): InventoryPositionAvailability {
        val current = position(position) ?: missingStock()
        return InventoryRelationalPlanner.availability(current, InventoryMembershipStream { consume ->
            positionMembers(position, selected) { header, allocation -> consume(header, allocation) }
        })
    }

    internal suspend fun positionMembers(position: StockPositionKey,
        consume: suspend (InventoryReservationHeader, InventoryAllocationRecord) -> Unit) =
        positionMembers(position, null, consume)

    /** Complete still-reserving membership at this exact position and owner snapshot.
     * Issued or released history remains in the old immutable PositionMembers selector. */
    private suspend fun positionMembers(position: StockPositionKey, selected: SelectedReservationMembers?,
        consume: suspend (InventoryReservationHeader, InventoryAllocationRecord) -> Unit) {
        query(StockQueryV2.ReservingPositionMembers(LocalStockRelationalProfileV2.positionKey(position).id)) { index ->
            val row = record(index.identity.key) ?: inconsistentStock()
            when (val body = row.body) {
                is StockRelationalBody.Allocation -> {
                    localStockCheck(body.value.allocation.position == position, LocalStockFailure.STORAGE_INCONSISTENT)
                    val reservation = reservationRecord(body.value.reservationId) ?: inconsistentStock()
                    val header = (reservation.body as StockRelationalBody.Reservation).value
                    localStockCheck(header.retainsStockClaim, LocalStockFailure.STORAGE_INCONSISTENT)
                    requireAllocation(reservation.body, body.value)
                    if (selected?.source?.key == reservation.key) {
                        // The fresh position member, reservation and claim reads above
                        // must still match the exact complete selected reservation.
                        val earlier = selected.source
                        localStockCheck(earlier.generation == reservation.generation && earlier.schema == reservation.schema &&
                            earlier.digest == reservation.digest && earlier.payload == reservation.payload &&
                            selected.allocations[body.value.allocation.allocationId] == body.value,
                            LocalStockFailure.STORAGE_INCONSISTENT)
                    } else {
                        // Prove every competing reservation's complete membership.
                        requireMembership(header)
                    }
                    consume(header, body.value)
                }
                is StockRelationalBody.Hold -> localStockCheck(body.value.hold.position == position)
                else -> inconsistentStock()
            }
        }
    }

    internal suspend fun reservationRecord(id: DomainId): StockRelationalRecordV2? {
        val record = record(LocalStockRelationalProfileV2.reservationKey(id))
        val owner = claim(LocalStockStoreProfile.reservationClaim(id))
        localStockCheck(if (record == null) owner == null else owner == id && record.body is StockRelationalBody.Reservation,
            LocalStockFailure.STORAGE_INCONSISTENT)
        return record
    }

    private suspend fun requireMembership(header: InventoryReservationHeader) { allocations(header.id) { /* Complete iteration, no favorable subset. */ } }

    private suspend fun requireAllocation(reservation: StockRelationalBody, value: InventoryAllocationRecord) {
        val header = reservation as? StockRelationalBody.Reservation ?: inconsistentStock()
        localStockCheck(value.reservationId == header.value.id && value.allocation.allocationId == LocalStockRelationalProfileV2.allocationId(
            header.allocationSetId, header.allocationSetRevision, value.allocation.lineId, value.allocation.position) &&
            claim(LocalStockStoreProfile.allocationClaim(value.allocation.allocationId)) == value.reservationId, LocalStockFailure.STORAGE_INCONSISTENT)
    }

    internal suspend fun query(query: StockQueryV2, consume: suspend (StockIndexRecordV2) -> Unit) {
        val output = sink
        if (output != null) { output.stockRange(access, query, consume); return }
        access.completeRange(query, consume)
    }

    internal suspend fun all(kind: String, consume: suspend (StockRelationalRecordV2) -> Unit) {
        var after: DomainId? = null
        while (true) {
            val page = access.keys(kind, after)
            for (key in page) { consume(record(key) ?: inconsistentStock()); after = key.id }
            // A full page requires the next request, including an explicit empty terminal page.
            if (page.size < 128) return
        }
    }

    internal suspend fun claim(key: ClaimKey): DomainId? {
        val owner = access.claim(key)
        sink?.source(StreamedSourceObservationV2.Claim(key, owner))
        return owner
    }

    internal suspend fun record(key: AggregateKey): StockRelationalRecordV2? {
        val row = access.aggregate(key) ?: return null
        val value = LocalStockRelationalCodecV2.decode(scope, row)
        if (!access.hasVerifiedCheckoutPoint(key)) {
            val original = if (key.kind != StockRelationalKindsV2.ACTIVATION &&
                (access.requireReturnPreparationCut() || access.requireDirectReceivingPlanCut()))
                retainedStockOriginal(value.producer.operationId)
            else original(value.producer.operationId)
            localStockCheck(original.identity.producer == value.producer, LocalStockFailure.STORAGE_INCONSISTENT)
            if (stockReadProducerProof?.requireOriginalWriteFromReplay(original, value.key, value.generation, value.schema, value.payload, value.digest) != true) {
                requireOriginalWrite(value.key, value.generation, value.schema, value.payload, value.digest) { consume ->
                    sourceFrames(original, consume)
                }
            }
        }
        sink?.source(StreamedSourceObservationV2.Aggregate(value.key, value.generation, value.schema, value.payload, value.digest, value.producer))
        resources(value)
        return value
    }

    /** Ordinary row readers also retain the CLOSED graph only through their own direct-source
     * pass. An enclosing projection keeps its existing scope; otherwise this call owns/clears
     * one in finally. Actual original lookups, selected writes and current reads are unchanged. */
    internal suspend fun original(operationId: OperationId): RetainedStreamedCommand =
        if (stockReadProducerProof == null) withCompletedProducerProof { qualifiedOriginal(operationId) }
        else qualifiedOriginal(operationId)

    internal suspend fun retainedStockOriginal(operationId: OperationId): RetainedStreamedCommand =
        (access.originals.read(operationId) as? RetainedOriginalV2.Streamed)?.evidence ?: unavailableProducer()

    private suspend fun qualifiedOriginal(operationId: OperationId): RetainedStreamedCommand {
        val reused = stockReadProducerProof?.reusableBatchOriginal(operationId)
        if (reused != null) {
            requireCompleteProducer(reused)
            requireDirectSources(reused)
            return reused
        }
        val raw = access.originals.read(operationId) as? RetainedOriginalV2.Streamed ?: unavailableProducer()
        val value = raw.evidence
        requireCompleteProducer(value)
        stockReadProducerProof?.rememberStreamedOriginal(raw)
        requireDirectSources(value)
        return value
    }

    internal suspend fun requireQualifiedSelectedOriginal(operationId: OperationId,
        select: (RetainedCommandFrameV2) -> Unit,
        before: (RetainedStreamedCommand) -> Unit): RetainedStreamedCommand {
        val raw = access.originals.readSelectingVerifiedFrames(operationId, select) as? RetainedOriginalV2.Streamed
            ?: unavailableProducer()
        val value = raw.evidence
        before(value)
        requireCompleteProducer(value)
        stockReadProducerProof?.rememberStreamedOriginal(raw)
        requireDirectSources(value)
        return value
    }

    /** Same original and direct-source qualification as original(), retaining the exact root
     * inspection. Its one-call scope shares only normally completed immutable ancestors;
     * actual direct sources and selected writes are still read/compared before scope exit.
     * It is literal projection DATA, never current authority or a supplied producer pass. */
    internal suspend fun originalWithInspection(operationId: OperationId): Pair<RetainedStreamedCommand, LocalStockRelationalInspection> =
        if (stockReadProducerProof == null) withCompletedProducerProof { inspectedOriginal(operationId) }
        else inspectedOriginal(operationId)

    private suspend fun inspectedOriginal(operationId: OperationId): Pair<RetainedStreamedCommand, LocalStockRelationalInspection> {
        val raw = access.originals.read(operationId) as? RetainedOriginalV2.Streamed ?: unavailableProducer()
        val value = raw.evidence
        val inspection = checkNotNull(stockReadProducerProof).inspectComplete(value)
        stockReadProducerProof?.rememberStreamedOriginal(raw)
        requireDirectSources(value)
        return value to inspection
    }

    public suspend fun requireOriginalProducer(original: RetainedStreamedCommand): LocalStockRelationalInspection {
        val (actual, inspection) = originalWithInspection(original.identity.producer.operationId)
        localStockCheck(actual.identity == original.identity && actual.journalHash == original.journalHash &&
            actual.normalized == original.normalized && actual.result == original.result, LocalStockFailure.STORAGE_INCONSISTENT)
        return inspection
    }

    /** One genuine predecessor hop, processed in bounded batches of actual source
     * frames. Equal complete producer identities share one read/qualification inside
     * each batch; every selected literal write is still matched exactly once. No
     * source or proof survives this call, and no command-wide row cap is imposed. */
    private suspend fun requireDirectSources(original: RetainedStreamedCommand) {
        val proof = stockReadProducerProof
        if (proof == null) checkDirectSources(original)
        else proof.requireDirectSources(original, paymentNodeReads) { checkDirectSources(original) }
    }

    private suspend fun checkDirectSources(original: RetainedStreamedCommand) {
        val sources = mutableListOf<StreamedSourceObservationV2.Aggregate>()
        var bytes = 0L
        suspend fun flush() {
            if (sources.isNotEmpty()) original.observeReadSite(RetainedOriginalReadSite.DIRECT_SOURCE_BATCH)
            for ((identity, selected) in sources.groupBy { it.producer }) {
                localStockCheck(identity.operationId != original.identity.producer.operationId,
                    LocalStockFailure.STORAGE_INCONSISTENT)
                fun legacyStockKind(source: StreamedSourceObservationV2.Aggregate): Boolean =
                    source.key.kind in LocalStockStoreProfile.inventoryKinds || source.key.kind in setOf(
                        LocalStockStoreProfile.RECEIPT_DOCUMENT, LocalStockStoreProfile.ALLOWANCE, LocalStockStoreProfile.INSPECTION,
                        LocalStockStoreProfile.COUNT_DOCUMENT, LocalStockStoreProfile.TRANSFER_DOCUMENT,
                        LocalStockStoreProfile.INTER_BRANCH_ROUTE_DOCUMENT, LocalStockStoreProfile.INTER_BRANCH_TRANSFER_DOCUMENT)
                val otherSources = selected.filter { it.key.kind !in StockRelationalKindsV2.all && !legacyStockKind(it) }
                val reusedWrapper = if (otherSources.isEmpty()) null else stockReadProducerProof?.reusableBatchStreamedOriginal(identity.operationId)
                val reused = if (otherSources.isEmpty()) stockReadProducerProof?.reusableBatchOriginal(identity.operationId) else reusedWrapper?.evidence
                if (reused != null) {
                    localStockCheck(reused.identity.scope == scope && reused.identity.producer == identity &&
                        (reused.identity.assignmentId != original.identity.assignmentId || reused.identity.authorityEpoch != original.identity.authorityEpoch ||
                            reused.identity.sequence < original.identity.sequence), LocalStockFailure.STORAGE_INCONSISTENT)
                    if (stockReadProducerProof?.requireDirectWritesFromReplay(reused, selected) != true) {
                        requireDirectOriginalWrites(selected) { consume -> sourceFrames(reused, consume) }
                    }
                    // Complete normalized stock + commerce qualification stays mandatory.
                    requireCompleteProducer(reused)
                    if (otherSources.isNotEmpty()) {
                        repository.requireNonstockSources(view, original, checkNotNull(reusedWrapper), otherSources)
                    }
                    continue
                }
                val keys = selected.mapTo(mutableSetOf()) { it.key }
                val literalWrites = mutableListOf<RetainedCommandFrameV2.Write>()
                var completeSelection = false
                original.observeReadSite(RetainedOriginalReadSite.DIRECT_PRODUCER_READ)
                val producer = access.originals.readSelectingVerifiedFrames(identity.operationId) { frame ->
                    completeSelection = true
                    if (frame is RetainedCommandFrameV2.Write && frame.value.key in keys) literalWrites += frame
                } ?: unavailableProducer()
                when (producer) {
                    is RetainedOriginalV2.Streamed -> {
                        val old = producer.evidence
                        localStockCheck(old.identity.scope == scope && old.identity.producer == identity &&
                            (old.identity.assignmentId != original.identity.assignmentId || old.identity.authorityEpoch != original.identity.authorityEpoch ||
                                old.identity.sequence < original.identity.sequence), LocalStockFailure.STORAGE_INCONSISTENT)
                        if (completeSelection) {
                            requireDirectOriginalWrites(selected) { consume -> for (frame in literalWrites) consume(frame) }
                        } else if (stockReadProducerProof?.requireDirectWritesFromReplay(old, selected) != true) {
                            requireDirectOriginalWrites(selected) { consume -> sourceFrames(old, consume) }
                        }
                        // Complete normalized stock + commerce qualification stays mandatory.
                        requireCompleteProducer(old)
                        stockReadProducerProof?.rememberStreamedOriginal(producer)
                    }
                    is RetainedOriginalV2.Legacy -> {
                        val old = producer.evidence
                        localStockCheck(old.scope == scope && old.committed && old.operationId == identity.operationId && old.command == identity.command &&
                            old.originalActorId == identity.originalActorId && old.semanticDigest == identity.semanticDigest &&
                            (old.assignmentId != original.identity.assignmentId || old.authorityEpoch != original.identity.authorityEpoch ||
                                old.sequence < original.identity.sequence), LocalStockFailure.STORAGE_INCONSISTENT)
                        for (source in selected) {
                            val write = old.aggregateWrites.singleOrNull { it.key == source.key } ?: inconsistentStock()
                            requireSameWrite(write, source.key, source.generation, source.schema, source.payload, source.payloadHash)
                            localStockCheck(source.key.kind !in StockRelationalKindsV2.all, LocalStockFailure.STORAGE_INCONSISTENT)
                        }
                        if (selected.any(::legacyStockKind)) repository.facade.requireProducer(view, old)
                    }
                }
                repository.requireNonstockSources(view, original, producer, otherSources)
            }
            sources.clear(); bytes = 0L
        }
        sourceFrames(original) { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Aggregate ?: return@sourceFrames
            // Oversized single frames keep their existing envelope rather than becoming
            // an artificial row refusal; the following frame first drains that singleton.
            val size = source.payload.size.toLong()
            if (sources.isNotEmpty() && (sources.size == 16 || bytes + size > 1_048_576L)) flush()
            sources += source; bytes += size
        }
        flush()
    }

    internal suspend fun resources(record: StockRelationalRecordV2) = resources(record.key, record.body)

    internal suspend fun resources(key: AggregateKey, body: StockRelationalBody) {
        val output = sink
        val observer = paymentResourceObserver
        if (output == null && observer == null) return
        stockResourceAliases(key, body) { output?.resource(it); observer?.invoke(it) }
    }
}

/** A finite batch may repeat an identical source observation. Its producer still
 * has exactly one matching write per selected key; contradictory observations,
 * missing writes and duplicate producer writes all refuse. */
internal suspend fun requireDirectOriginalWrites(sources: List<StreamedSourceObservationV2.Aggregate>,
    frames: suspend (suspend (RetainedCommandFrameV2) -> Unit) -> Unit) {
    localStockCheck(sources.isNotEmpty() && sources.size <= 16)
    val selected = linkedMapOf<AggregateKey, StreamedSourceObservationV2.Aggregate>()
    for (source in sources) {
        val prior = selected.put(source.key, source)
        localStockCheck(prior == null || prior == source, LocalStockFailure.STORAGE_INCONSISTENT)
    }
    val found = mutableSetOf<AggregateKey>()
    frames { frame ->
        val write = (frame as? RetainedCommandFrameV2.Write)?.value ?: return@frames
        val source = selected[write.key] ?: return@frames
        localStockCheck(found.add(write.key), LocalStockFailure.STORAGE_INCONSISTENT)
        requireSameWrite(write, source.key, source.generation, source.schema, source.payload, source.payloadHash)
    }
    localStockCheck(found == selected.keys, LocalStockFailure.STORAGE_INCONSISTENT)
}

internal suspend fun requireOriginalWrite(original: RetainedStreamedCommand, key: AggregateKey, generation: com.ukkera.pos.types.Revision,
    schema: String, payload: com.ukkera.pos.database.StoredBytes, digest: com.ukkera.pos.security.PayloadDigest) =
    requireOriginalWrite(key, generation, schema, payload, digest) { consume -> original.frames(consume) }

private suspend fun requireOriginalWrite(key: AggregateKey, generation: com.ukkera.pos.types.Revision, schema: String,
    payload: com.ukkera.pos.database.StoredBytes, digest: com.ukkera.pos.security.PayloadDigest,
    frames: suspend (suspend (RetainedCommandFrameV2) -> Unit) -> Unit) {
    var found = false
    frames { frame ->
        val write = (frame as? RetainedCommandFrameV2.Write)?.value ?: return@frames
        if (write.key == key) { localStockCheck(!found); requireSameWrite(write, key, generation, schema, payload, digest); found = true }
    }
    localStockCheck(found, LocalStockFailure.STORAGE_INCONSISTENT)
}

internal fun requireSameWrite(write: RetainedAggregateWrite, key: AggregateKey, generation: com.ukkera.pos.types.Revision, schema: String,
    payload: com.ukkera.pos.database.StoredBytes, digest: com.ukkera.pos.security.PayloadDigest) {
    localStockCheck(write.key == key && write.storageGeneration == generation && write.schema == schema && write.payload == payload && write.payloadDigest == digest,
        LocalStockFailure.STORAGE_INCONSISTENT)
}
internal fun missingStock(): Nothing = throw LocalStockRejected(LocalStockFailure.STOCK_MISSING)
internal fun inconsistentStock(): Nothing = throw LocalStockRejected(LocalStockFailure.STORAGE_INCONSISTENT)
internal fun unavailableProducer(): Nothing = throw LocalStockRejected(LocalStockFailure.PRODUCER_UNAVAILABLE)

/** Canonical row-derived alias union, emitted as a stream rather than a whole-stock Set. */
internal suspend fun stockResourceAliases(key: AggregateKey, body: StockRelationalBody,
    consume: suspend (RecoveryResourceKey) -> Unit) {
    suspend fun add(kind: RecoveryResourceKind, id: DomainId) { consume(RecoveryResourceKey(kind, id)) }
    suspend fun pool(key: StockPoolKey) {
        add(RecoveryResourceKind.STOCK, key.skuId); add(RecoveryResourceKind.STOCK, key.warehouseId)
        add(RecoveryResourceKind.STOCK, LocalStockRelationalProfileV2.poolKey(key).id)
    }
    suspend fun position(value: StockPositionKey) {
        pool(value.pool); add(RecoveryResourceKind.STOCK, LocalStockRelationalProfileV2.positionKey(value).id)
        value.lotId?.let { add(RecoveryResourceKind.STOCK, it) }; value.serialId?.let { add(RecoveryResourceKind.STOCK, it) }
    }
    suspend fun binding(value: com.ukkera.pos.inventory.CollectionBinding) {
        add(RecoveryResourceKind.ORDER_CUSTODY, value.orderId); add(RecoveryResourceKind.ORDER_CUSTODY, value.collectionId)
        add(RecoveryResourceKind.AUTHORIZATION, value.originalActorId)
    }
    add(RecoveryResourceKind.STOCK, key.id)
    when (body) {
        is StockRelationalBody.Item -> Unit
        is StockRelationalBody.Position -> { position(body.value.key); body.value.serialRegistrationId?.let { add(RecoveryResourceKind.AUTHORIZATION, it) } }
        is StockRelationalBody.Pool -> pool(body.value.key)
        is StockRelationalBody.Reservation -> binding(body.value.binding)
        is StockRelationalBody.Allocation -> { position(body.value.allocation.position); add(RecoveryResourceKind.STOCK, body.value.reservationId) }
        is StockRelationalBody.Hold -> { body.value.hold.position?.let { position(it) }; add(RecoveryResourceKind.STOCK, body.value.reservationId) }
        is StockRelationalBody.Issue -> {
            binding(body.value.binding); add(RecoveryResourceKind.STOCK, body.value.reservationId)
            body.value.recipeSnapshotId?.let { add(RecoveryResourceKind.KITCHEN_CUSTODY, it) }
            body.value.requiredStationIds.forEach { add(RecoveryResourceKind.KITCHEN_CUSTODY, it) }
        }
        is StockRelationalBody.IssueSlice -> { position(body.value.allocation.position); add(RecoveryResourceKind.STOCK, body.value.issueId) }
        is StockRelationalBody.ValueEvent -> {
            pool(body.pool); add(RecoveryResourceKind.STOCK, body.sourceId); body.issueId?.let { add(RecoveryResourceKind.STOCK, it) }
        }
        is StockRelationalBody.ValueSlice -> {
            pool(body.pool); add(RecoveryResourceKind.STOCK, body.sourceId); add(RecoveryResourceKind.STOCK, body.eventId)
            body.issueId?.let { add(RecoveryResourceKind.STOCK, it) }
        }
        is StockRelationalBody.ValueTarget -> { pool(body.pool); add(RecoveryResourceKind.STOCK, body.sourceId); add(RecoveryResourceKind.STOCK, body.originalEventId) }
        is StockRelationalBody.TransferEdge -> { pool(body.pool); pool(body.linkedPool); add(RecoveryResourceKind.STOCK, body.sourceId); add(RecoveryResourceKind.STOCK, body.linkedEventId) }
        is StockRelationalBody.Posting, is StockRelationalBody.Activation -> Unit
    }
}
