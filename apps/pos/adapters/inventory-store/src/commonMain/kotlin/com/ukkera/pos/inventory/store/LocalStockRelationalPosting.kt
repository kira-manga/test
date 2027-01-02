package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable

/** Uncommitted draft records share the owner's TEMP connection; never a second stock store. */
internal class StockPostingBuilder(
    val read: LocalStockRelationalRead,
    val context: CommandContext,
    val sink: StreamedCommandSink,
) {
    private var finished = false
    private var deadline: UtcInstant? = null
    /** Held settled-writer cut selected by this Return's own preparation; see restoreStockRetailReturn. */
    var settledRetailIssue: StockRetailIssueCut? = null
        private set

    fun selectSettledRetailIssue(cut: StockRetailIssueCut) {
        localStockCheck(!finished && settledRetailIssue == null && context.key == LocalStockRelationalProfileV2.RETURN_COMMAND)
        settledRetailIssue = cut
    }
    suspend fun requireOpen() { localStockCheck(!finished); sink.requireContext(read.access, context) }

    suspend fun body(key: AggregateKey): StockRelationalBody? {
        requireOpen()
        val scratch = sink.scratch.get(StockWorkingSpace.DRAFT_RECORD, group(key.kind), key.id)
        if (scratch != null) {
            val wire = stockDecode(scratch.payload, StockDraftV2Wire.serializer())
            localStockCheck(wire.kind == key.kind && wire.id == key.id)
            return LocalStockRelationalCodecV2.body(context.scope, wire.body)
        }
        return read.record(key)?.body
    }

    suspend fun put(body: StockRelationalBody) { put(stockKey(body), body) }
    private suspend fun put(key: AggregateKey, body: StockRelationalBody) {
        requireOpen()
        localStockCheck(key.kind != StockRelationalKindsV2.ACTIVATION && key.kind != StockRelationalKindsV2.POSTING)
        sink.scratch.put(StockWorkingSpace.DRAFT_RECORD, StockWorkingRecord(group(key.kind), key.id, 0,
            stockEncode(StockDraftV2Wire(key.kind, key.id, LocalStockRelationalCodecV2.body(body)), StockDraftV2Wire.serializer())))
        read.resources(key, body)
    }

    suspend fun insert(body: StockRelationalBody) {
        localStockCheck(body(stockKey(body)) == null, LocalStockFailure.SOURCE_ALREADY_USED)
        put(body)
    }

    suspend fun acquire(key: ClaimKey, owner: DomainId) {
        requireOpen()
        localStockCheck(read.claim(key) == null, LocalStockFailure.SOURCE_ALREADY_USED)
        // A second acquire in the same operation is a duplicate spool key, not an idempotent prefix.
        sink.claim(ClaimChange.Acquire(key, owner))
    }

    suspend fun intent(value: StockIntentV2Wire) {
        requireOpen()
        sink.effect(StreamedEffectV2(STOCK_ACTION_EFFECT_V2, stockIntentId(value), stockEncode(value, StockIntentV2Wire.serializer())))
        if (value is StockIntentV2Wire.Restore) stockRestorationResources(value.request()) { sink.resource(it) }
        if (value is StockIntentV2Wire.RetailReturn) stockRetailReturnResources(value.request()) { sink.resource(it) }
    }

    fun before(instant: UtcInstant?) { if (instant != null) deadline = deadline?.let { minOf(it, instant) } ?: instant }
    fun beforeMillis(millis: Long?) { before(millis?.let { UtcInstant(kotlin.time.Instant.fromEpochMilliseconds(it)) }) }

    /** Advance one scalar SKU storage revision for every actual reservation/hold/physical/value
     * change. Membership is a same-transaction TEMP set, not an ever-growing serialized root.
     * These are REAL extra aggregate writes (therefore real B4/physical footprint entries). */
    private suspend fun prepareItemRevisions() {
        val selected = group("v2.touched-items")
        suspend fun touch(id: DomainId) {
            sink.scratch.put(StockWorkingSpace.MEMBERSHIP, StockWorkingRecord(selected, id, 0, StoredBytes(byteArrayOf())))
        }
        sink.scratch.forEach(StockWorkingSpace.DRAFT_RECORD) { working ->
            val draft = stockDecode(working.payload, StockDraftV2Wire.serializer())
            when (val value = LocalStockRelationalCodecV2.body(context.scope, draft.body)) {
                is StockRelationalBody.Position -> touch(value.value.key.pool.skuId)
                is StockRelationalBody.Pool -> touch(value.value.key.skuId)
                is StockRelationalBody.Allocation -> touch(value.value.allocation.position.pool.skuId)
                is StockRelationalBody.IssueSlice -> touch(value.value.allocation.position.pool.skuId)
                is StockRelationalBody.ValueEvent -> touch(value.pool.skuId)
                is StockRelationalBody.ValueSlice -> touch(value.pool.skuId)
                is StockRelationalBody.ValueTarget -> touch(value.pool.skuId)
                is StockRelationalBody.TransferEdge -> touch(value.pool.skuId)
                is StockRelationalBody.Reservation -> if (read.reservationRecord(value.value.id) != null)
                    read.allocations(value.value.id) { touch(it.allocation.position.pool.skuId) }
                is StockRelationalBody.Hold -> read.allocations(value.value.reservationId) { touch(it.allocation.position.pool.skuId) }
                is StockRelationalBody.Issue -> {
                    // Same touched set: immutable allocation positions from the exact paid allocation.
                    val cut = settledRetailIssue?.takeIf { it.header.id == value.value.id }
                    if (cut != null) requireStockRetailIssuePaidAllocation(cut.first.original, cut.header) {
                        touch(it.allocation.position.pool.skuId)
                    } else if (read.issue(value.value.id) != null)
                        read.issueAllocations(value.value.id) { touch(it.allocation.position.pool.skuId) }
                }
                is StockRelationalBody.Item, is StockRelationalBody.Posting, is StockRelationalBody.Activation -> Unit
            }
        }
        sink.scratch.forEach(StockWorkingSpace.MEMBERSHIP, selected) { working ->
            localStockCheck(working.payload.size == 0 && working.sortValue == 0L)
            val key = LocalStockRelationalProfileV2.itemKey(working.recordId)
            val metadata = body(key) as? StockRelationalBody.Item ?: missingStock()
            val old = read.record(key)
            localStockCheck(old == null || old.body == metadata, LocalStockFailure.INVALID_UNIT)
            localStockCheck(read.claim(LocalStockStoreProfile.itemClaim(working.recordId)) == old?.key?.id)
            put(metadata)
        }
    }

    /** Must be the last stock call AFTER the complete caller producer supplied all companion effects. */
    suspend fun finish(result: StoredBytes, extraDeadline: UtcInstant?): StreamedMutationDecision.Apply {
        requireOpen(); before(extraDeadline)
        prepareItemRevisions()
        var count = 0L
        sink.scratch.forEach(StockWorkingSpace.DRAFT_RECORD) { working ->
            val draft = stockDecode(working.payload, StockDraftV2Wire.serializer())
            val key = AggregateKey(draft.kind, draft.id)
            localStockCheck(working.groupId == group(key.kind) && working.recordId == key.id)
            val old = read.record(key)
            val next = LocalStockRelationalCodecV2.body(context.scope, draft.body)
            val change = LocalStockRelationalCodecV2.change(context, key, old, next)
            sink.change(change)
            sink.effect(StreamedEffectV2(LocalStockRelationalProfileV2.EFFECT_KIND, rowEffectId(key),
                stockEncode(StockRowEffectV2Wire(key.kind, key.id, old?.generation, old?.digest?.value,
                    sha256(change.payload.copyBytes()).value), StockRowEffectV2Wire.serializer())))
            count = stockCheckedAdd(count, 1)
        }
        if (count == 0L) {
            // A commerce-only transition still needs its real companion effects and complete
            // installed producer; a finished expiry sweep needs both actual complete ranges.
            if (context.key == LocalStockRelationalProfileV2.FOOD_COMMAND ||
                context.key == LocalStockRelationalProfileV2.COLLECTION_COMMAND ||
                context.key == LocalStockRelationalProfileV2.PRODUCTION_COMMAND ||
                context.key == LocalStockRelationalProfileV2.FLOOR_TABLE_OPS_COMMAND ||
                context.key == LocalStockRelationalProfileV2.SUPPLIER_RETURN_COMMAND) {
                var companion = false
                sink.frames(StreamedSectionV2.WRITES) { frame ->
                    val key = (frame as? RetainedCommandFrameV2.Write)?.value?.key ?: inconsistentStock()
                    localStockCheck(key.kind !in StockRelationalKindsV2.all); companion = true
                }
                sink.frames(StreamedSectionV2.CLAIMS) { frame ->
                    val key = (frame as? RetainedCommandFrameV2.Claim)?.value?.key ?: inconsistentStock()
                    localStockCheck(key.namespace !in LocalStockStoreProfile.inventoryClaimNamespaces); companion = true
                }
                localStockCheck(companion)
            } else {
                localStockCheck(context.key == LocalStockRelationalProfileV2.COMMAND)
                var countDocument = false
                var interBranchDocument = false
                sink.frames(StreamedSectionV2.EFFECTS) { frame ->
                    val effect = (frame as? RetainedCommandFrameV2.Effect)?.value ?: inconsistentStock()
                    if (effect.kind == STOCK_COUNT_EFFECT_V2) {
                        val request = LocalStockRelationalCommandsV2.decode(effect.payload)
                        localStockCheck(!countDocument && (request is LocalStockRelationalCommand.CaptureCount || request is LocalStockRelationalCommand.PostCount))
                        countDocument = true
                    } else if (effect.kind == STOCK_INTER_BRANCH_EFFECT_V2) {
                        val request = LocalStockRelationalCommandsV2.decode(effect.payload)
                        localStockCheck(
                            !interBranchDocument && (
                                request is LocalStockRelationalCommand.ActivateInterBranchRoute ||
                                    request is LocalStockRelationalCommand.ReceiveInterBranch ||
                                    request is LocalStockRelationalCommand.RecordInterBranchReceipt ||
                                    request is LocalStockRelationalCommand.SettleInterBranchShortage
                                ),
                        )
                        interBranchDocument = true
                    }
                }
                val receiving = sinkReceivingCommand(context, sink)
                if (countDocument) {
                    var document = false
                    sink.frames(StreamedSectionV2.WRITES) { frame ->
                        localStockCheck(!document && (frame as? RetainedCommandFrameV2.Write)?.value?.key?.kind == LocalStockStoreProfile.COUNT_DOCUMENT)
                        document = true
                    }
                    localStockCheck(document)
                } else if (interBranchDocument) {
                    var document = false
                    sink.frames(StreamedSectionV2.WRITES) { frame ->
                        val kind = (frame as? RetainedCommandFrameV2.Write)?.value?.key?.kind ?: inconsistentStock()
                        localStockCheck(!document && (kind == LocalStockStoreProfile.INTER_BRANCH_ROUTE_DOCUMENT || kind == LocalStockStoreProfile.INTER_BRANCH_TRANSFER_DOCUMENT))
                        document = true
                    }
                    localStockCheck(document)
                } else if (receiving) {
                    // Only the real receiving route emits this effect; complete retained validation
                    // compares its exact original receipt and ALL rows/claims/resources below.
                    var receipt = false
                    sink.frames(StreamedSectionV2.WRITES) { frame ->
                        val key = (frame as? RetainedCommandFrameV2.Write)?.value?.key ?: inconsistentStock()
                        localStockCheck(key.kind == LocalStockStoreProfile.RECEIPT_DOCUMENT && !receipt); receipt = true
                    }
                    localStockCheck(receipt)
                } else {
                var sweep = false
                sink.frames(StreamedSectionV2.EFFECTS) { frame ->
                    val effect = (frame as? RetainedCommandFrameV2.Effect)?.value ?: inconsistentStock()
                    localStockCheck(effect.kind == STOCK_ACTION_EFFECT_V2 && !sweep &&
                        stockDecode(effect.payload, StockIntentV2Wire.serializer()) is StockIntentV2Wire.ExpireSweep)
                    sweep = true
                }
                localStockCheck(sweep)
                }
            }
        }
        val sources = sink.sectionSummary(StreamedSectionV2.SOURCES)
        val effects = sink.sectionSummary(StreamedSectionV2.EFFECTS)
        val posting = StockRelationalBody.Posting(sources.count, sources.bytes, sources.commitment,
            effects.count, effects.bytes, effects.commitment, sha256(result.copyBytes()))
        val postingKey = AggregateKey(StockRelationalKindsV2.POSTING, DomainId(context.operationId.value))
        // Full current canonical/index census has already run. This CAS is not missing=>empty stock.
        localStockCheck(read.access.aggregate(postingKey) == null, LocalStockFailure.STORAGE_INCONSISTENT)
        sink.change(LocalStockRelationalCodecV2.change(context, postingKey, null, posting))
        read.resources(postingKey, posting)
        sink.finishInputs(result)
        finished = true
        return StreamedMutationDecision.Apply(result, deadline)
    }

    companion object { fun group(kind: String): DomainId = localStockId("v2.draft-kind", kind) }
}

@Serializable internal data class StockDraftV2Wire(val kind: String, val id: DomainId, val body: String)
internal fun rowEffectId(key: AggregateKey): DomainId = localStockId("v2.row-effect", "${key.kind}/${key.id.value}")

/**
 * Fully traversed literal stock projection, not an authority token or a proof that a sale paid.
 * Whole-commerce verifiers compare these exact actions to their OWN normalized request and
 * ALL of their financial/kitchen/custody effects. No 'verified=true' callback is supplied here.
 */
public class LocalStockRelationalInspection internal constructor(
    internal val original: RetainedStreamedCommand,
    private val repository: LocalStockRelationalRepository,
    private val traversal: StockOriginalTraversal,
) {
    internal var resourceClosureChecked: Boolean = false
        private set

    /*
     * Inspection-scoped verified replay (bounded optimization, never an authority source).
     * The FIRST frames access is a complete genuine core traversal of THIS exact original on its
     * own active loan (fragment SQL, per-payload hashes, fragment-chain commitment, canonical
     * frame decode/re-encode, section order, result hash, EOF). Only after that traversal ends
     * normally are its already immutable frames (StoredBytes copies) retained. Later accesses
     * check the active loan and exact root. Inside an explicit core literal batch, its established
     * root may share the closing physical check before the batch returns. No consumer can
     * stop at a favorable prefix of a complete ordered frame stream. Acceptance still
     * requires a FRESH complete core traversal after all replays (repository requireOneComplete and
     * read-proof reuse). Unknown/corrupt state therefore still denies before any acceptance.
     * Nothing crosses inspections, originals, traversals or loans; incomplete traversals, failed
     * builds and exceptions are never retained. Over the byte envelope it falls back to the
     * original per-access full traversal; it never introduces a row/stock capacity refusal.
     */
    private class Replay(val frames: List<RetainedCommandFrameV2>) {
        val writes = HashMap<AggregateKey, RetainedAggregateWrite>()
        val aggregates = HashMap<AggregateKey, StreamedSourceObservationV2.Aggregate>()
        val observations = HashMap<ClaimKey, StreamedSourceObservationV2.Claim>()
        val current = HashMap<AggregateKey, StreamedSourceObservationV2.Current>()
        val absent = HashMap<AggregateKey, StreamedSourceObservationV2.CurrentAbsent>()
        val changes = HashMap<ClaimKey, RetainedClaimChange>()
        val rangeEnds = HashMap<StockQueryV2, StreamedSourceObservationV2.StockRange>()
        val rowEffects = HashMap<DomainId, StreamedEffectV2>()
        val resources = HashMap<com.ukkera.pos.recovery.RecoveryResourceKey, Int>()

        init {
            // The canonical traversal has already checked the unique section keys.
            // These maps refer only to the literal frames of that completed stream.
            for (frame in frames) when (frame) {
                is RetainedCommandFrameV2.Write ->
                    localStockCheck(writes.put(frame.value.key, frame.value) == null, LocalStockFailure.STORAGE_INCONSISTENT)
                is RetainedCommandFrameV2.Source -> when (val source = frame.value) {
                    is StreamedSourceObservationV2.Aggregate -> aggregates[source.key] = source
                    is StreamedSourceObservationV2.Claim -> observations[source.key] = source
                    is StreamedSourceObservationV2.Current -> current[source.key] = source
                    is StreamedSourceObservationV2.CurrentAbsent -> absent[source.key] = source
                    is StreamedSourceObservationV2.StockRange -> rangeEnds[source.query] = source
                    else -> Unit
                }
                is RetainedCommandFrameV2.Claim -> changes[frame.value.key] = frame.value
                is RetainedCommandFrameV2.Resource ->
                    resources[frame.value] = minOf(2, (resources[frame.value] ?: 0) + 1)
                is RetainedCommandFrameV2.Effect -> if (frame.value.kind == LocalStockRelationalProfileV2.EFFECT_KIND) {
                    rowEffects[frame.value.id] = frame.value
                }
                else -> Unit
            }
        }
    }

    private var replay: Replay? = null
    private var retainedWrites: Map<AggregateKey, RetainedAggregateWrite>? = null
    private var compacted = false
    private var replayCharge = 0L
    private var replayConsumers = 0
    private var replayUnavailable = false
    private class DecodedRecords(val ordered: List<StockRelationalRecordV2>) {
        val byKey = ordered.associateBy { it.key }
    }

    private var decodedRecords: DecodedRecords? = null
    private var decodedIntents: List<StockIntentV2Wire>? = null
    private val decodedBefore = HashMap<AggregateKey, StockRelationalRecordV2?>()
    private val ranges = HashMap<StockQueryV2, List<StockIndexRecordV2>>()
    private var checkedAuthoritySources: List<StreamedSourceObservationV2.Current>? = null
    private var checkedClaimSources: List<StreamedSourceObservationV2.Claim>? = null

    /** Complete ordered frame stream of [original]; see the replay invariant above. */
    internal suspend fun frames(consume: suspend (RetainedCommandFrameV2) -> Unit) {
        val retained = replay
        if (retained != null) {
            replayChecked { for (frame in retained.frames) consume(frame) }
            return
        }
        if (replayUnavailable || !traversal.replayOpen) {
            original.observeReadSite(RetainedOriginalReadSite.REPLAY_UNAVAILABLE_SCAN)
            original.frames(consume)
            return
        }
        val copy = ArrayList<RetainedCommandFrameV2>()
        var charge = 0L
        var fits = true
        original.frames { frame ->
            if (fits) {
                // Each possible lookup entry shares the existing replay budget.
                val lookupBytes = when (frame) {
                    is RetainedCommandFrameV2.Claim -> 128L
                    // Charge for both the lookup entry and its transient closure membership.
                    is RetainedCommandFrameV2.Resource -> 128L
                    is RetainedCommandFrameV2.Write -> 128L
                    is RetainedCommandFrameV2.Effect -> if (frame.value.kind == LocalStockRelationalProfileV2.EFFECT_KIND) 128L else 0L
                    is RetainedCommandFrameV2.Source -> when (frame.value) {
                        is StreamedSourceObservationV2.Aggregate, is StreamedSourceObservationV2.Claim,
                        is StreamedSourceObservationV2.Current, is StreamedSourceObservationV2.CurrentAbsent,
                        is StreamedSourceObservationV2.StockRange -> 128L
                        else -> 0L
                    }
                    else -> 0L
                }
                charge += stockReplayCharge(frame) + lookupBytes
                if (charge <= STOCK_INSPECTION_REPLAY_BYTES) copy += frame else {
                    fits = false; copy.clear(); replayUnavailable = true
                }
            }
            consume(frame)
        }
        // Normal EOF only. A nested access may already have installed the same complete stream.
        if (!fits) {
            original.observeReadSite(RetainedOriginalReadSite.REPLAY_SIZE_REFUSED)
            replayUnavailable = true
            return
        }
        if (replay == null && !replayUnavailable) {
            if (traversal.reserveReplay(this, charge)) {
                replayCharge = charge
                replay = Replay(copy)
                original.observeReadSite(RetainedOriginalReadSite.REPLAY_INSTALLED)
            } else {
                original.observeReadSite(RetainedOriginalReadSite.REPLAY_BUDGET_REFUSED)
                replayUnavailable = true
            }
        }
    }

    /** The installed commerce producer can borrow the stream for this exact original
     * while its proof is active. The repository still requires a fresh complete
     * original traversal before accepting the producer. */
    public suspend fun commerceProducerFrames(command: RetainedStreamedCommand,
        consume: suspend (RetainedCommandFrameV2) -> Unit) {
        localStockCheck(command === original)
        traversal.requireCurrentProducer(command)
        frames(consume)
    }

    /** Select a literal commerce observation from the same verified stream. A
     * present, produced or absent frame for the same key must be exclusive. */
    public suspend fun commerceAggregateObservation(command: RetainedStreamedCommand,
        key: AggregateKey): StreamedSourceObservationV2? {
        localStockCheck(command === original && key.kind !in StockRelationalKindsV2.all)
        traversal.requireCurrentProducer(command)
        replay?.let { retained ->
            return selectReplayed {
                val aggregate = retained.aggregates[key]
                val current = retained.current[key]
                val absent = retained.absent[key]
                localStockCheck(if (aggregate != null) current == null && absent == null else current == null || absent == null)
                aggregate ?: current ?: absent
            }
        }
        var found: StreamedSourceObservationV2? = null
        frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value
            val observedKey = when (source) {
                is StreamedSourceObservationV2.Aggregate -> source.key
                is StreamedSourceObservationV2.Current -> source.key
                is StreamedSourceObservationV2.CurrentAbsent -> source.key
                else -> null
            }
            if (observedKey == key) {
                localStockCheck(found == null)
                found = source
            }
        }
        return found
    }

    public suspend fun commerceClaimObservation(command: RetainedStreamedCommand, key: ClaimKey): DomainId? {
        localStockCheck(command === original)
        traversal.requireCurrentProducer(command)
        return observedClaim(key)
    }

    /** Keep the normal reader's active-exit and failed-consumer semantics. A caller may
     * catch its own callback failure, but that must not make the failed loan reusable.
     * The failure-only traversal routes it through the real reader's existing poison
     * path; it supplies no substitute rows or successful producer evidence. */
    private suspend fun <T> replayChecked(block: suspend () -> T): T {
        original.requireCurrentInLiteralBatch()
        replayConsumers++
        try {
            val result = block()
            original.requireCurrentInLiteralBatch()
            return result
        } catch (failure: Throwable) {
            refuseReplay(failure)
        } finally {
            replayConsumers--
        }
    }

    /** Only fixed, non-suspending lookups into this inspection's immutable maps.
     * No callback or SQL can intervene between the actual root check and the
     * selection. The caller still closes all fragments on the owning proof. */
    private suspend inline fun <T> selectReplayed(crossinline select: () -> T): T {
        original.requireCurrentInLiteralBatch()
        try {
            val result = select()
            currentCoroutineContext().ensureActive()
            return result
        } catch (failure: Throwable) {
            refuseReplay(failure)
        }
    }

    private suspend fun refuseReplay(failure: Throwable): Nothing {
        // Keep the caller's exact coroutineContext so StockSqlLoan.requireOwner
        // (currentCoroutineContext() == ownerContext) holds while poisoning the loan.
        try {
            original.frames { throw failure }
        } catch (checked: Throwable) {
            if (failure is CancellationException) {
                if (checked !== failure) failure.addSuppressed(checked)
                throw failure
            }
            if (checked !== failure) checked.addSuppressed(failure)
            throw checked
        }
        throw failure
    }

    /** O(1) verified-write lookup on an already-closed inspection replay (full or write-compacted).
     * Enforces active-loan & batch root check and fails closed on any mismatch or absence. */
    internal suspend fun requireDirectWritesFromReplay(
        selected: Map<AggregateKey, StreamedSourceObservationV2.Aggregate>,
    ): Boolean {
        val writes = replay?.writes ?: retainedWrites ?: return false
        selectReplayed {
            for ((key, source) in selected) {
                val write = writes[key] ?: inconsistentStock()
                requireSameWrite(write, source.key, source.generation, source.schema, source.payload, source.payloadHash)
            }
        }
        return true
    }

    /** O(1) verified-write lookup for a single aggregate key on an already-closed inspection replay. */
    internal suspend fun requireOriginalWriteFromReplay(
        key: AggregateKey,
        generation: com.ukkera.pos.types.Revision,
        schema: String,
        payload: com.ukkera.pos.database.StoredBytes,
        digest: com.ukkera.pos.security.PayloadDigest,
    ): Boolean {
        val writes = replay?.writes ?: retainedWrites ?: return false
        selectReplayed {
            val write = writes[key] ?: inconsistentStock()
            requireSameWrite(write, key, generation, schema, payload, digest)
        }
        return true
    }

    /** Compacts a completed full replay to its verified write map only, refunding all source/
     * claim/effect/resource frame budget to [StockReplayBudget] while preserving O(1) write
     * checks. Non-write frame scans fall back to the original full core traversal. */
    internal fun compactToWritesOnly(): Long {
        val current = replay ?: return 0L
        localStockCheck(replayConsumers == 0)
        compacted = true
        val writes = current.writes
        var writeCharge = 0L
        for (write in writes.values) {
            writeCharge += stockReplayCharge(RetainedCommandFrameV2.Write(write)) + 128L
        }
        localStockCheck(writeCharge <= replayCharge)
        val freed = replayCharge - writeCharge
        if (freed <= 0L) return 0L
        retainedWrites = writes
        replay = null
        replayCharge = writeCharge
        replayUnavailable = true
        decodedRecords = null; decodedIntents = null; decodedBefore.clear(); ranges.clear()
        checkedAuthoritySources = null; checkedClaimSources = null
        traversal.releaseReplay(freed)
        return freed
    }

    /** Drops this inspection's retained stream (full or compacted) and derived decodes and refunds its envelope. */
    internal fun releaseReplay() {
        val charge = replayCharge
        replay = null; retainedWrites = null; compacted = true; replayCharge = 0L; replayUnavailable = true
        decodedRecords = null; decodedIntents = null; decodedBefore.clear(); ranges.clear()
        checkedAuthoritySources = null; checkedClaimSources = null
        if (charge > 0) {
            original.observeReadSite(RetainedOriginalReadSite.REPLAY_RELEASED)
            traversal.releaseReplay(charge)
        }
    }
    internal val hasFullReplay: Boolean get() = replay != null
    internal val hasWriteReplay: Boolean get() = replay != null || retainedWrites != null
    internal val replayBytes: Long get() = replayCharge
    internal val canCompactReplay: Boolean get() = replay != null && !compacted && replayConsumers == 0
    internal val canReleaseReplay: Boolean get() = replayCharge > 0L && replayConsumers == 0
    private val replayCollecting: Boolean get() = replay != null || (!replayUnavailable && traversal.replayOpen)

    /** Reverify every current literal fragment of the exact already decoded original. */
    internal suspend fun requireFreshTraversal() { original.requireSameLiteralStream() }

    public val scope: com.ukkera.pos.security.BranchScope get() = original.identity.scope
    public val operationId: OperationId get() = original.identity.producer.operationId
    public val recordedAt: UtcInstant get() = original.identity.recordedAt

    /**
     * Require a genuine earlier normalized original using this repository's installed complete
     * stock/commerce producer. The original is reopened through THIS owner's active core loan,
     * matched exactly and queued in the SAME closed proof. The outer real requireComplete drains
     * every full typed producer before returning. No partially validated Inspection or proof is
     * returned, no caller verifier is accepted, and the caller still joins its exact source write.
     */
    public suspend fun requireCompleteOriginal(actual: RetainedStreamedCommand): Unit =
        repository.requireCompleteOriginal(original, actual, traversal)

    /** Actual mixed original lookup under this same proof's cumulative work envelope. It is a
     * structural literal, not typed producer approval, and is unavailable after proof closure. */
    public suspend fun original(operationId: OperationId): RetainedOriginalV2? = traversal.original(original, operationId)

    private var retailIssueCut: StockRetailIssueCut? = null
    private var retailIssueCutAbsent: DomainId? = null

    /** Held settled-writer cut, only for a RETURN original that itself recorded the typed
     * RetailIssuePredecessor selection for this issue. Its genuine first Collection is queued
     * for complete validation exactly as the full-history issueOriginal does. Null keeps the
     * unchanged full-history path; a recorded selection that does not close fails. */
    internal suspend fun settledRetailIssueCut(id: DomainId): StockRetailIssueCut? {
        if (original.identity.producer.command != LocalStockRelationalProfileV2.RETURN_COMMAND) return null
        retailIssueCut?.let { if (it.header.id == id) return it }
        if (retailIssueCutAbsent == id) return null
        val intent = stockRetailIssueCutIntent(this, id) ?: run { retailIssueCutAbsent = id; return null }
        val cut = requireRetailIssuePredecessor(this, intent)
        requireCompleteOriginal(cut.first.original)
        retailIssueCut = cut
        return cut
    }

    internal suspend fun originalObservingFrames(operationId: OperationId,
        observe: (RetainedCommandFrameV2) -> Unit): RetainedOriginalV2? =
        if (traversal.isOpen) traversal.original(original, operationId, observe)
        else {
            localStockCheck(traversal.isCompletedCleanly && operationId != original.identity.producer.operationId)
            original.originalSelectingVerifiedFrames(operationId, observe)
        }

    /**
     * ALL retained resources must equal stock's complete literal row/source/action alias union
     * plus the commerce verifier's OWN exactly derived finite resource set. On a bounded
     * replay, visit both sides once. Large streams keep the original finite-batch checks.
     * The repository requires this check before accepting any installed complete producer.
     */
    public suspend fun requireResources(companion: Set<com.ukkera.pos.recovery.RecoveryResourceKey>) {
        val supplied = companion.toSet()
        val retained = replay
        if (retained != null) {
            replayChecked {
                val matched = HashSet<com.ukkera.pos.recovery.RecoveryResourceKey>()
                fun match(resource: com.ukkera.pos.recovery.RecoveryResourceKey) {
                    requireReplayedResource(retained, resource)
                    matched.add(resource)
                }
                supplied.forEach(::match)
                stockInspectionResourceAliases(this) { match(it) }
                localStockCheck(matched.size == retained.resources.size, LocalStockFailure.STORAGE_INCONSISTENT)
            }
            resourceClosureChecked = true
            return
        }
        val companionBatch = linkedSetOf<com.ukkera.pos.recovery.RecoveryResourceKey>()
        for (resource in supplied) {
            companionBatch += resource
            if (companionBatch.size == 16) {
                requireStockResourceMembers(this, companionBatch)
                companionBatch.clear()
            }
        }
        requireStockResourceMembers(this, companionBatch)
        requireStockResourcesPresent(this)
        // Reverse closure qualifies every actual retained member outside the
        // independently derived companion against the complete stock projection.
        val selected = linkedSetOf<com.ukkera.pos.recovery.RecoveryResourceKey>()
        suspend fun flush() {
            if (selected.isEmpty()) return
            val found = mutableSetOf<com.ukkera.pos.recovery.RecoveryResourceKey>()
            stockInspectionResourceAliases(this) { if (it in selected) found += it }
            localStockCheck(found == selected, LocalStockFailure.STORAGE_INCONSISTENT)
            selected.clear()
        }
        frames { frame ->
            val resource = (frame as? RetainedCommandFrameV2.Resource)?.value ?: return@frames
            if (resource !in supplied) {
                selected += resource
                if (selected.size == 16) flush()
            }
        }
        flush()
        resourceClosureChecked = true
    }

    internal suspend fun checkReplayedResourceMembers(
        selected: Set<com.ukkera.pos.recovery.RecoveryResourceKey>,
    ): Boolean {
        val retained = replay ?: return false
        selectReplayed { selected.forEach { requireReplayedResource(retained, it) } }
        return true
    }

    private fun requireReplayedResource(retained: Replay, resource: com.ukkera.pos.recovery.RecoveryResourceKey) {
        val count = retained.resources[resource] ?: 0
        localStockCheck(count <= 1)
        localStockCheck(count == 1, LocalStockFailure.STORAGE_INCONSISTENT)
    }

    /**
     * Unique literal Current observations required by the validated Line item/warehouse stamps.
     * Every stamp is checked forward first; replay then emits each actual original key once.
     * No CurrentAbsent, loose namespace/prefix allowance, after-state substitution or authority
     * grant is produced. Commerce must account for its own complementary sources and reject extras.
     */
    public suspend fun stockAuthoritySources(consume: suspend (StreamedSourceObservationV2.Current) -> Unit) {
        checkedAuthoritySources?.let { selected ->
            replayChecked { for (source in selected) consume(source) }
            return
        }
        val retained = replay
        var selected = retained?.let { ArrayList<StreamedSourceObservationV2.Current>() }
        stockRequiredAuthoritySources(this) { /* Complete required-stamp-to-literal crosswalk. */ }
        frames { frame ->
            val actual = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Current ?: return@frames
            var required = false
            intents { intent -> if (intent is StockIntentV2Wire.Line) {
                for (stamps in listOf(intent.authority.itemSources, intent.authority.warehouseSources)) for (stamp in stamps) {
                    if (AggregateKey(stamp.kind, stamp.id) == actual.key) {
                        localStockCheck(actual.generation == stamp.revision && actual.payloadHash == PayloadDigest(stamp.digest))
                        required = true
                    }
                }
            } }
            // The retained structural reader enforces strictly unique section/key order.
            if (required) {
                selected = rememberSelectedSource(selected, actual)
                consume(actual)
            }
        }
        if (replay === retained) checkedAuthoritySources = selected
    }

    /**
     * Unique ACTUAL before-state Claim observations required by typed stock transitions,
     * complete current reservation/issue memberships and Line/Issue serial source validation.
     * An acquire requires observed absence even though its after-state has an owner. Unknown
     * stock-owned claim observations fail; nonstock observations remain the consumer's obligation.
     */
    public suspend fun stockClaimSources(consume: suspend (StreamedSourceObservationV2.Claim) -> Unit) {
        checkedClaimSources?.let { selected ->
            replayChecked { for (source in selected) consume(source) }
            return
        }
        val retained = replay
        var selected = retained?.let { ArrayList<StreamedSourceObservationV2.Claim>() }
        stockRequiredClaimSources(this) { /* Every required before-state observation must exist. */ }
        frames { frame ->
            val actual = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Claim ?: return@frames
            val required = stockClaimSourceRequired(this, actual)
            localStockCheck(required || actual.key.namespace !in stockOwnedClaimNamespaces, LocalStockFailure.STORAGE_INCONSISTENT)
            if (required) {
                selected = rememberSelectedSource(selected, actual)
                consume(actual)
            }
        }
        if (replay === retained) checkedClaimSources = selected
    }

    // A complete crosswalk can share ordered references to the same retained
    // frames on this inspection. Existing replay charges cover the references.
    // Over the bound or after eviction, the next consumer checks the whole stream.
    private fun <T> rememberSelectedSource(selected: ArrayList<T>?, source: T): ArrayList<T>? =
        selected?.takeIf { it.size < STOCK_INSPECTION_REPLAY_ENTRIES }?.apply { add(source) }

    /**
     * Literal BEFORE header, never an after-state reconstruction. Null means ONLY this original's
     * validated new target (gen1 write + actual absent permanent claim/acquire). An unobserved or
     * missing source otherwise fails, rather than turning historical stock into empty state.
     */
    public suspend fun beforeReservation(id: DomainId): InventoryReservationHeader? =
        reservationBefore(id, { }, { })

    /** Read the literal BEFORE header and verify both complete member streams
     * in one traversal. Callers must wait for the verified terminal counts. */
    public suspend fun beforeReservationWithMembers(id: DomainId,
        allocation: suspend (InventoryAllocationRecord) -> Unit,
        hold: suspend (InventoryHoldRecord) -> Unit): InventoryReservationHeader? =
        reservationBefore(id, allocation, hold)

    public suspend fun beforeAllocations(reservationId: DomainId, consume: suspend (InventoryAllocationRecord) -> Unit) {
        reservationBefore(reservationId, consume, { }) ?: inconsistentStock()
    }

    public suspend fun beforeHolds(reservationId: DomainId, consume: suspend (InventoryHoldRecord) -> Unit) {
        reservationBefore(reservationId, { }, consume) ?: inconsistentStock()
    }

    public suspend fun beforeIssue(id: DomainId): LocalStockIssueHeader? = issueBefore(id, null)

    /** Unavailable under the settled-writer cut: that original deliberately recorded no range. */
    public suspend fun beforeIssueSlices(issueId: DomainId, consume: suspend (InventoryIssueSlice) -> Unit) {
        issueBefore(issueId, consume) ?: inconsistentStock()
    }

    private suspend fun requireNewTargetAbsence(key: AggregateKey, claimKey: ClaimKey) {
        val created = write(key) ?: inconsistentStock()
        val acquire = claim(claimKey) ?: inconsistentStock()
        localStockCheck(created.generation == Revision(1) && created.previous == null && acquire.key == claimKey &&
            acquire.action == RetainedClaimAction.ACQUIRE && acquire.ownerId == key.id && observedClaim(claimKey) == null)
    }

    private suspend fun reservationBefore(id: DomainId, allocation: suspend (InventoryAllocationRecord) -> Unit,
        hold: suspend (InventoryHoldRecord) -> Unit): InventoryReservationHeader? {
        val key = LocalStockRelationalProfileV2.reservationKey(id)
        val row = before(key)
        if (row == null) { requireNewTargetAbsence(key, LocalStockStoreProfile.reservationClaim(id)); return null }
        val body = row.body as? StockRelationalBody.Reservation ?: inconsistentStock()
        val header = body.value
        localStockCheck(header.id == id && observedClaim(LocalStockStoreProfile.reservationClaim(id)) == id)
        var allocations = 0L; var holds = 0L
        range(StockQueryV2.ReservationMembers(id)) { member -> when (val value = member.body) {
            is StockRelationalBody.Allocation -> {
                val item = value.value.allocation
                localStockCheck(value.value.reservationId == id && item.allocationId == LocalStockRelationalProfileV2.allocationId(
                    body.allocationSetId, body.allocationSetRevision, item.lineId, item.position) &&
                    observedClaim(LocalStockStoreProfile.allocationClaim(item.allocationId)) == id)
                allocations = stockCheckedAdd(allocations, 1); allocation(value.value)
            }
            is StockRelationalBody.Hold -> {
                localStockCheck(value.value.reservationId == id); holds = stockCheckedAdd(holds, 1); hold(value.value)
            }
            else -> inconsistentStock()
        } }
        localStockCheck(allocations == header.allocationCount && holds == header.holdCount)
        return header
    }

    private suspend fun issueBefore(id: DomainId, consume: (suspend (InventoryIssueSlice) -> Unit)?): LocalStockIssueHeader? {
        val key = LocalStockRelationalProfileV2.issueKey(id)
        val row = before(key)
        if (row == null) { requireNewTargetAbsence(key, LocalStockStoreProfile.sourceClaim(id)); return null }
        val header = (row.body as? StockRelationalBody.Issue)?.value ?: inconsistentStock()
        localStockCheck(header.id == id && observedClaim(LocalStockStoreProfile.sourceClaim(id)) == id)
        settledRetailIssueCut(id)?.let { cut ->
            // Count/value already closed against the genuine first Collection's paid allocation.
            localStockCheck(consume == null && cut.row.generation == row.generation && cut.row.digest == row.digest &&
                IssueV2Wire.from(cut.header) == IssueV2Wire.from(header))
            return header
        }
        var count = 0L; var value = Money(header.originalValue.currency, 0)
        range(StockQueryV2.IssueValues(id)) { member -> when (val body = member.body) {
            is StockRelationalBody.IssueSlice -> {
                localStockCheck(body.value.issueId == id); count = stockCheckedAdd(count, 1); value += body.value.originalValue
                consume?.invoke(body.value)
            }
            is StockRelationalBody.ValueEvent -> {
                localStockCheck(body.issueId == id)
                if (body.event == StockValueEventKind.RESTORE)
                    localStockCheck(observedClaim(LocalStockStoreProfile.sourceClaim(body.sourceId)) == body.sourceId)
            }
            is StockRelationalBody.ValueSlice -> localStockCheck(body.issueId == id)
            else -> inconsistentStock()
        } }
        localStockCheck(count == header.allocationCount && value == header.originalValue)
        return header
    }

    public suspend fun reservationIntents(consume: suspend (LocalStockReservationIntent) -> Unit) {
        intents { intent -> if (intent is StockIntentV2Wire.Reserve) consume(LocalStockReservationIntent(intent.id,
            intent.binding.restore(), intent.setId, intent.setRevision, intent.expiresAt, intent.lineCount, intent.ordinal)) }
    }
    public suspend fun demandLines(reservationId: DomainId, consume: suspend (LocalStockDemandLine) -> Unit) {
        intents { intent -> if (intent is StockIntentV2Wire.Line && intent.reservationId == reservationId)
            consume(LocalStockDemandLine(reservationId, intent.ordinal, LocalStockAllocationRequest(intent.lineId,
                intent.skuId, intent.warehouseId, intent.quantity, intent.serialId), intent.authority.catalogRevision, intent.authority.skuRevision)) }
    }
    public suspend fun issueIntents(consume: suspend (LocalStockReservedIssue) -> Unit) {
        intents { intent -> if (intent is StockIntentV2Wire.Issue) consume(LocalStockReservedIssue(intent.reservationId,
            intent.revision, intent.issueId, stockV2Purpose(intent.purpose), intent.recipeId?.let { RecipeIssueRequest(it, intent.stationIds) })) }
    }
    public suspend fun releaseIntents(consume: suspend (LocalStockRelease) -> Unit) {
        intents { intent -> if (intent is StockIntentV2Wire.Release) consume(LocalStockRelease(intent.reservationId,
            intent.revision, releaseResolution(intent))) }
    }
    public suspend fun kitchenStartIntents(consume: suspend (LocalStockKitchenStart) -> Unit) {
        intents { if (it is StockIntentV2Wire.KitchenStart) consume(LocalStockKitchenStart(it.issueId, it.revision, it.stationId)) }
    }
    public suspend fun wasteIntents(consume: suspend (LocalStockKitchenWaste) -> Unit) {
        intents { if (it is StockIntentV2Wire.Waste) consume(LocalStockKitchenWaste(it.issueId, it.revision, it.reasonId)) }
    }
    public suspend fun restorationIntents(consume: suspend (LocalStockKitchenRestoration) -> Unit) {
        intents { if (it is StockIntentV2Wire.Restore) consume(it.request()) }
    }
    public suspend fun retailReturnRestorationIntents(consume: suspend (LocalStockRetailReturnRestoration) -> Unit) {
        intents { if (it is StockIntentV2Wire.RetailReturn) consume(it.request()) }
    }
    /**
     * Exact first-issued scalar/source. Inspection alone never approves the complete older sale:
     * the owning repository's genuine direct-source crosswalk performs that producer validation.
     */
    public suspend fun issueOriginal(id: DomainId): LocalStockIssueOriginal? {
        val current = issue(id) ?: (before(LocalStockRelationalProfileV2.issueKey(id))?.body as? StockRelationalBody.Issue)?.value ?: return null
        val created = write(LocalStockRelationalProfileV2.issueKey(id))
        if (created?.generation == Revision(1)) return stockIssueOriginal(original, id, current)
        settledRetailIssueCut(id)?.let { cut -> return stockIssueOriginal(cut.first.original, id, current) }
        var producer: StreamedProducerIdentityV2? = null
        range(StockQueryV2.IssueValues(id)) { row ->
            val event = row.body as? StockRelationalBody.ValueEvent
            if (event?.event == StockValueEventKind.ISSUE) {
                localStockCheck(event.issueId == id && event.sourceId == id && row.generation == Revision(1) && row.previous == null &&
                    (producer == null || producer == row.producer))
                producer = row.producer
            }
        }
        val source = producer ?: inconsistentStock()
        val first = (original(source.operationId) as? RetainedOriginalV2.Streamed)?.evidence ?: unavailableProducer()
        localStockCheck(first.identity.producer == source)
        requireCompleteOriginal(first)
        return stockIssueOriginal(first, id, current)
    }
    public suspend fun reservation(id: DomainId): InventoryReservationHeader? =
        (write(LocalStockRelationalProfileV2.reservationKey(id))?.body as? StockRelationalBody.Reservation)?.value
    public suspend fun allocations(reservationId: DomainId, consume: suspend (InventoryAllocationRecord) -> Unit) {
        records { record -> (record.body as? StockRelationalBody.Allocation)?.value?.let { if (it.reservationId == reservationId) consume(it) } }
    }
    public suspend fun issue(id: DomainId): LocalStockIssueHeader? =
        (write(LocalStockRelationalProfileV2.issueKey(id))?.body as? StockRelationalBody.Issue)?.value
    public suspend fun issueSlices(issueId: DomainId, consume: suspend (InventoryIssueSlice) -> Unit) {
        records { record -> (record.body as? StockRelationalBody.IssueSlice)?.value?.let { if (it.issueId == issueId) consume(it) } }
    }

    internal suspend fun records(consume: suspend (StockRelationalRecordV2) -> Unit) {
        decodedRecords?.let { decoded ->
            replayChecked { for (record in decoded.ordered) consume(record) }
            return
        }
        var decoded = if (replayCollecting) ArrayList<StockRelationalRecordV2>() else null
        var bytes = 0L
        frames { frame ->
            val write = (frame as? RetainedCommandFrameV2.Write)?.value ?: return@frames
            if (write.key.kind in StockRelationalKindsV2.all) {
                val record = LocalStockRelationalCodecV2.decode(scope, write.key,
                    write.storageGeneration, write.schema, write.payload, write.payloadDigest)
                if (decoded != null) {
                    bytes += stockReplayCharge(frame)
                    if (!replayCollecting || bytes > STOCK_INSPECTION_REPLAY_BYTES) decoded = null
                    else decoded?.add(record)
                }
                consume(record)
            }
        }
        // Derived from the same complete stream; kept only while that verified stream is retained.
        val complete = decoded
        if (complete != null && replay != null && decodedRecords == null) decodedRecords = DecodedRecords(complete)
    }
    internal suspend fun write(key: AggregateKey): StockRelationalRecordV2? {
        decodedRecords?.let { decoded -> return selectReplayed { decoded.byKey[key] } }
        var found: StockRelationalRecordV2? = null
        records { if (it.key == key) { localStockCheck(found == null); found = it } }
        return found
    }
    internal suspend fun rowEffect(id: DomainId): StreamedEffectV2? {
        replay?.let { retained -> return selectReplayed { retained.rowEffects[id] } }
        var found: StreamedEffectV2? = null
        frames { frame ->
            val effect = (frame as? RetainedCommandFrameV2.Effect)?.value
            if (effect?.kind == LocalStockRelationalProfileV2.EFFECT_KIND && effect.id == id) {
                localStockCheck(found == null)
                found = effect
            }
        }
        return found
    }

    internal suspend fun stockRangeEnd(query: StockQueryV2): StreamedSourceObservationV2.StockRange? {
        replay?.let { retained -> return selectReplayed { retained.rangeEnds[query] } }
        var found: StreamedSourceObservationV2.StockRange? = null
        frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.StockRange
            if (source?.query == query) {
                localStockCheck(found == null)
                found = source
            }
        }
        return found
    }

    internal suspend fun before(key: AggregateKey): StockRelationalRecordV2? {
        if (replay != null && decodedBefore.containsKey(key)) {
            original.requireCurrentInLiteralBatch()
            return decodedBefore[key]
        }
        val source = source(key)
        val decoded = source?.let { LocalStockRelationalCodecV2.decode(scope, it.key, it.generation, it.schema, it.payload, it.payloadHash) }
        // One entry per looked-up key of THIS original, only beside its retained verified stream.
        if (replay != null && decodedBefore.size < STOCK_INSPECTION_REPLAY_ENTRIES) decodedBefore[key] = decoded
        return decoded
    }
    internal suspend fun source(key: AggregateKey): StreamedSourceObservationV2.Aggregate? {
        replay?.let { retained -> return selectReplayed { retained.aggregates[key] } }
        var found: StreamedSourceObservationV2.Aggregate? = null
        frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Aggregate
            if (source?.key == key) { localStockCheck(found == null); found = source }
        }
        return found
    }
    internal suspend fun claim(key: ClaimKey): RetainedClaimChange? {
        replay?.let { retained -> return selectReplayed { retained.changes[key] } }
        var found: RetainedClaimChange? = null
        frames { frame ->
            val value = (frame as? RetainedCommandFrameV2.Claim)?.value
            if (value?.key == key) { localStockCheck(found == null); found = value }
        }
        return found
    }
    internal suspend fun observedClaim(key: ClaimKey): DomainId? =
        claimObservation(key).ownerId

    internal suspend fun claimObservation(key: ClaimKey,
        expectedOwner: ((DomainId?) -> Boolean)? = null): StreamedSourceObservationV2.Claim {
        replay?.let { retained ->
            return replayChecked {
                retained.observations[key]?.also { localStockCheck(expectedOwner?.invoke(it.ownerId) != false) }
            } ?: inconsistentStock()
        }
        var found: StreamedSourceObservationV2.Claim? = null
        frames { frame ->
            val value = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Claim
            if (value?.key == key) {
                localStockCheck(found == null && expectedOwner?.invoke(value.ownerId) != false)
                found = value
            }
        }
        return found ?: inconsistentStock()
    }

    internal suspend fun authoritySource(key: AggregateKey, generation: Revision,
        digest: PayloadDigest): StreamedSourceObservationV2.Current {
        replay?.let { retained ->
            return selectReplayed {
                retained.current[key]?.also { localStockCheck(it.generation == generation && it.payloadHash == digest) }
            } ?: inconsistentStock()
        }
        var found: StreamedSourceObservationV2.Current? = null
        frames { frame ->
            val value = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Current
            if (value?.key == key) {
                localStockCheck(found == null && value.generation == generation && value.payloadHash == digest)
                found = value
            }
        }
        return found ?: inconsistentStock()
    }

    internal suspend fun intents(consume: suspend (StockIntentV2Wire) -> Unit) {
        decodedIntents?.let { decoded ->
            replayChecked { for (intent in decoded) consume(intent) }
            return
        }
        var decoded = if (replayCollecting) ArrayList<StockIntentV2Wire>() else null
        var bytes = 0L
        frames { frame ->
            val value = (frame as? RetainedCommandFrameV2.Effect)?.value ?: return@frames
            if (value.kind == STOCK_ACTION_EFFECT_V2) {
                val intent = stockDecode(value.payload, StockIntentV2Wire.serializer())
                localStockCheck(value.id == stockIntentId(intent))
                if (decoded != null) {
                    bytes += stockReplayCharge(frame)
                    if (!replayCollecting || bytes > STOCK_INSPECTION_REPLAY_BYTES) decoded = null
                    else decoded?.add(intent)
                }
                consume(intent)
            }
        }
        if (decoded != null && replay != null && decodedIntents == null) decodedIntents = decoded
    }
    internal suspend fun intent(id: DomainId): StockIntentV2Wire? {
        var found: StockIntentV2Wire? = null
        intents { if (stockIntentId(it) == id) { localStockCheck(found == null); found = it } }
        return found
    }
    /** Existing originals keep their exact all-history range commitment. The compact
     * cut has its own selector and its membership must agree with actual BEFORE owners. */
    internal suspend fun reservingPositionMembers(positionId: DomainId,
        consume: suspend (StockRelationalRecordV2) -> Unit) {
        val retaining = StockQueryV2.ReservingPositionMembers(positionId)
        var compact = false
        frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.StockRange
            if (source?.query == retaining) {
                localStockCheck(!compact)
                compact = true
            }
        }
        range(if (compact) retaining else StockQueryV2.PositionMembers(positionId)) { row ->
            if (compact) {
                val reservation = when (val body = row.body) {
                    is StockRelationalBody.Allocation -> body.value.reservationId
                    is StockRelationalBody.Hold -> body.value.reservationId
                    else -> inconsistentStock()
                }
                val owner = before(LocalStockRelationalProfileV2.reservationKey(reservation))?.body
                    as? StockRelationalBody.Reservation ?: inconsistentStock()
                localStockCheck(owner.value.retainsStockClaim)
            }
            consume(row)
        }
    }

    internal suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
        stockRange(query) { index ->
            val record = before(index.identity.key) ?: inconsistentStock()
            val projected = stockIndexOf(scope, record)
            localStockCheck(projected == index, LocalStockFailure.STORAGE_INCONSISTENT)
            consume(record)
        }
    }
    /** The COMPLETE literal owner-observed range of [original]: core stockRange recomputes the
     * per-member chain and terminal over a full traversal. Its complete member list is replayed
     * only beside this inspection's retained verified stream, after the same currentness check. */
    internal suspend fun stockRange(query: StockQueryV2, consume: suspend (StockIndexRecordV2) -> Unit) {
        if (replay != null) ranges[query]?.let { members ->
            replayChecked { for (member in members) consume(member) }
            return
        }
        var members = if (replay != null) ArrayList<StockIndexRecordV2>() else null
        var bytes = 0L
        original.stockRange(query) { index ->
            if (members != null) {
                bytes += 2_048L
                if (bytes > STOCK_INSPECTION_REPLAY_BYTES) members = null else members?.add(index)
            }
            consume(index)
        }
        members?.let { complete ->
            if (replay != null && ranges.size < STOCK_INSPECTION_REPLAY_ENTRIES) ranges[query] = complete
        }
    }
}

internal fun stockIndexOf(scope: com.ukkera.pos.security.BranchScope, record: StockRelationalRecordV2): StockIndexRecordV2? =
    LocalStockRelationalCodecV2.projectRecord(scope, record)

/** Per-inspection retained replay envelope (frames plus derived decodes); larger originals keep
 * the per-access full traversal. This is a memory envelope only, never a stock/row refusal. */
internal const val STOCK_INSPECTION_REPLAY_BYTES: Long = 4L * 1_024 * 1_024
internal const val STOCK_INSPECTION_REPLAY_ENTRIES: Int = 4_096

/** Conservative retained-memory charge: the immutable frame itself plus room for the derived
 * decoded records/intents/before rows/range members that may sit beside it. */
internal fun stockReplayCharge(frame: RetainedCommandFrameV2): Long = 2 * when (frame) {
    is RetainedCommandFrameV2.Normalized -> frame.body.size + 256L
    is RetainedCommandFrameV2.Result -> frame.body.size + 256L
    is RetainedCommandFrameV2.Write -> frame.value.payload.size + 512L + frame.value.schema.length
    is RetainedCommandFrameV2.Claim -> 256L + frame.value.key.namespace.length + frame.value.key.key.length
    is RetainedCommandFrameV2.Job -> frame.value.body.size + 256L + frame.value.kind.length
    is RetainedCommandFrameV2.Effect -> frame.value.payload.size + 256L + frame.value.kind.length
    is RetainedCommandFrameV2.Resource -> 256L
    is RetainedCommandFrameV2.Source -> when (val source = frame.value) {
        is StreamedSourceObservationV2.Aggregate -> source.payload.size + 512L + source.schema.length
        is StreamedSourceObservationV2.Current -> source.payload.size + 512L + source.schema.length
        is StreamedSourceObservationV2.StockMember -> 2_048L
        is StreamedSourceObservationV2.EstateMember -> 2_048L
        else -> 512L
    }
}

internal suspend fun requireStockRelationalPosting(original: RetainedStreamedCommand,
    repository: LocalStockRelationalRepository, traversal: StockOriginalTraversal): LocalStockRelationalInspection {
    val inspection = LocalStockRelationalInspection(original, repository, traversal)
    val key = AggregateKey(StockRelationalKindsV2.POSTING, DomainId(original.identity.producer.operationId.value))
    val record = inspection.write(key) ?: inconsistentStock()
    val posting = record.body as? StockRelationalBody.Posting ?: inconsistentStock()
    localStockCheck(record.generation == Revision(1) && record.previous == null && record.producer == original.identity.producer)
    val (sources, effects) = original.sectionSummaries(StreamedSectionV2.SOURCES, StreamedSectionV2.EFFECTS)
    localStockCheck(posting.sourceCount == sources.count && posting.sourceBytes == sources.bytes && posting.sourceCommitment == sources.commitment &&
        posting.effectCount == effects.count && posting.effectBytes == effects.bytes && posting.effectCommitment == effects.commitment &&
        posting.resultHash == original.identity.resultHash, LocalStockFailure.STORAGE_INCONSISTENT)
    // The descriptor hashes named sections, not the envelope/write which contains itself.
    inspection.frames { frame ->
        val range = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.StockRange
        if (range != null)
            inspection.range(range.query) { /* Complete literal crosswalk, including unused unfavorable candidates. */ }
    }
    return inspection
}

internal fun releaseResolution(value: StockIntentV2Wire.Release): CollectionResolutionReference? {
    if (value.resolutionId == null) {
        localStockCheck(value.orderId == null && value.collectionId == null && value.obligationId == null)
        return null
    }
    return CollectionResolutionReference(value.resolutionId, value.orderId ?: inconsistentStock(),
        value.collectionId ?: inconsistentStock(), value.obligationId ?: inconsistentStock())
}

/** Same immutable scalar identity across kitchen revisions, with the exact literal generation1 write. */
internal suspend fun stockIssueOriginal(first: RetainedStreamedCommand, id: DomainId,
    current: LocalStockIssueHeader): LocalStockIssueOriginal {
    var result: LocalStockIssueOriginal? = null
    first.frames { frame ->
        val write = (frame as? RetainedCommandFrameV2.Write)?.value ?: return@frames
        if (write.key == LocalStockRelationalProfileV2.issueKey(id)) {
            localStockCheck(result == null && write.storageGeneration == Revision(1))
            val record = LocalStockRelationalCodecV2.decode(first.identity.scope, write.key, write.storageGeneration,
                write.schema, write.payload, write.payloadDigest)
            val header = (record.body as? StockRelationalBody.Issue)?.value ?: inconsistentStock()
            localStockCheck(record.producer == first.identity.producer && record.previous == null && header.revision == Revision(1) &&
                header.startedStationIds.isEmpty() && (header.purpose != ValueIssuePurpose.DIRECT_RECIPE || header.disposition == KitchenDisposition.ACTIVE) &&
                IssueV2Wire.from(copyIssueHeader(header, current.revision, current.startedStationIds, current.disposition)) == IssueV2Wire.from(current))
            result = LocalStockIssueOriginal(header, record.generation, record.digest, first)
        }
    }
    return result ?: inconsistentStock()
}

internal suspend fun requireResource(stock: LocalStockRelationalInspection,
    resource: com.ukkera.pos.recovery.RecoveryResourceKey) {
    requireStockResourceMembers(stock, setOf(resource))
}

/** Exact literal membership in one complete stream. Counts saturate at two so
 * duplicate detection cannot overflow. The original duplicate/missing refusal
 * reasons and first-required-alias order remain unchanged within each batch. */
private suspend fun requireStockResourceMembers(stock: LocalStockRelationalInspection,
    selected: Set<com.ukkera.pos.recovery.RecoveryResourceKey>) {
    if (selected.isEmpty()) return
    localStockCheck(selected.size <= 16)
    if (stock.checkReplayedResourceMembers(selected)) return
    val counts = selected.associateWith { 0 }.toMutableMap()
    stock.frames { frame ->
        val resource = (frame as? RetainedCommandFrameV2.Resource)?.value ?: return@frames
        val count = counts[resource] ?: return@frames
        if (count < 2) counts[resource] = count + 1
    }
    for (resource in selected) {
        localStockCheck(counts.getValue(resource) <= 1)
        localStockCheck(counts.getValue(resource) == 1, LocalStockFailure.STORAGE_INCONSISTENT)
    }
}

/** Every required alias must occur exactly once in the actual complete original.
 * Repeated observations share only the current finite batch, never a retained
 * membership proof. No stock-size alias set or command-wide row limit is added. */
internal suspend fun requireStockResourcesPresent(stock: LocalStockRelationalInspection) {
    val selected = linkedSetOf<com.ukkera.pos.recovery.RecoveryResourceKey>()
    suspend fun flush() {
        if (selected.isEmpty()) return
        requireStockResourceMembers(stock, selected)
        selected.clear()
    }
    stockInspectionResourceAliases(stock) { resource ->
        selected += resource
        if (selected.size == 16) flush()
    }
    flush()
}

/** Shared literal alias projection used in both directions; no opaque summary supplies membership. */
internal suspend fun stockInspectionResourceAliases(stock: LocalStockRelationalInspection,
    consume: suspend (com.ukkera.pos.recovery.RecoveryResourceKey) -> Unit) {
    suspend fun authorization(id: DomainId) { consume(com.ukkera.pos.recovery.RecoveryResourceKey(
        com.ukkera.pos.recovery.RecoveryResourceKind.AUTHORIZATION, id)) }
    authorization(stock.original.identity.producer.originalActorId)
    stock.records { stockResourceAliases(it.key, it.body, consume) }
    stock.frames { frame ->
        val source = (frame as? RetainedCommandFrameV2.Source)?.value as? StreamedSourceObservationV2.Aggregate ?: return@frames
        if (source.key.kind in StockRelationalKindsV2.all) {
            val row = LocalStockRelationalCodecV2.decode(stock.scope, source.key, source.generation, source.schema, source.payload, source.payloadHash)
            stockResourceAliases(row.key, row.body, consume)
        } else if (source.key.kind == LocalStockStoreProfile.SERIAL_ORIGIN) {
            val envelope = stockDecode(source.payload, StockRecordWire.serializer())
            val serial = stockBody(envelope.body, StockSerialWire.serializer())
            serial.registration?.restore()?.let { for (resource in serialRegistrationResources(it)) consume(resource) }
        }
    }
    stock.intents { intent -> when (intent) {
        is StockIntentV2Wire.Line -> {
            for (stamp in intent.authority.itemSources) authorization(stamp.id)
            for (stamp in intent.authority.warehouseSources) authorization(stamp.id)
        }
        is StockIntentV2Wire.ExpireSweep -> consume(com.ukkera.pos.recovery.RecoveryResourceKey(
            com.ukkera.pos.recovery.RecoveryResourceKind.STOCK, intent.sweepId))
        is StockIntentV2Wire.Restore -> stockRestorationResources(intent.request(), consume)
        is StockIntentV2Wire.RetailReturn -> stockRetailReturnResources(intent.request(), consume)
        else -> Unit
    } }
}

/** Exact finite ownership set, NOT acceptance by prefix or by membership in this set. */
internal val stockOwnedClaimNamespaces: Set<String> get() = LocalStockStoreProfile.inventoryClaimNamespaces + setOf(
    LocalStockStoreProfile.DOCUMENT_CLAIM, LocalStockStoreProfile.ALLOWANCE_CLAIM,
    LocalStockStoreProfile.RECEIPT_LINE_CLAIM, LocalStockStoreProfile.COUNT_SURPLUS_CLAIM,
    LocalStockStoreProfile.SERIAL_ID_CLAIM, LocalStockStoreProfile.SERIAL_CODE_CLAIM)

/** Bounded repeated scans avoid a stock-size Set; returned values are the actual original rows. */
internal suspend fun stockRequiredAuthoritySources(stock: LocalStockRelationalInspection,
    consume: suspend (StreamedSourceObservationV2.Current) -> Unit) {
    stock.intents { intent ->
        if (intent is StockIntentV2Wire.Line) {
            for (stamps in listOf(intent.authority.itemSources, intent.authority.warehouseSources)) {
                localStockCheck(stamps.size in 1..16 && stamps.map { it.kind to it.id }.distinct().size == stamps.size)
                for (stamp in stamps) {
                    val key = AggregateKey(stamp.kind, stamp.id)
                    localStockCheck(key.kind !in StockRelationalKindsV2.all)
                    consume(stock.authoritySource(key, stamp.revision, PayloadDigest(stamp.digest)))
                }
            }
        }
    }
}
