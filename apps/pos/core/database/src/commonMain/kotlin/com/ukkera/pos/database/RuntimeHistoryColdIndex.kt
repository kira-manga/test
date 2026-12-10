package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/** Indexed DATA from the one complete native transcript. The index crossmatches the
 * independently traversed physical rows; it does not replace event semantics, native
 * custody, authorization replay, business producers or the scanner's final closure.
 * No decoded value from this class is an original-command or permission capability. */
internal class RuntimeHistoryColdIndex(
    private val transcript: RuntimeHistoryColdTranscript,
    private val receiptClassifier: RuntimeRetailCustomerReceiptEventClassifier?,
) : RuntimeHistoryColdBusinessStore {
    private val records = transcript.records
    private val indexData = transcript.indexData
    private val aggregateIndexData = transcript.aggregateIndexData
    private val directory = transcript.directoryData
    private val stockSelectors = transcript.stockSelectorData
    private val receiptIndexData = transcript.receiptIndexData
    private val matchedVersions = transcript.matchedVersions
    private val reservationTimeline = transcript.reservationTimeline
    private val scopeKey = session.original.record.allocation.coordinates.scope.storageKey()
    private var receiptEventsGrouped = receiptClassifier != null
    private var receiptClaimsGrouped = true
    // Keep per-table census capture checks and replay locators in separate bounded
    // indexes, all charged to the same native read's memory budget. Large strict
    // 1-to-1 bijection tables (ROW_VERSION, ROW_TIP, AGGREGATE, CLAIM) and
    // EVENT_MUTATIONS<->LINEAGE use 256-bit additive multiset hashes keyed with a
    // fresh per-capture 256-bit CSPRNG salt instead of spilling transient
    // verification tables to the encrypted workspace.
    private val captureCensus: Array<RuntimeHistoryColdIndexStore?> = Array(RuntimeHistoryTableV2.entries.size) { ordinal ->
        val table = RuntimeHistoryTableV2.entries[ordinal]
        if (table in BIJECTION_CENSUS_TABLES ||
            table == RuntimeHistoryTableV2.STATE_NODE ||
            table == RuntimeHistoryTableV2.ORDINARY_COMMIT_WITNESS
        ) null else RuntimeHistoryColdIndexStore(records)
    }
    private val eventMutationsExpected: ColdBijectionHashV2
    private val eventMutationsLineage: ColdBijectionHashV2
    private val rowVersionCensus: ColdBijectionHashV2
    private val rowVersionFromEvents: ColdBijectionHashV2
    private val rowVersionFromLineage: ColdBijectionHashV2
    private val rowTipCensus: ColdBijectionHashV2
    private val rowTipFromLineage: ColdBijectionHashV2
    private val aggregateCensus: ColdBijectionHashV2
    private val aggregateFromLineageCurrent: ColdBijectionHashV2
    private val claimCensus: ColdBijectionHashV2
    private val claimFromLineageCurrent: ColdBijectionHashV2

    init {
        val bijectionSalt = coldBijectionRandomSalt()
        try {
            eventMutationsExpected = ColdBijectionHashV2(bijectionSalt)
            eventMutationsLineage = ColdBijectionHashV2(bijectionSalt)
            rowVersionCensus = ColdBijectionHashV2(bijectionSalt)
            rowVersionFromEvents = ColdBijectionHashV2(bijectionSalt)
            rowVersionFromLineage = ColdBijectionHashV2(bijectionSalt)
            rowTipCensus = ColdBijectionHashV2(bijectionSalt)
            rowTipFromLineage = ColdBijectionHashV2(bijectionSalt)
            aggregateCensus = ColdBijectionHashV2(bijectionSalt)
            aggregateFromLineageCurrent = ColdBijectionHashV2(bijectionSalt)
            claimCensus = ColdBijectionHashV2(bijectionSalt)
            claimFromLineageCurrent = ColdBijectionHashV2(bijectionSalt)
        } finally {
            bijectionSalt.fill(0)
        }
    }
    override val session: SelfOwnedNativeHistoryReadSession get() = transcript.session
    private val census = LongArray(RuntimeHistoryTableV2.entries.size)
    private val censusEnded = BooleanArray(census.size)
    private val live = LongArray(census.size)
    private val movedStockSelector = BooleanArray(census.size)
    private var tips = 0L
    private var businessTips = 0L
    private var eventCount = 0L
    private var mutationCount = 0L
    private var lineageCount = 0L
    private var commands = 0L
    private var eventsEnded = false
    private var lineagesEnded = false
    private var commandsEnded = false
    private var built = false
    private var nextSort = 0L
    private var joined = 0L
    private var joinedMutations = 0L
    private var lastJoinedSequence = 0L
    private var afterLineage: Long? = null
    private var fragmentCopyBytes = 0L

    private data class Location(val version: Long, val image: Long)
    private data class SelectedVersion(val sequence: Long, val ordinal: Int, val location: Location)
    private class ByteKey(val bytes: ByteArray) {
        private val hash = bytes.contentHashCode()
        override fun hashCode(): Int = hash
        override fun equals(other: Any?): Boolean = other is ByteKey && bytes.contentEquals(other.bytes)
    }

    // Keys are borrowed from the enclosing, memory-charged literal dependency scope.
    private class BeforeKeyCut(
        val sequence: Long,
        val context: CoroutineContext,
        val keys: List<ByteArray>,
        val versions: Array<SelectedVersion?>,
        val parent: BeforeKeyCut? = null,
        private val lookup: Map<ByteKey, Int> = HashMap<ByteKey, Int>(keys.size * 2).apply {
            for (index in keys.indices) {
                val bk = ByteKey(keys[index])
                if (bk !in this) this[bk] = index
            }
        },
    ) {
        fun indexOf(key: ByteArray): Int = lookup[ByteKey(key)] ?: -1
    }
    private var beforeKeyCut: BeforeKeyCut? = null
    private var matchedBeforeKeyCut: BeforeKeyCut? = null

    // Bounded LRU cache of verified, immutable matchedVersions payloads when spilled.
    // Reclaimable on cold-memory pressure and wiped on eviction / transcript close.
    private class CachedMatchedPayload(val bytes: ByteArray, val cost: Long)
    private val matchedPayloadCache = linkedMapOf<Pair<Long, Int>, CachedMatchedPayload>()
    private var matchedPayloadCacheBytes = 0L

    internal var flushCapturePage: (suspend () -> Unit)? = null
    private var reclaimingCaptureMemory = false

    init {
        transcript.reclaimMatchedCache = ::evictMatchedPayloadCache
        transcript.matchedCacheBytes = { matchedPayloadCacheBytes }
        for (store in allCaptureIndexStores()) {
            store.onSpillBufferPressure = { requiredFree -> reclaimCaptureMemory(requiredFree) }
            store.onBeforeSpill = { requiredFree, requester -> reclaimCaptureMemory(requiredFree, requester) }
        }
    }

    private fun allCaptureIndexStores(): List<RuntimeHistoryColdIndexStore> = buildList {
        for (store in captureCensus) if (store != null) add(store)
        add(matchedVersions)
        add(aggregateIndexData)
        add(indexData)
        add(stockSelectors)
        add(receiptIndexData)
        add(directory)
    }

    private fun clearBijectionHashes() {
        eventMutationsExpected.clear()
        eventMutationsLineage.clear()
        rowVersionCensus.clear()
        rowVersionFromEvents.clear()
        rowVersionFromLineage.clear()
        rowTipCensus.clear()
        rowTipFromLineage.clear()
        aggregateCensus.clear()
        aggregateFromLineageCurrent.clear()
        claimCensus.clear()
        claimFromLineageCurrent.clear()
    }

    private fun evictMatchedPayloadCache(requiredBytes: Long): Long {
        var remaining = requiredBytes
        var released = 0L
        val iterator = matchedPayloadCache.values.iterator()
        while (remaining > 0L && iterator.hasNext()) {
            val entry = iterator.next()
            iterator.remove()
            entry.bytes.fill(0)
            matchedPayloadCacheBytes -= entry.cost
            remaining -= entry.cost
            released += entry.cost
            records.memory.release(entry.cost)
        }
        return released
    }

    private fun lookupMatchedPayloadCache(sequence: Long, ordinal: Int): ByteArray? {
        val key = sequence to ordinal
        val entry = matchedPayloadCache.remove(key) ?: return null
        matchedPayloadCache[key] = entry
        return entry.bytes
    }

    private fun rememberMatchedPayload(sequence: Long, ordinal: Int, bytes: ByteArray) {
        if (!matchedVersions.isSpilled) return
        val key = sequence to ordinal
        val existing = matchedPayloadCache.remove(key)
        if (existing != null) {
            matchedPayloadCache[key] = existing
            return
        }
        val cost = bytes.size.toLong() + 128L
        if (cost > MAX_MATCHED_PAYLOAD_CACHE_BYTES) return
        val excess = matchedPayloadCacheBytes + cost - MAX_MATCHED_PAYLOAD_CACHE_BYTES
        if (excess > 0L) evictMatchedPayloadCache(excess)
        if (!records.memory.tryMakeRoom(cost, 4L * 1024 * 1024)) return
        records.memory.reserve(cost)
        val copy = try { bytes.copyOf() } catch (failure: Throwable) {
            records.memory.release(cost); throw failure
        }
        matchedPayloadCache[key] = CachedMatchedPayload(copy, cost)
        matchedPayloadCacheBytes += cost
    }
    internal data class EventRange(val first: Long, val afterLast: Long)
    private class Event(val sequence: Long, val start: Long, val changes: Int) {
        var mutations = 0
    }
    private inner class Lineage(val row: RuntimeHistoryRowVersionRowV2, val position: Long, val wire: ByteArray,
        val strictBefore: SelectedVersion?, var firstStockSelectors: List<StockQueryV2> = emptyList(),
        var receiptEvent: Boolean = false) {
        var receiptGroup: String? = null
        var aggregateKind: String? = null
        var claimNamespace: String? = null
        var image = 0L
        var tip = false
        var current = false
        var keyClosed = false
        fun clear() {
            row.key.fill(0); wire.fill(0)
            records.memory.release(MAX_MATCHED_MUTATION_BYTES.toLong())
        }
    }
    private class Command(val sequence: Long, val id: OperationId, val journal: Long) {
        var operation = 0L
    }
    private class CommandVersion(val sequence: Long, val rowId: Long, val digest: String)
    // Bounded locators for the immutable COMMANDS and COMMAND_OPERATION rows.
    // They come from the independently verified native LINEAGE pass of this
    // same snapshot and are released before semantic replay.
    private val commandVersions = mutableMapOf<Pair<RuntimeHistoryTableV2, OperationId>, CommandVersion>()
    private var completeAggregateKinds = true
    private var completeClaimNamespaces = true
    private var event: Event? = null
    private var lineage: Lineage? = null
    private var command: Command? = null

    override fun reserveOwnedBytes(bytes: Long) {
        records.memory.reserve(bytes)
        records.memory.joinRetainedBytes += bytes
    }
    override fun releaseOwnedBytes(bytes: Long) {
        records.memory.release(bytes)
        records.memory.joinRetainedBytes -= bytes
    }
    override fun tryReserveFragmentCopy(bytes: Long): Boolean {
        ready()
        historyShapeV2(bytes > 0L)
        if (bytes > MAX_FRAGMENT_COPY_BYTES - fragmentCopyBytes ||
            bytes > RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes) return false
        records.memory.reserve(bytes)
        fragmentCopyBytes += bytes
        return true
    }

    override fun releaseFragmentCopy(bytes: Long) {
        historyShapeV2(bytes > 0L && bytes <= fragmentCopyBytes)
        records.memory.release(bytes)
        fragmentCopyBytes -= bytes
    }
    override fun reserveOwnedCommand(versions: Int) = records.memory.reserveOwnedCommand(versions)
    override fun releaseOwnedCommand(versions: Int) = records.memory.releaseOwnedCommand(versions)
    override val tipDelta: Long get() { ready(); return businessTips }
    override fun currentCount(table: RuntimeHistoryTableV2): Long {
        ready()
        return if (table == RuntimeHistoryTableV2.BRANCH || table.protectedTable != null) 0 else live[table.ordinal]
    }

    /** Receive the same native DATA as the transcript writer while the input is still owned.
     * Only locators and checked data relationships are indexed here. The completed
     * transcript is independently read by the full history interpreter. */
    suspend fun observeCapturedItem(item: RuntimeHistoryReadItem, position: Long, encodedRow: ByteArray? = null) {
        historyShapeV2(!built && position >= 1L)
        if (lineagesEnded) {
            // Commands need to hydrate exact earlier versions from a complete
            // transcript. Remember where that pass starts and finish it after capture.
            if (afterLineage == null) afterLineage = position
        } else observe(item, position, encodedRow)
    }

    private suspend fun observe(item: RuntimeHistoryReadItem, position: Long, encodedRow: ByteArray? = null) {
        when (item) {
            is RuntimeHistoryReadItem.Row -> row(item, position, encodedRow)
            is RuntimeHistoryReadItem.Boundary -> boundary(item.metadata, position)
            is RuntimeHistoryReadItem.Plaintext -> Unit // Authenticated DATA stays in its exact transcript position.
        }
    }

    suspend fun finishCapture() {
        historyShapeV2(!built && lineagesEnded)
        historyShapeV2(
            eventMutationsExpected.matches(eventMutationsLineage) &&
                rowVersionCensus.matches(rowVersionFromEvents) &&
                rowVersionCensus.matches(rowVersionFromLineage) &&
                rowTipCensus.matches(rowTipFromLineage) &&
                aggregateCensus.matches(aggregateFromLineageCurrent) &&
                claimCensus.matches(claimFromLineageCurrent),
        )
        clearBijectionHashes()
        for (table in RuntimeHistoryTableV2.entries) {
            val store = captureCensus[table.ordinal] ?: continue
            if (store.isClosed) continue
            store.verifyComparisons()
            if (table !in COMMAND_CENSUS_TABLES) store.close()
        }
        val cursor = transcript.openCursor(checkNotNull(afterLineage))
        try {
            while (!commandsEnded) {
                val position = cursor.nextPosition
                val item = cursor.next() ?: malformed()
                observe(item, position)
            }
        } finally {
            clearCommandVersions()
            cursor.close()
        }
        historyShapeV2(transcript.itemCount > 0L &&
            censusEnded.all { it } && eventsEnded && lineagesEnded && commandsEnded &&
            event == null && lineage == null && command == null && eventCount == census[RuntimeHistoryTableV2.EVENT.ordinal] &&
            mutationCount == lineageCount && lineageCount == census[RuntimeHistoryTableV2.ROW_VERSION.ordinal] &&
            tips == census[RuntimeHistoryTableV2.ROW_TIP.ordinal] && commands == census[RuntimeHistoryTableV2.JOURNAL.ordinal] &&
            commands == census[RuntimeHistoryTableV2.OPERATION.ordinal])
        for (table in RuntimeHistoryTableV2.entries.filter { it.application })
            historyShapeV2(live[table.ordinal] == census[table.ordinal])
        // The independent COMMANDS pass also compares its physical rows.
        for (table in COMMAND_CENSUS_TABLES) {
            val store = checkNotNull(captureCensus[table.ordinal])
            store.verifyComparisons()
            store.close()
        }
        indexData.seal()
        aggregateIndexData.seal()
        directory.seal()
        stockSelectors.seal()
        receiptIndexData.seal()
        matchedVersions.seal()
        reservationTimeline.seal()
        for (store in allCaptureIndexStores()) {
            store.onSpillBufferPressure = null
            store.onBeforeSpill = null
        }
        transcript.ensurePostCaptureHeadroom(POST_CAPTURE_REPLAY_HEADROOM_BYTES)
        built = true
    }

    override suspend fun prepareCurrentFoodJoinHeadroom() {
        ready()
        transcript.ensurePostCaptureHeadroom(CURRENT_FOOD_JOIN_HEADROOM_BYTES)
    }

    fun clearPartialCapture() {
        lineage?.clear()
        lineage = null
        clearCommandVersions()
        for (store in allCaptureIndexStores()) {
            store.onSpillBufferPressure = null
            store.onBeforeSpill = null
        }
        clearBijectionHashes()
        for (store in captureCensus) store?.close()
    }

    /** Reclaim capture-phase index memory losslessly to the owned native workspace
     * when combined multi-store buffers crowd out the per-row CAPTURE_RESERVATION
     * or spill-buffer batch headroom. Evicts read cache and flushes pending capture
     * pages/spilled buffers largest-first before spilling unspilled stores. */
    suspend fun reclaimCaptureMemory(requiredFreeBytes: Long, protectedStore: RuntimeHistoryColdIndexStore? = null) {
        if (reclaimingCaptureMemory) return
        reclaimingCaptureMemory = true
        try {
            fun freeBytes(): Long = RuntimeHistoryColdMemory.MAX_BYTES - records.memory.retainedBytes
            val deficit = requiredFreeBytes - freeBytes()
            if (deficit <= 0L) return
            records.memory.reclaimReadCache?.invoke(deficit)
            if (freeBytes() >= requiredFreeBytes) return
            flushCapturePage?.invoke()
            if (freeBytes() >= requiredFreeBytes) return
            val transientStores = buildList {
                for (store in captureCensus) if (store != null && !store.isClosed) add(store)
            }
            val bulkPermanentStores = listOf(
                matchedVersions,
                aggregateIndexData,
            )
            val hotPermanentStores = listOf(
                indexData,
                receiptIndexData,
                stockSelectors,
                directory,
            )
            val allStores = transientStores + bulkPermanentStores + hotPermanentStores
            val spilledStores = allStores
                .filter { it.isSpilled && it.retainedBytes > 0L }
                .sortedByDescending { it.retainedBytes }
            for (store in spilledStores) {
                if (freeBytes() >= requiredFreeBytes) return
                store.flushSpilledBuffers()
            }
            val spillTiers = if (protectedStore == null) {
                listOf(transientStores, bulkPermanentStores, hotPermanentStores)
            } else if (protectedStore in hotPermanentStores) {
                // Keep small hot replay indexes in memory while transient or bulk stores can spill.
                listOf(transientStores, bulkPermanentStores)
            } else {
                listOf(transientStores, bulkPermanentStores.filter { it !== protectedStore })
            }
            for (group in spillTiers) {
                while (freeBytes() < requiredFreeBytes) {
                    val largest = group
                        .filter { !it.isClosed && !it.isSpilled && it !== protectedStore && it.retainedBytes > 0L }
                        .maxByOrNull { it.retainedBytes }
                        ?: break
                    largest.spillNow()
                }
            }
        } finally {
            reclaimingCaptureMemory = false
        }
    }

    private suspend fun row(item: RuntimeHistoryReadItem.Row, position: Long, encodedRow: ByteArray?) {
        val row = item.row
        // Hash the exact canonical bytes the capture just serialized for this row.
        // Each independent native observation still supplies and verifies its own row.
        val rowDigest by lazy(LazyThreadSafetyMode.NONE) { encodedRow?.let { sha256(it) } ?: row.digest() }
        when (item.metadata.pass) {
            NativeHistoryReadPassV2.CENSUS -> {
                historyShapeV2(!censusEnded[row.table.ordinal] && item.metadata.kind == NativeHistoryRowKindV2.PHYSICAL)
                when (row.table) {
                    RuntimeHistoryTableV2.STATE_NODE,
                    RuntimeHistoryTableV2.ORDINARY_COMMIT_WITNESS -> Unit
                    RuntimeHistoryTableV2.ROW_VERSION,
                    RuntimeHistoryTableV2.ROW_TIP,
                    RuntimeHistoryTableV2.AGGREGATE,
                    RuntimeHistoryTableV2.CLAIM -> {
                        val key = row.key()
                        try {
                            when (row.table) {
                                RuntimeHistoryTableV2.ROW_VERSION -> rowVersionCensus.addObservation(row.table.tag, key, row.rowId, rowDigest)
                                RuntimeHistoryTableV2.ROW_TIP -> rowTipCensus.addObservation(row.table.tag, key, row.rowId, rowDigest)
                                RuntimeHistoryTableV2.AGGREGATE -> aggregateCensus.addObservation(row.table.tag, key, row.rowId, rowDigest)
                                RuntimeHistoryTableV2.CLAIM -> claimCensus.addObservation(row.table.tag, key, row.rowId, rowDigest)
                                else -> malformed()
                            }
                        } finally { key.fill(0) }
                    }
                    else -> {
                        val key = row.key()
                        try {
                            val bytes = data { long(row.rowId); digest(rowDigest) }
                            try { checkNotNull(captureCensus[row.table.ordinal]).append(SelfOwnedNativeHistoryDataPartition.OBSERVATION, key, 0, 0, bytes) }
                            finally { bytes.fill(0) }
                        } finally { key.fill(0) }
                    }
                }
                census[row.table.ordinal] = increment(census[row.table.ordinal])
            }
            NativeHistoryReadPassV2.EVENTS -> {
                historyShapeV2(censusEnded.all { it } && !eventsEnded && event == null)
                matchCensus(row, rowDigest)
                val source = row.event()
                try {
                    historyShapeV2(source.sequence == increment(eventCount))
                    event = Event(source.sequence, position, source.changeCount); eventCount = source.sequence
                } finally { source.header.fill(0) }
            }
            NativeHistoryReadPassV2.EVENT_MUTATIONS -> if (row.table == RuntimeHistoryTableV2.ROW_VERSION) {
                recordBijectionObservation(rowVersionFromEvents, row, rowDigest)
                val current = checkNotNull(event)
                val version = row.version()
                try {
                    historyShapeV2(version.sequence == current.sequence && version.ordinal == current.mutations &&
                        current.mutations < current.changes)
                    val wire = RuntimeHistoryCodecV2.encodeMutation(version)
                    try {
                        eventMutationsExpected.addMutation(version.sequence, version.ordinal, sha256(wire))
                    } finally { wire.fill(0) }
                    current.mutations++; mutationCount = increment(mutationCount)
                } finally { version.key.fill(0) }
            }
            NativeHistoryReadPassV2.EVENT_CHUNKS -> matchCensus(row, rowDigest)
            NativeHistoryReadPassV2.LINEAGE -> startLineage(row, position, rowDigest)
            NativeHistoryReadPassV2.LINEAGE_EVENT -> {
                matchCensus(row, rowDigest)
                historyShapeV2(row.number("sequence") == checkNotNull(lineage).row.sequence)
            }
            NativeHistoryReadPassV2.LINEAGE_IMAGE -> {
                val current = checkNotNull(lineage)
                historyShapeV2(current.image == 0L && current.row.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
                matchAfter(current.row, row, rowDigest)
                if (item.metadata.kind == NativeHistoryRowKindV2.PHYSICAL) {
                    historyShapeV2(row.table.immutable && row.table !in BIJECTION_CENSUS_TABLES)
                    matchCensus(row, rowDigest)
                }
                when (row.table) {
                    RuntimeHistoryTableV2.STOCK_POSITION,
                    RuntimeHistoryTableV2.STOCK_ALLOCATION,
                    RuntimeHistoryTableV2.STOCK_RESERVATION,
                    RuntimeHistoryTableV2.STOCK_VALUE -> {
                        val stock = row.runtimeStockIndex()
                        val selectors = stockCandidateSelectors(stock)
                        if (current.row.version == 1L) current.firstStockSelectors = selectors
                        else if (selectors != current.firstStockSelectors) movedStockSelector[row.table.ordinal] = true
                        if (stock is StockIndexRecordV2.Allocation) {
                            if (row.text("scope") != scopeKey || movedStockSelector[row.table.ordinal]) reservationTimeline.clear()
                            else if (current.row.version == 1L && stock.positionId != null)
                                reservationTimeline.observeAllocation(stock.reservationId, current.row.sequence)
                        } else if (stock is StockIndexRecordV2.Reservation) {
                            if (row.text("scope") != scopeKey || stock.identity.key.kind != StockRelationalKindsV2.RESERVATION)
                                reservationTimeline.clear()
                            else reservationTimeline.observeReservation(stock.identity.key.id, current.row.sequence,
                                current.row.version, stock.retainsStockClaim)
                        }
                    }
                    RuntimeHistoryTableV2.AGGREGATE -> {
                        val kind = row.text("kind")
                        if (current.row.version == 1L) current.aggregateKind = kind
                        current.receiptEvent = kind == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND
                        if (current.receiptEvent && current.row.version == 1L && receiptEventsGrouped)
                            current.receiptGroup = classifyReceiptEvent(row)
                    }
                    RuntimeHistoryTableV2.CLAIM -> {
                        val namespace = row.text("namespace")
                        if (current.row.version == 1L) {
                            current.claimNamespace = namespace
                            if (receiptClaimsGrouped) {
                                current.receiptGroup = receiptClaimPrefix(namespace, row.text("key"))
                                    ?.let { "receipt-claim/v1/$it" }
                            }
                        }
                    }
                    RuntimeHistoryTableV2.JOURNAL -> transcript.recordJournalSequence(
                        OperationId(row.text("operationId")), current.row.sequence)
                    else -> Unit
                }
                current.image = position
            }
            NativeHistoryReadPassV2.LINEAGE_TIP -> {
                historyShapeV2(row.table == RuntimeHistoryTableV2.ROW_TIP)
                recordBijectionObservation(rowTipFromLineage, row, rowDigest)
                val current = checkNotNull(lineage)
                val tip = row.tip()
                try {
                    val version = current.row
                    historyShapeV2(!current.tip && tip.tableTag == version.tableTag && tip.key.contentEquals(version.key) &&
                        tip.sequence == version.sequence && tip.ordinal == version.ordinal && tip.version == version.version &&
                        tip.targetRowId == version.afterRowId && tip.rowDigest == version.afterDigest &&
                        (tip.tombstone == 1) == (version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag))
                    current.tip = true; tips = increment(tips)
                    val table = RuntimeHistoryTableV2.fromTag(version.tableTag)
                    if (table != RuntimeHistoryTableV2.BRANCH && table.protectedTable == null && version.sequence > 1)
                        businessTips = increment(businessTips)
                } finally { tip.key.fill(0) }
            }
            NativeHistoryReadPassV2.LINEAGE_CURRENT -> {
                val current = checkNotNull(lineage)
                historyShapeV2(current.tip && !current.current)
                matchAfter(current.row, row, rowDigest)
                when (row.table) {
                    RuntimeHistoryTableV2.AGGREGATE -> recordBijectionObservation(aggregateFromLineageCurrent, row, rowDigest)
                    RuntimeHistoryTableV2.CLAIM -> recordBijectionObservation(claimFromLineageCurrent, row, rowDigest)
                    else -> matchCensus(row, rowDigest)
                }
                rememberCommandVersion(current.row, row)
                current.current = true; live[row.table.ordinal] = increment(live[row.table.ordinal])
            }
            NativeHistoryReadPassV2.COMMANDS -> {
                historyShapeV2(lineagesEnded && !commandsEnded && command == null)
                matchCensus(row, rowDigest)
                val id = OperationId(row.text("operationId"))
                command = Command(commandVersion(row, id), id, position)
            }
            NativeHistoryReadPassV2.COMMAND_OPERATION -> {
                val current = checkNotNull(command)
                historyShapeV2(current.operation == 0L && row.text("operationId") == current.id.value)
                matchCensus(row, rowDigest)
                historyShapeV2(commandVersion(row, current.id) == current.sequence)
                current.operation = position
            }
            NativeHistoryReadPassV2.COMMAND_AUDIT, NativeHistoryReadPassV2.COMMAND_OUTBOX,
            NativeHistoryReadPassV2.COMMAND_FRAGMENT -> matchCensus(row, rowDigest)
            else -> Unit // The unmodified full scanner remains responsible for the other native passes.
        }
    }

    private fun rememberCommandVersion(version: RuntimeHistoryRowVersionRowV2, row: RuntimeHistoryRowViewV2) {
        if (row.table != RuntimeHistoryTableV2.JOURNAL && row.table != RuntimeHistoryTableV2.OPERATION) return
        if (commandVersions.size >= MAX_COMMAND_LOCATORS ||
            !records.memory.tryMakeRoom(COMMAND_LOCATOR_BYTES, 4L * 1024 * 1024)) return
        historyShapeV2(version.version == 1L && version.afterRowId == row.rowId)
        val key = row.table to OperationId(row.text("operationId"))
        historyShapeV2(key !in commandVersions)
        val retained = CommandVersion(version.sequence, row.rowId, checkNotNull(version.afterDigest))
        records.memory.reserve(COMMAND_LOCATOR_BYTES)
        try { commandVersions[key] = retained }
        catch (failure: Throwable) { records.memory.release(COMMAND_LOCATOR_BYTES); throw failure }
    }

    private fun clearCommandVersions() {
        records.memory.release(commandVersions.size * COMMAND_LOCATOR_BYTES)
        commandVersions.clear()
    }

    private suspend fun commandVersion(row: RuntimeHistoryRowViewV2, id: OperationId): Long {
        val captured = commandVersions[row.table to id]
        if (captured != null) {
            historyShapeV2(captured.rowId == row.rowId && captured.digest == row.digest().value)
            return captured.sequence
        }
        // Uncached rows retain the complete native workspace lookup and image check.
        val key = row.key()
        return try {
            withLastVersion(row.table, key, Long.MAX_VALUE) { version ->
                val original = checkNotNull(version)
                historyShapeV2(original.table == row.table && original.descriptor.version == 1L)
                matchAfter(original.descriptor, row)
                original.descriptor.sequence
            }
        } finally { key.fill(0) }
    }

    private suspend fun startLineage(row: RuntimeHistoryRowViewV2, position: Long, rowDigest: PayloadDigest) {
        historyShapeV2(eventsEnded && !lineagesEnded && row.table == RuntimeHistoryTableV2.ROW_VERSION)
        recordBijectionObservation(rowVersionFromLineage, row, rowDigest)
        val value = row.version()
        var retained = false
        try {
            val old = lineage
            var strictBefore: SelectedVersion? = null
            var firstStockSelectors = emptyList<StockQueryV2>()
            var receiptEvent = false
            if (old == null) historyShapeV2(value.version == 1L)
            else {
                val same = old.row.tableTag == value.tableTag && old.row.key.contentEquals(value.key)
                if (same) {
                    historyShapeV2(old.row.sequence <= value.sequence)
                    strictBefore = if (old.row.sequence < value.sequence)
                        SelectedVersion(old.row.sequence, old.row.ordinal, Location(old.position, old.image))
                    else old.strictBefore
                    firstStockSelectors = old.firstStockSelectors
                    receiptEvent = old.receiptEvent
                    historyShapeV2(!old.keyClosed && value.version == old.row.version + 1L &&
                        value.previousVersion == old.row.version && value.previousSequence == old.row.sequence &&
                        value.previousOrdinal == old.row.ordinal)
                    if (old.row.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
                        historyShapeV2(value.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag)
                    else historyShapeV2(value.mutationKind != RuntimeHistoryMutationKindV2.INSERT.tag &&
                        value.beforeRowId == old.row.afterRowId && value.beforeDigest == old.row.afterDigest)
                    if (value.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag)
                        historyShapeV2(value.beforeRowId == value.afterRowId)
                } else historyShapeV2(old.keyClosed && value.version == 1L &&
                    (value.tableTag > old.row.tableTag || value.tableTag == old.row.tableTag && compareBytes(old.row.key, value.key) < 0))
                val finishedTable = if (value.tableTag > old.row.tableTag) RuntimeHistoryTableV2.fromTag(old.row.tableTag) else null
                storeLineage(old); old.clear(); lineage = null
                if (finishedTable != null && finishedTable !in LINEAGE_AND_COMMAND_CENSUS_TABLES) {
                    when (finishedTable) {
                        RuntimeHistoryTableV2.AGGREGATE -> historyShapeV2(aggregateCensus.matches(aggregateFromLineageCurrent))
                        RuntimeHistoryTableV2.CLAIM -> historyShapeV2(claimCensus.matches(claimFromLineageCurrent))
                        else -> {
                            val store = captureCensus[finishedTable.ordinal]
                            if (store != null && !store.isClosed) {
                                store.verifyComparisons()
                                store.close()
                            }
                        }
                    }
                }
            }
            records.memory.reserve(MAX_MATCHED_MUTATION_BYTES.toLong())
            var wire: ByteArray? = null
            try {
                val bytes = RuntimeHistoryCodecV2.encodeMutation(value).also { wire = it }
                historyCapacityV2(bytes.size <= MAX_MATCHED_MUTATION_BYTES)
                eventMutationsLineage.addMutation(value.sequence, value.ordinal, sha256(bytes))
                lineage = Lineage(value, position, bytes, strictBefore, firstStockSelectors, receiptEvent)
                retained = true
            } finally {
                if (!retained) {
                    wire?.fill(0)
                    records.memory.release(MAX_MATCHED_MUTATION_BYTES.toLong())
                }
            }
            lineageCount = increment(lineageCount)
        } finally { if (!retained) value.key.fill(0) }
    }

    private suspend fun storeLineage(value: Lineage) {
        val row = value.row
        historyShapeV2((value.image == 0L) == (row.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) &&
            (!value.keyClosed || value.tip && value.current == (value.image != 0L)))
        val table = RuntimeHistoryTableV2.fromTag(row.tableTag)
        if (row.version == 1L && value.image == 0L && table in STOCK_SELECTOR_TABLES)
            movedStockSelector[table.ordinal] = true
        if (value.image == 0L && (table == RuntimeHistoryTableV2.STOCK_ALLOCATION || table == RuntimeHistoryTableV2.STOCK_RESERVATION))
            reservationTimeline.clear()
        // Classification can narrow a read only when it covered the first key
        // images. Receipt events must be immutable throughout this native read.
        if (table == RuntimeHistoryTableV2.AGGREGATE &&
            (row.version == 1L && value.image == 0L ||
                value.receiptEvent && (row.version != 1L || value.receiptGroup == null))) receiptEventsGrouped = false
        if (table == RuntimeHistoryTableV2.CLAIM && row.version == 1L && value.image == 0L) receiptClaimsGrouped = false
        val bytes = data { long(value.position); long(value.image) }
        try {
            keyIndex(table).append(SelfOwnedNativeHistoryDataPartition.VERSION, row.key, row.sequence, row.ordinal, bytes)
            // Preserve the exact independently matched mutation bytes alongside
            // its verified after-image location. This index is sealed only after
            // completing both passes and all comparisons on this original read.
            val checked = ByteArray(MATCHED_HEADER_BYTES + value.wire.size)
            try {
                bytes.copyInto(checked)
                checked[LOCATION_BYTES] = if (value.image != 0L && value.receiptEvent) 1 else 0
                val earlier = value.strictBefore
                if (earlier != null) {
                    val prior = data {
                        long(earlier.sequence); int(earlier.ordinal)
                        long(earlier.location.version); long(earlier.location.image)
                    }
                    try {
                        historyShapeV2(prior.size == MATCHED_PRIOR_BYTES && earlier.sequence < row.sequence)
                        prior.copyInto(checked, LOCATION_BYTES + 1)
                    } finally { prior.fill(0) }
                }
                value.wire.copyInto(checked, MATCHED_HEADER_BYTES)
                matchedVersions.append(SelfOwnedNativeHistoryDataPartition.MUTATION, MATCHED_VERSIONS, row.sequence, row.ordinal, checked)
            } finally { checked.fill(0) }
            // Only the original journal-absence fallback needs to enumerate
            // versions across keys. All other callers use the complete VERSION
            // index by canonical key; do not duplicate their entire lineage.
            if (table == RuntimeHistoryTableV2.JOURNAL)
                withTableKey(table, "versions") { indexData.append(SelfOwnedNativeHistoryDataPartition.MUTATION, it,
                    row.sequence, row.ordinal, bytes) }
            if (row.version == 1L) {
                // The authenticated scan independently matched this literal first
                // key and its complete mutation. Store the key in the existing
                // before-cut census, avoiding a separate transcript read per
                // candidate. Its actual floor and selected image still rejoin.
                withTableKey(table, "keys") { keyIndex(table).append(SelfOwnedNativeHistoryDataPartition.MUTATION, it,
                    row.sequence, row.ordinal, row.key) }
                if (table == RuntimeHistoryTableV2.AGGREGATE && completeAggregateKinds) {
                    val kind = value.aggregateKind
                    if (kind == null) completeAggregateKinds = false
                    else {
                        val key = aggregateKindKey(kind)
                        try { receiptIndexData.append(SelfOwnedNativeHistoryDataPartition.MUTATION,
                            key, row.sequence, row.ordinal, row.key) }
                        finally { key.fill(0) }
                    }
                }
                if (table == RuntimeHistoryTableV2.CLAIM && completeClaimNamespaces) {
                    val namespace = value.claimNamespace
                    if (namespace == null) completeClaimNamespaces = false
                    else {
                        val key = claimNamespaceKey(namespace)
                        try { receiptIndexData.append(SelfOwnedNativeHistoryDataPartition.MUTATION,
                            key, row.sequence, row.ordinal, row.key) }
                        finally { key.fill(0) }
                    }
                }
                value.receiptGroup?.let { group ->
                    val key = group.encodeToByteArray()
                    try { receiptIndexData.append(SelfOwnedNativeHistoryDataPartition.MUTATION, key, row.sequence, row.ordinal, row.key) }
                    finally { key.fill(0) }
                }
                if (!movedStockSelector[table.ordinal]) for (query in value.firstStockSelectors) {
                    val key = stockCandidateKey(query)
                    try { stockSelectors.append(SelfOwnedNativeHistoryDataPartition.MUTATION, key, row.sequence, row.ordinal, row.key) }
                    finally { key.fill(0) }
                }
            }
            if (row.sequence == 1L && table == RuntimeHistoryTableV2.BRANCH)
                indexData.append(SelfOwnedNativeHistoryDataPartition.SEED, BRANCH_SEED, 1, 0, bytes)
        } finally { bytes.fill(0) }
    }

    private suspend fun boundary(metadata: RuntimeHistoryReadMetadata, position: Long) {
        if (metadata.kind == NativeHistoryRowKindV2.PASS_END) {
            when (metadata.pass) {
                NativeHistoryReadPassV2.CENSUS -> {
                    val table = checkNotNull(metadata.table)
                    historyShapeV2(!censusEnded[table.ordinal]); censusEnded[table.ordinal] = true
                }
                NativeHistoryReadPassV2.EVENTS -> {
                    historyShapeV2(!eventsEnded && event == null)
                    historyShapeV2(rowVersionCensus.matches(rowVersionFromEvents))
                    eventsEnded = true
                    val chunkCensus = captureCensus[RuntimeHistoryTableV2.CHUNK.ordinal]
                    if (chunkCensus != null && !chunkCensus.isClosed) {
                        chunkCensus.verifyComparisons()
                        chunkCensus.close()
                    }
                }
                NativeHistoryReadPassV2.LINEAGE -> {
                    historyShapeV2(!lineagesEnded && eventsEnded)
                    lineage?.let { historyShapeV2(it.keyClosed); storeLineage(it); it.clear() }; lineage = null
                    historyShapeV2(
                        eventMutationsExpected.matches(eventMutationsLineage) &&
                            rowVersionCensus.matches(rowVersionFromLineage) &&
                            rowTipCensus.matches(rowTipFromLineage) &&
                            aggregateCensus.matches(aggregateFromLineageCurrent) &&
                            claimCensus.matches(claimFromLineageCurrent),
                    )
                    lineagesEnded = true
                }
                NativeHistoryReadPassV2.COMMANDS -> { historyShapeV2(!commandsEnded && command == null); commandsEnded = true }
                else -> Unit
            }
            return
        }
        when (metadata.pass) {
            NativeHistoryReadPassV2.EVENT_CHUNKS -> {
                val current = checkNotNull(event)
                historyShapeV2(current.changes == current.mutations)
                val bytes = data { long(current.start); long(position + 1) }
                try { directory.append(SelfOwnedNativeHistoryDataPartition.EVENT, EVENTS, current.sequence, 0, bytes) }
                finally { bytes.fill(0) }
                event = null
            }
            NativeHistoryReadPassV2.LINEAGE -> {
                val current = checkNotNull(lineage)
                historyShapeV2(!current.keyClosed && current.tip && current.current == (current.image != 0L))
                current.keyClosed = true
            }
            NativeHistoryReadPassV2.COMMAND_FRAGMENT -> {
                val current = checkNotNull(command)
                historyShapeV2(current.operation > 0L)
                val bytes = data { long(current.sequence); long(current.journal); long(current.operation) }
                val key = current.id.value.encodeToByteArray()
                try {
                    // Exact operation identity is unique irrespective of event sequence.
                    directory.append(SelfOwnedNativeHistoryDataPartition.COMMAND, key, 0, 0, bytes)
                    directory.append(SelfOwnedNativeHistoryDataPartition.COMMAND, COMMANDS, current.sequence, 0, bytes)
                } finally { key.fill(0); bytes.fill(0) }
                commands = increment(commands); command = null
            }
            else -> Unit
        }
    }

    private fun recordBijectionObservation(target: ColdBijectionHashV2, row: RuntimeHistoryRowViewV2, rowDigest: PayloadDigest) {
        val key = row.key()
        try {
            target.addObservation(row.table.tag, key, row.rowId, rowDigest)
        } finally { key.fill(0) }
    }

    private suspend fun matchCensus(row: RuntimeHistoryRowViewV2, rowDigest: PayloadDigest) {
        val store = captureCensus[row.table.ordinal] ?: malformed()
        val key = row.key()
        try {
            val expected = data { long(row.rowId); digest(rowDigest) }
            try { store.requireMatch(SelfOwnedNativeHistoryDataPartition.OBSERVATION, key, 0, 0, expected) }
            finally { expected.fill(0) }
        } finally { key.fill(0) }
    }

    private fun matchAfter(version: RuntimeHistoryRowVersionRowV2, row: RuntimeHistoryRowViewV2,
        rowDigest: PayloadDigest = row.digest()) {
        historyShapeV2(row.table.tag == version.tableTag && row.rowId == version.afterRowId && rowDigest.value == version.afterDigest)
        val key = row.key()
        try { historyShapeV2(key.contentEquals(version.key)) } finally { key.fill(0) }
    }

    override suspend fun <T> withSeedBranch(use: suspend (RuntimeHistoryRowViewV2) -> T): T {
        ready()
        val location = indexData.withSmallPayload(SelfOwnedNativeHistoryDataPartition.SEED, BRANCH_SEED, 1, 0, 16) {
            readLocation(checkNotNull(it))
        }
        return transcript.withItem(location.image) { item ->
            val row = (item as? RuntimeHistoryReadItem.Row)?.row ?: malformed()
            historyShapeV2(row.table == RuntimeHistoryTableV2.BRANCH); use(row)
        }
    }

    override suspend fun <T> withVersionImage(position: Long, use: suspend (RuntimeHistoryRowViewV2) -> T): T {
        ready()
        return transcript.withItem(position) { item ->
            val row = (item as? RuntimeHistoryReadItem.Row)?.row ?: malformed()
            historyShapeV2(item.metadata.pass == NativeHistoryReadPassV2.LINEAGE_IMAGE)
            use(row)
        }
    }

    override suspend fun <T> withBeforeKeyCut(sequence: Long, keys: List<ByteArray>, use: suspend () -> T): T {
        ready()
        val context = currentCoroutineContext()
        context.ensureActive()
        historyShapeV2(sequence > 1L && keys.size <= SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT)
        if (keys.isEmpty()) return use()
        if (matchedVersions.isSpilled && lookupMatchedPayloadCache(sequence, 0) == null) {
            warmSpilledUpcomingMatched(sequence, 0)
        }
        val versions = arrayOfNulls<SelectedVersion>(keys.size)
        val previous = beforeKeyCut
        val missing = ArrayList<Int>(keys.size)
        for ((index, key) in keys.withIndex()) {
            val earlier = if (previous?.sequence == sequence && previous.context == context)
                previous.indexOf(key) else -1
            val matched = matchedBeforeKeyCut
            val matchedIndex = if (matched?.sequence == sequence && matched.context == context)
                matched.indexOf(key) else -1
            when {
                earlier >= 0 -> {
                    val selected = checkNotNull(previous).versions[earlier]
                    if (matchedIndex >= 0) historyShapeV2(selected == checkNotNull(matched).versions[matchedIndex])
                    versions[index] = selected
                }
                matchedIndex >= 0 -> versions[index] = checkNotNull(matched).versions[matchedIndex]
                else -> missing += index
            }
        }
        // The surrounding cut already authenticated the exact overlapping keys.
        // An incomplete read cannot publish new locators or observed absences.
        for ((data, indexes) in missing.groupBy { keyIndex(NativeHistoryPhysicalRowWireV2.keyTable(keys[it])) }) {
            data.visitFixedKeyFloors(SelfOwnedNativeHistoryDataPartition.VERSION, indexes.map(keys::get), sequence, LOCATION_BYTES) {
                    index, foundSequence, ordinal, bytes ->
                val requested = indexes[index]
                historyShapeV2(versions[requested] == null)
                val location = readLocation(bytes)
                versions[requested] = SelectedVersion(foundSequence, ordinal, location)
            }
        }
        preloadMatchedPayloads(versions, versions.size)
        val imagePositions = LongArray(versions.size)
        var imageCount = 0
        for (version in versions) {
            val image = version?.location?.image ?: 0L
            if (image != 0L) imagePositions[imageCount++] = image
        }
        if (imageCount > 0) transcript.prefetchItems(imagePositions, imageCount)
        val cut = BeforeKeyCut(sequence, context, keys, versions, previous)
        beforeKeyCut = cut
        try { return use() } finally { beforeKeyCut = previous }
    }

    override suspend fun <T> withMatchedVersionImages(sequence: Long, count: Int, mutationWire: (Int) -> ByteArray,
        mutationKey: (Int) -> ByteArray, observe: (Int, Long, Boolean) -> Unit, use: suspend () -> T): T {
        ready()
        val context = currentCoroutineContext()
        context.ensureActive()
        historyShapeV2(sequence > 1L)
        historyCapacityV2(count in 1..RuntimeHistoryProfileV2.MAX_CHANGES)
        val bytes = 256L + count * 192L
        records.memory.reserve(bytes)
        try {
            val keys = ArrayList<ByteArray>(count)
            val keyLookup = HashMap<ByteKey, Int>(count * 2)
            val priors = arrayOfNulls<SelectedVersion>(count)
            visitMatchedVersionImages(sequence, count, mutationWire) { ordinal, image, receipt, before ->
                val key = mutationKey(ordinal)
                val bk = ByteKey(key)
                val previous = keyLookup[bk]
                if (previous == null) {
                    val idx = keys.size
                    priors[idx] = before
                    keys.add(key)
                    keyLookup[bk] = idx
                } else historyShapeV2(priors[previous] == before)
                observe(ordinal, image, receipt)
            }
            preloadMatchedPayloads(priors, keys.size)
            val previousCut = matchedBeforeKeyCut
            val cut = BeforeKeyCut(sequence, context, keys, priors, previousCut, keyLookup)
            matchedBeforeKeyCut = cut
            try { return use() } finally { matchedBeforeKeyCut = previousCut }
        } finally { records.memory.release(bytes) }
    }

    private suspend fun preloadMatchedPayloads(
        versions: Array<SelectedVersion?>,
        count: Int,
    ) {
        if (!matchedVersions.isSpilled || count == 0) return
        val pending = LinkedHashSet<Pair<Long, Int>>()
        for (index in 0 until count) {
            val version = versions[index] ?: continue
            if (lookupMatchedPayloadCache(version.sequence, version.ordinal) != null) continue
            pending += version.sequence to version.ordinal
        }
        if (pending.isEmpty()) return
        val coordinates = pending.toList()
        val maxPerBatch = minOf(
            SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT,
            SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES / MATCHED_RECORD_MAX_BYTES,
        )
        var offset = 0
        while (offset < coordinates.size) {
            val batchSize = minOf(maxPerBatch, coordinates.size - offset)
            val seqs = LongArray(batchSize) { coordinates[offset + it].first }
            val ords = IntArray(batchSize) { coordinates[offset + it].second }
            matchedVersions.visitExactPayloads(
                SelfOwnedNativeHistoryDataPartition.MUTATION,
                MATCHED_VERSIONS,
                seqs,
                ords,
                MATCHED_RECORD_MAX_BYTES,
            ) { index, payload ->
                if (payload != null) rememberMatchedPayload(seqs[index], ords[index], payload)
            }
            offset += batchSize
        }
    }

    private suspend fun warmSpilledUpcomingMatched(fromSequence: Long, fromOrdinal: Int) {
        if (!matchedVersions.isSpilled) return
        val upcomingImages = LongArray(RuntimeHistoryColdTranscript.PAGE_PREFETCH_POSITIONS)
        var upcomingImageCount = 0
        val upcomingPriors = LinkedHashSet<Pair<Long, Int>>()
        val maxTotalBytes = minOf(2 * 1024 * 1024, SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES)
        matchedVersions.visitOrderedRangePayloads(
            SelfOwnedNativeHistoryDataPartition.MUTATION,
            MATCHED_VERSIONS,
            fromSequence,
            fromOrdinal,
            maximumRecords = 1024,
            maximumRecordBytes = MATCHED_RECORD_MAX_BYTES,
            maximumTotalBytes = maxTotalBytes,
        ) { seq, ord, bytes ->
            historyShapeV2(bytes.size > MATCHED_HEADER_BYTES)
            rememberMatchedPayload(seq, ord, bytes)
            val reader = HistoryBinaryReaderV2(bytes, MATCHED_HEADER_BYTES + MAX_MATCHED_MUTATION_BYTES)
            try {
                val version = reader.long()
                val image = reader.long()
                val tag = reader.byte()
                val earlierSequence = reader.long()
                val earlierOrdinal = reader.int()
                val earlierVersion = reader.long()
                val earlierImage = reader.long()
                historyShapeV2(version in 1L..transcript.itemCount && image in 0L..transcript.itemCount &&
                    tag in 0..1 && earlierSequence in 0L until seq && earlierOrdinal >= 0 &&
                    earlierVersion in 0L..transcript.itemCount && earlierImage in 0L..transcript.itemCount)
                if (image != 0L && upcomingImageCount < upcomingImages.size) upcomingImages[upcomingImageCount++] = image
                if (earlierImage != 0L && upcomingImageCount < upcomingImages.size) upcomingImages[upcomingImageCount++] = earlierImage
                if (earlierSequence > 0L && lookupMatchedPayloadCache(earlierSequence, earlierOrdinal) == null) {
                    upcomingPriors += earlierSequence to earlierOrdinal
                }
            } finally { reader.clear() }
        }
        if (upcomingImageCount > 0) transcript.prefetchItems(upcomingImages, upcomingImageCount)
        if (upcomingPriors.isNotEmpty()) {
            val coords = upcomingPriors.toList()
            val maxPerBatch = minOf(
                SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT,
                SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES / MATCHED_RECORD_MAX_BYTES,
            )
            var offset = 0
            while (offset < coords.size) {
                val batchSize = minOf(maxPerBatch, coords.size - offset)
                val seqs = LongArray(batchSize) { coords[offset + it].first }
                val ords = IntArray(batchSize) { coords[offset + it].second }
                matchedVersions.visitExactPayloads(
                    SelfOwnedNativeHistoryDataPartition.MUTATION,
                    MATCHED_VERSIONS,
                    seqs,
                    ords,
                    MATCHED_RECORD_MAX_BYTES,
                ) { index, payload ->
                    if (payload != null) rememberMatchedPayload(seqs[index], ords[index], payload)
                }
                offset += batchSize
            }
        }
    }

    private suspend fun visitMatchedVersionImages(sequence: Long, count: Int, mutationWire: (Int) -> ByteArray,
        observe: (Int, Long, Boolean, SelectedVersion?) -> Unit) {
        warmUpcomingImages(sequence)
        val images = LongArray(RuntimeHistoryColdTranscript.PAGE_PREFETCH_POSITIONS)
        var imagesUsed = 0
        suspend fun addPosition(image: Long) {
            if (image == 0L) return
            images[imagesUsed++] = image
            if (imagesUsed == images.size) {
                transcript.prefetchItems(images, imagesUsed)
                imagesUsed = 0
            }
        }
        suspend fun consumeMatchedRecord(ordinal: Int, bytes: ByteArray, alreadyCached: Boolean) {
            val wire = mutationWire(ordinal)
            historyShapeV2(bytes.size == MATCHED_HEADER_BYTES + wire.size)
            val reader = HistoryBinaryReaderV2(bytes, MATCHED_HEADER_BYTES + MAX_MATCHED_MUTATION_BYTES)
            val (location, receiptEvent, strictBefore) = try {
                val location = Location(reader.long(), reader.long())
                val tag = reader.byte()
                val earlierSequence = reader.long()
                val earlierOrdinal = reader.int()
                val earlierLocation = Location(reader.long(), reader.long())
                historyShapeV2(tag in 0..1 && earlierSequence in 0L until sequence &&
                    earlierOrdinal >= 0 && earlierLocation.image in 0L..transcript.itemCount &&
                    if (earlierSequence == 0L) earlierOrdinal == 0 && earlierLocation == Location(0L, 0L)
                    else earlierLocation.version in 1L..transcript.itemCount)
                for (expected in wire) historyShapeV2(reader.byte() == (expected.toInt() and 0xff))
                reader.end()
                Triple(location, tag == 1, if (earlierSequence == 0L) null
                    else SelectedVersion(earlierSequence, earlierOrdinal, earlierLocation))
            } finally { reader.clear() }
            historyShapeV2(location.version in 1L..transcript.itemCount && location.image in 0L..transcript.itemCount)
            if (!alreadyCached) rememberMatchedPayload(sequence, ordinal, bytes)
            val image = location.image
            observe(ordinal, image, receiptEvent, strictBefore)
            addPosition(image)
            if (strictBefore != null) addPosition(strictBefore.location.image)
        }
        val cut = beforeKeyCut
        if (cut?.sequence == sequence && cut.context == currentCoroutineContext()) {
            for (version in cut.versions) if (version != null) addPosition(version.location.image)
        }
        var first = 0
        while (first < count) {
            if (matchedVersions.isSpilled) {
                var cached = lookupMatchedPayloadCache(sequence, first)
                if (cached == null) {
                    warmSpilledUpcomingMatched(sequence, first)
                    cached = lookupMatchedPayloadCache(sequence, first)
                }
                if (cached != null) {
                    consumeMatchedRecord(first, cached, alreadyCached = true)
                    first++
                    continue
                }
            }
            val limit = minOf(count - first, SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT)
            val sizes = IntArray(limit)
            var size = 0
            var totalBytes = 0L
            while (size < limit) {
                if (matchedVersions.isSpilled && size > 0 && lookupMatchedPayloadCache(sequence, first + size) != null) break
                val wireSize = mutationWire(first + size).size
                historyCapacityV2(wireSize in 1..MAX_MATCHED_MUTATION_BYTES)
                val bytesPerRecord = MATCHED_HEADER_BYTES + wireSize
                if (size > 0 && totalBytes + bytesPerRecord > SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES) break
                sizes[size++] = bytesPerRecord
                totalBytes += bytesPerRecord
            }
            val expectedBytes = if (size == sizes.size) sizes else sizes.copyOf(size)
            matchedVersions.visitOrderedSmallPayloads(SelfOwnedNativeHistoryDataPartition.MUTATION, MATCHED_VERSIONS,
                sequence, first, expectedBytes) { ordinal, bytes ->
                consumeMatchedRecord(ordinal, bytes, alreadyCached = false)
            }
            first += size
        }
        if (imagesUsed > 0) transcript.prefetchItems(images, imagesUsed)
    }

    private var imagesWarmedThrough = 0L

    private suspend fun warmUpcomingImages(sequence: Long) {
        if (sequence <= imagesWarmedThrough) return
        val positions = LongArray(RuntimeHistoryColdTranscript.PAGE_PREFETCH_POSITIONS)
        var size = 0
        var last = sequence
        // Plan from confirmed locations in this read only. Every later command
        // still compares the independent mutation wire and opens its own image.
        matchedVersions.visitMemoryPrefix(SelfOwnedNativeHistoryDataPartition.MUTATION, MATCHED_VERSIONS,
            sequence, sequence + 64L, positions.size / 2) { record ->
            matchedVersions.withPayload(record) { bytes ->
                historyShapeV2(bytes.size > MATCHED_HEADER_BYTES)
                val reader = HistoryBinaryReaderV2(bytes, MATCHED_HEADER_BYTES + MAX_MATCHED_MUTATION_BYTES)
                try {
                    val version = reader.long()
                    val image = reader.long()
                    val tag = reader.byte()
                    val earlierSequence = reader.long()
                    val earlierOrdinal = reader.int()
                    val earlierVersion = reader.long()
                    val earlierImage = reader.long()
                    historyShapeV2(version in 1L..transcript.itemCount && image in 0L..transcript.itemCount &&
                        tag in 0..1 && earlierSequence >= 0L && earlierOrdinal >= 0 &&
                        earlierVersion in 0L..transcript.itemCount && earlierImage in 0L..transcript.itemCount)
                    if (image != 0L && size < positions.size) positions[size++] = image
                    if (earlierImage != 0L && size < positions.size) positions[size++] = earlierImage
                    last = record.sequence
                } finally { reader.clear() }
            }
        }
        if (size > 0) transcript.prefetchItems(positions, size)
        imagesWarmedThrough = last
    }

    override suspend fun <T> withBefore(table: RuntimeHistoryTableV2, canonicalKey: ByteArray,
        beforeSequenceExclusive: Long, use: suspend (RuntimeBusinessHistoryJoin.Mutation?) -> T): T {
        ready(); RuntimeHistoryRowCodecV2.requireKey(table, canonicalKey)
        return withLastVersion(table, canonicalKey, beforeSequenceExclusive) { value ->
            historyShapeV2(value == null || value.table == table); use(value)
        }
    }

    private suspend fun <T> withLastVersion(table: RuntimeHistoryTableV2, key: ByteArray, before: Long,
        use: suspend (RuntimeBusinessHistoryJoin.Mutation?) -> T): T {
        historyShapeV2(lineagesEnded && before > 0L)
        val selection = selectBefore(table, key, before) ?: return use(null)
        return withMutation(selection.location, { readMatchedBefore(selection, key) }) { use(it) }
    }

    private suspend fun selectBefore(table: RuntimeHistoryTableV2, key: ByteArray, before: Long): SelectedVersion? {
        val context = currentCoroutineContext()
        context.ensureActive()
        var cut = beforeKeyCut
        while (cut != null) {
            if (cut.sequence == before && cut.context == context) {
                val index = cut.indexOf(key)
                if (index >= 0) return cut.versions[index]
            }
            cut = cut.parent
        }
        var matched = matchedBeforeKeyCut
        while (matched != null) {
            if (matched.sequence == before && matched.context == context) {
                val index = matched.indexOf(key)
                if (index >= 0) return matched.versions[index]
            }
            matched = matched.parent
        }
        return keyIndex(table).withFixedFloorPayload(SelfOwnedNativeHistoryDataPartition.VERSION, key, before,
            LOCATION_BYTES) { sequence, ordinal, bytes ->
            SelectedVersion(sequence, ordinal, readLocation(bytes))
        }
    }


    private suspend fun readMatchedBefore(selection: SelectedVersion, key: ByteArray? = null): RuntimeBusinessHistoryJoin.Mutation {
        // The exact row-version wire has already been read and crossmatched in both
        // native passes. Bind it back to this key's independently selected floor,
        // then hydrate the actual AFTER image through the usual row checks.
        lookupMatchedPayloadCache(selection.sequence, selection.ordinal)?.let { cached ->
            return decodeMatchedBeforePayload(cached, selection, key)
        }
        return matchedVersions.withExactPayload(SelfOwnedNativeHistoryDataPartition.MUTATION, MATCHED_VERSIONS,
            selection.sequence, selection.ordinal, MATCHED_RECORD_MAX_BYTES) { bytes ->
            rememberMatchedPayload(selection.sequence, selection.ordinal, bytes)
            decodeMatchedBeforePayload(bytes, selection, key)
        } ?: malformed()
    }

    private fun decodeMatchedBeforePayload(
        bytes: ByteArray,
        selection: SelectedVersion,
        key: ByteArray?,
    ): RuntimeBusinessHistoryJoin.Mutation {
        historyShapeV2(bytes.size > MATCHED_HEADER_BYTES)
        val prefix = bytes.copyOfRange(0, LOCATION_BYTES)
        try { historyShapeV2(readLocation(prefix) == selection.location) } finally { prefix.fill(0) }
        historyShapeV2(bytes[LOCATION_BYTES].toInt() in 0..1)
        val wire = bytes.copyOfRange(MATCHED_HEADER_BYTES, bytes.size)
        try {
            val descriptor = RuntimeHistoryCodecV2.decodeMutation(wire)
            try {
                historyShapeV2(descriptor.sequence == selection.sequence && descriptor.ordinal == selection.ordinal &&
                    (key == null || descriptor.key.contentEquals(key)))
                return RuntimeBusinessHistoryJoin.Mutation(descriptor, wire)
            } catch (failure: Throwable) { descriptor.key.fill(0); throw failure }
        } catch (failure: Throwable) { wire.fill(0); throw failure }
    }

    private inner class MutationLoan(val value: RuntimeBusinessHistoryJoin.Mutation, val bytes: Long) {
        private var closed = false
        fun close() {
            if (closed) return
            closed = true
            try { value.clear() } finally { records.memory.release(bytes) }
        }
    }

    private suspend fun mutation(location: Location,
        readVersion: (suspend () -> RuntimeBusinessHistoryJoin.Mutation)? = null): MutationLoan {
        // Descriptor/key/wire and fixed object overhead are reserved before decoding.
        val reservation = 16_384L
        records.memory.reserve(reservation)
        var mutation: RuntimeBusinessHistoryJoin.Mutation? = null
        var transferred = false
        try {
            val value = (readVersion?.invoke() ?: transcript.withItem(location.version) { item ->
                val row = (item as? RuntimeHistoryReadItem.Row)?.row ?: malformed()
                historyShapeV2(item.metadata.pass == NativeHistoryReadPassV2.LINEAGE && row.table == RuntimeHistoryTableV2.ROW_VERSION)
                val descriptor = row.version()
                try { RuntimeBusinessHistoryJoin.Mutation(descriptor, RuntimeHistoryCodecV2.encodeMutation(descriptor)) }
                catch (failure: Throwable) { descriptor.key.fill(0); throw failure }
            }).also { mutation = it }
            historyShapeV2((location.image == 0L) == (value.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag))
            // The complete capture already crosschecked this location against
            // both independent mutation passes. The consumer opens and checks
            // the physical row in its own loan before reading any image fields.
            value.coldImagePosition = location.image
            // This is the live result of the independent EVENTS/LINEAGE match performed
            // by this index builder, not a deserialized joined/authorization flag.
            value.seen = true
            return MutationLoan(value, reservation).also { transferred = true }
        } finally { if (!transferred) { mutation?.clear(); records.memory.release(reservation) } }
    }

    private suspend fun <T> withMutation(location: Location,
        readVersion: (suspend () -> RuntimeBusinessHistoryJoin.Mutation)? = null,
        use: suspend (RuntimeBusinessHistoryJoin.Mutation) -> T): T {
        val loan = mutation(location, readVersion)
        return try { use(loan.value) } finally { loan.close() }
    }

    override fun hasJournalOperationBefore(operation: OperationId, beforeSequenceExclusive: Long): Boolean? {
        ready()
        return transcript.hasJournalOperationBefore(operation, beforeSequenceExclusive)
    }

    override suspend fun openEarlierVersions(table: RuntimeHistoryTableV2, canonicalKey: ByteArray?,
        beforeSequenceExclusive: Long): RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation> {
        ready(); historyShapeV2(beforeSequenceExclusive > 0L &&
            (canonicalKey != null || table == RuntimeHistoryTableV2.JOURNAL))
        val source = if (canonicalKey != null) keyIndex(table) else indexData
        if (canonicalKey != null) RuntimeHistoryRowCodecV2.requireKey(table, canonicalKey)
        if (source.isSpilled) {
            val partition = if (canonicalKey != null) SelfOwnedNativeHistoryDataPartition.VERSION
                else SelfOwnedNativeHistoryDataPartition.MUTATION
            val rangeKey = if (canonicalKey != null) canonicalKey.copyOf()
                else "versions/${table.tag}/v1".encodeToByteArray()
            return mutationCursor(object : RuntimeHistoryColdCursor<Location> {
                private val buffered = ArrayDeque<Location>()
                private var nextSeq = 0L
                private var nextOrd = 0
                private var ended = false
                private var closed = false
                private suspend fun refill() {
                    var received = 0
                    source.visitOrderedRangePayloads(partition, rangeKey, nextSeq, nextOrd,
                        LOCATION_BATCH_SIZE, LOCATION_BYTES, LOCATION_BATCH_SIZE * LOCATION_BYTES) { seq, ord, bytes ->
                        received++
                        if (seq >= beforeSequenceExclusive) {
                            ended = true
                            return@visitOrderedRangePayloads
                        }
                        historyShapeV2(bytes.size == LOCATION_BYTES)
                        buffered.addLast(readLocation(bytes))
                        if (ord == Int.MAX_VALUE) {
                            nextSeq = seq + 1L
                            nextOrd = 0
                        } else {
                            nextSeq = seq
                            nextOrd = ord + 1
                        }
                    }
                    if (received == 0) ended = true
                }
                override suspend fun next(): Location? {
                    historyShapeV2(!closed)
                    if (buffered.isEmpty() && !ended) refill()
                    return if (buffered.isEmpty()) null else buffered.removeFirst()
                }
                override suspend fun close() {
                    if (closed) return
                    closed = true
                    buffered.clear()
                    rangeKey.fill(0)
                }
            }) { mutation(it) }
        }
        val cursor = if (canonicalKey != null) {
            source.openCursor(SelfOwnedNativeHistoryDataPartition.VERSION, canonicalKey)
        } else withTableKey(table, "versions") { source.openCursor(SelfOwnedNativeHistoryDataPartition.MUTATION, it) }
        return mutationCursor(object : RuntimeHistoryColdCursor<Location> {
            private var ended = false
            override suspend fun next(): Location? {
                if (ended) return null
                val row = cursor.next() ?: return null
                if (row.sequence >= beforeSequenceExclusive) { ended = true; return null }
                historyShapeV2(row.payloadBytes == LOCATION_BYTES)
                return source.withPayload(row, ::readLocation)
            }
            override suspend fun close() = cursor.close()
        }) { mutation(it) }
    }

    override suspend fun openBeforeRows(table: RuntimeHistoryTableV2, beforeSequenceExclusive: Long,
        order: RuntimeHistoryColdRowOrder): RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation> =
        sortedRowsBefore(table, beforeSequenceExclusive, order)

    override suspend fun openAggregateKindBefore(kind: String, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>? {
        ready()
        if (!completeAggregateKinds) return null
        val key = aggregateKindKey(kind)
        return try {
            sortedRowsBefore(RuntimeHistoryTableV2.AGGREGATE, beforeSequenceExclusive,
                RuntimeHistoryColdRowOrder.AFTER_ROW_ID, key)
        } finally { key.fill(0) }
    }

    private fun aggregateKindKey(kind: String): ByteArray = "aggregate-kind/v1/$kind".encodeToByteArray()

    override suspend fun openClaimNamespaceBefore(namespace: String, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>? {
        ready()
        if (!completeClaimNamespaces) return null
        val key = claimNamespaceKey(namespace)
        return try {
            sortedRowsBefore(RuntimeHistoryTableV2.CLAIM, beforeSequenceExclusive,
                RuntimeHistoryColdRowOrder.AFTER_ROW_ID, key)
        } finally { key.fill(0) }
    }

    private fun claimNamespaceKey(namespace: String): ByteArray = "claim-namespace/v1/$namespace".encodeToByteArray()

    override suspend fun openReceiptEventsBefore(saleId: DomainId, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>? {
        ready()
        if (!receiptEventsGrouped) return null
        val key = receiptEventGroup(saleId).encodeToByteArray()
        return try {
            sortedRowsBefore(RuntimeHistoryTableV2.AGGREGATE, beforeSequenceExclusive, RuntimeHistoryColdRowOrder.AFTER_ROW_ID, key)
        } finally { key.fill(0) }
    }

    override suspend fun openReceiptMembershipBefore(namespace: String, prefix: String, beforeSequenceExclusive: Long):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>? {
        ready()
        if (!receiptClaimsGrouped || receiptClaimPrefix(namespace, prefix) != prefix) return null
        val key = "receipt-claim/v1/$prefix".encodeToByteArray()
        return try {
            sortedRowsBefore(RuntimeHistoryTableV2.CLAIM, beforeSequenceExclusive, RuntimeHistoryColdRowOrder.CANONICAL_KEY, key)
        } finally { key.fill(0) }
    }

    private fun classifyReceiptEvent(row: RuntimeHistoryRowViewV2): String? {
        val scope = session.original.record.allocation.coordinates.scope
        val aggregate = row.aggregate()
        try {
            historyShapeV2(aggregate.scope == scope.storageKey())
            val payload = StoredBytes(aggregate.payload)
            try {
                val literal = StoredAggregate(AggregateKey(aggregate.kind, DomainId(aggregate.id)),
                    Revision(aggregate.revision), aggregate.schema, payload, PayloadDigest(aggregate.payloadHash))
                return receiptClassifier?.candidateSaleId(scope, literal)?.let(::receiptEventGroup)
            } finally { payload.bytes().fill(0) }
        } finally { aggregate.payload.fill(0) }
    }

    private fun receiptEventGroup(saleId: DomainId): String = "receipt-event/v1/${saleId.value}"

    private fun receiptClaimPrefix(namespace: String, key: String): String? {
        if (namespace != RuntimeRetailCustomerReceiptMembershipProfile.MEMBERSHIP_NAMESPACE || !key.startsWith("sale/")) return null
        val saleEnd = key.indexOf('/', startIndex = "sale/".length)
        if (saleEnd < 0 || !key.startsWith("/event/", saleEnd)) return null
        return key.substring(0, saleEnd + "/event/".length)
    }

    private suspend fun sortedRowsBefore(table: RuntimeHistoryTableV2, before: Long, order: RuntimeHistoryColdRowOrder,
        receiptGroup: ByteArray? = null): RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation> =
        sortedBefore(table, before, receiptGroup = receiptGroup) { value -> withImage(value) { row ->
            if (order == RuntimeHistoryColdRowOrder.AFTER_ROW_ID) listOf(StockSqlScalar.Number(row.rowId))
            else table.keyColumns.map { column ->
                when (historyColumnsV2(table).single { it.name == column }.type) {
                    RuntimeSqliteTypeV2.INTEGER -> StockSqlScalar.Number(row.number(column))
                    RuntimeSqliteTypeV2.TEXT -> StockSqlScalar.Text(row.text(column))
                    else -> malformed()
                }
            }
        } }

    private fun stockCandidateSelectors(row: StockIndexRecordV2): List<StockQueryV2> = when (row) {
        is StockIndexRecordV2.Position -> listOf(StockQueryV2.SkuPositions(row.skuId))
        is StockIndexRecordV2.Reservation -> listOf(
            StockQueryV2.OrderReservations(row.orderId),
            StockQueryV2.CollectionReservations(row.collectionId),
        )
        is StockIndexRecordV2.Allocation -> listOfNotNull(
            StockQueryV2.ReservationMembers(row.reservationId),
            row.positionId?.let { StockQueryV2.PositionMembers(it) },
        )
        is StockIndexRecordV2.Value -> listOfNotNull(
            StockQueryV2.PoolValues(row.poolId),
            StockQueryV2.SourceValues(row.sourceId),
            row.issueId?.let { StockQueryV2.IssueValues(it) },
            row.linkedPoolId?.let { StockQueryV2.LinkedValues(it) },
        )
    }

    private fun keyIndex(table: RuntimeHistoryTableV2): RuntimeHistoryColdIndexStore = when (table) {
        RuntimeHistoryTableV2.STOCK_POSITION, RuntimeHistoryTableV2.STOCK_RESERVATION,
        RuntimeHistoryTableV2.STOCK_ALLOCATION, RuntimeHistoryTableV2.STOCK_VALUE -> stockSelectors
        RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM -> aggregateIndexData
        else -> indexData
    }

    private fun stockCandidateKey(query: StockQueryV2): ByteArray =
        "stock-candidates/v1/${stockQueryIdV2(query).value}".encodeToByteArray()

    private suspend fun sortedBefore(table: RuntimeHistoryTableV2, before: Long, candidateQuery: StockQueryV2? = null,
        receiptGroup: ByteArray? = null, activeReservations: List<DomainId>? = null,
        order: suspend (RuntimeBusinessHistoryJoin.Mutation) -> List<StockSqlScalar>?):
        RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation> {
        ready(); historyShapeV2(before > 0L)
        val keyData = if (receiptGroup != null) receiptIndexData else keyIndex(table)
        val useRangeBatch = keyData.isSpilled && activeReservations == null
        val rangeKey: ByteArray? = if (!useRangeBatch) null else when {
            receiptGroup != null -> receiptGroup.copyOf()
            candidateQuery == null -> "keys/${table.tag}/v1".encodeToByteArray()
            else -> stockCandidateKey(candidateQuery)
        }
        val keys: RuntimeHistoryColdCursor<RuntimeHistoryColdIndexStore.Record>? = if (useRangeBatch) null else {
            if (receiptGroup != null) {
                keyData.openCursor(SelfOwnedNativeHistoryDataPartition.MUTATION, receiptGroup)
            } else if (activeReservations != null) {
                openAllocationKeys(activeReservations, before)
            } else if (candidateQuery == null) {
                withTableKey(table, "keys") { keyData.openCursor(SelfOwnedNativeHistoryDataPartition.MUTATION, it) }
            } else {
                val key = stockCandidateKey(candidateQuery)
                try { keyData.openCursor(SelfOwnedNativeHistoryDataPartition.MUTATION, key) }
                finally { key.fill(0) }
            }
        }
        val versionStore = keyIndex(table)
        val batchInput = versionStore.isSpilled || matchedVersions.isSpilled || keyData.isSpilled
        var nextRangeSequence = 0L
        var nextRangeOrdinal = 0
        class PendingSortRow(
            val firstSequence: Long,
            val firstOrdinal: Int,
            val key: ByteArray,
            var selection: SelectedVersion? = null,
            var payload: ByteArray? = null,
            var reservedBytes: Long = 0L,
        ) {
            fun clear() {
                key.fill(0)
                payload?.fill(0)
                payload = null
                if (reservedBytes > 0L) {
                    records.memory.release(reservedBytes)
                    reservedBytes = 0L
                }
            }
        }
        val pendingInput = ArrayDeque<PendingSortRow>()
        var inputExhausted = false
        fun clearPendingInput() {
            while (pendingInput.isNotEmpty()) pendingInput.removeFirst().clear()
        }
        suspend fun refillPendingInput() {
            val batch = ArrayList<PendingSortRow>(SORTED_BATCH_SIZE)
            try {
                if (rangeKey != null) {
                    var received = 0
                    keyData.visitOrderedRangePayloads(
                        SelfOwnedNativeHistoryDataPartition.MUTATION,
                        rangeKey,
                        nextRangeSequence,
                        nextRangeOrdinal,
                        SORTED_BATCH_SIZE,
                        SelfOwnedNativeHistoryWorkspace.MAX_KEY_BYTES,
                        SORTED_KEY_BATCH_BYTES,
                    ) { seq, ord, key ->
                        received++
                        if (seq >= before) {
                            inputExhausted = true
                            return@visitOrderedRangePayloads
                        }
                        RuntimeHistoryRowCodecV2.requireKey(table, key)
                        val cost = key.size.toLong() + 128L
                        records.memory.reserve(cost)
                        val copy = try { key.copyOf() } catch (failure: Throwable) {
                            records.memory.release(cost); throw failure
                        }
                        batch += PendingSortRow(seq, ord, copy, reservedBytes = cost)
                        if (ord == Int.MAX_VALUE) {
                            nextRangeSequence = seq + 1L
                            nextRangeOrdinal = 0
                        } else {
                            nextRangeSequence = seq
                            nextRangeOrdinal = ord + 1
                        }
                    }
                    if (received == 0) inputExhausted = true
                } else {
                    val activeKeys = checkNotNull(keys)
                    while (batch.size < SORTED_BATCH_SIZE) {
                        currentCoroutineContext().ensureActive()
                        val first = activeKeys.next()
                        if (first == null) { inputExhausted = true; break }
                        if (first.sequence >= before) { first.clear(); inputExhausted = true; break }
                        keyData.withPayload(first) { key ->
                            RuntimeHistoryRowCodecV2.requireKey(table, key)
                            val cost = key.size.toLong() + 128L
                            records.memory.reserve(cost)
                            val copy = try { key.copyOf() } catch (failure: Throwable) {
                                records.memory.release(cost); throw failure
                            }
                            batch += PendingSortRow(first.sequence, first.ordinal, copy, reservedBytes = cost)
                        }
                    }
                }
                if (batch.isEmpty()) return
                val batchKeys = batch.map { it.key }
                versionStore.visitFixedKeyFloors(SelfOwnedNativeHistoryDataPartition.VERSION, batchKeys, before, LOCATION_BYTES) {
                        index, foundSequence, ordinal, bytes ->
                    batch[index].selection = SelectedVersion(foundSequence, ordinal, readLocation(bytes))
                }
                val missingIndices = ArrayList<Int>(batch.size)
                val images = LongArray(RuntimeHistoryColdTranscript.PAGE_PREFETCH_POSITIONS)
                var imagesUsed = 0
                for ((index, row) in batch.withIndex()) {
                    val selection = row.selection ?: malformed()
                    historyShapeV2(selection.sequence > row.firstSequence ||
                        (selection.sequence == row.firstSequence && selection.ordinal >= row.firstOrdinal))
                    val cached = lookupMatchedPayloadCache(selection.sequence, selection.ordinal)
                    if (cached != null) {
                        val cost = cached.size.toLong() + 64L
                        records.memory.reserve(cost)
                        val stillCached = lookupMatchedPayloadCache(selection.sequence, selection.ordinal)
                        if (stillCached != null && stillCached === cached) {
                            val copy = try { stillCached.copyOf() } catch (failure: Throwable) {
                                records.memory.release(cost); throw failure
                            }
                            row.payload = copy
                            row.reservedBytes += cost
                        } else {
                            records.memory.release(cost)
                            missingIndices += index
                        }
                    } else {
                        missingIndices += index
                    }
                    val img = selection.location.image
                    if (img != 0L) {
                        images[imagesUsed++] = img
                        if (imagesUsed == images.size) {
                            transcript.prefetchItems(images, imagesUsed)
                            imagesUsed = 0
                        }
                    }
                }
                if (imagesUsed > 0) transcript.prefetchItems(images, imagesUsed)
                if (missingIndices.isNotEmpty()) {
                    val seqs = LongArray(missingIndices.size) { checkNotNull(batch[missingIndices[it]].selection).sequence }
                    val ords = IntArray(missingIndices.size) { checkNotNull(batch[missingIndices[it]].selection).ordinal }
                    matchedVersions.visitExactPayloads(SelfOwnedNativeHistoryDataPartition.MUTATION, MATCHED_VERSIONS,
                        seqs, ords, MATCHED_RECORD_MAX_BYTES) { missIdx, payload ->
                        val actual = payload ?: malformed()
                        rememberMatchedPayload(seqs[missIdx], ords[missIdx], actual)
                        val cost = actual.size.toLong() + 64L
                        records.memory.reserve(cost)
                        val copy = try { actual.copyOf() } catch (failure: Throwable) {
                            records.memory.release(cost); throw failure
                        }
                        val target = batch[missingIndices[missIdx]]
                        target.payload = copy
                        target.reservedBytes += cost
                    }
                }
                for (row in batch) pendingInput.addLast(row)
                batch.clear()
            } finally {
                for (row in batch) row.clear()
            }
        }
        val sorted = try {
            try {
                RuntimeHistoryColdOrder.open(records, increment(nextSort).also { nextSort = it }) {
                    var entry: RuntimeHistoryColdOrder.Entry? = null
                    while (entry == null) {
                        currentCoroutineContext().ensureActive()
                        if (!batchInput) {
                            val first = checkNotNull(keys).next() ?: break
                            if (first.sequence >= before) { first.clear(); break }
                            keyData.withPayload(first) { key ->
                                RuntimeHistoryRowCodecV2.requireKey(table, key)
                                val selection = selectBefore(table, key, before) ?: malformed()
                                val sameVersion = selection.sequence == first.sequence && selection.ordinal == first.ordinal
                                historyShapeV2(selection.sequence > first.sequence ||
                                    (selection.sequence == first.sequence && selection.ordinal >= first.ordinal))
                                val latest = selection.location
                                withMutation(latest, { readMatchedBefore(selection, key) }) { value ->
                                    historyShapeV2(value.table == table && (value.descriptor.version == 1L) == sameVersion)
                                    if (value.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag) {
                                        val tuple = order(value)
                                        if (tuple != null) entry = RuntimeHistoryColdOrder.Entry(tuple, data {
                                            long(latest.version); long(latest.image); long(selection.sequence); int(selection.ordinal)
                                        })
                                    }
                                }
                            }
                        } else {
                            if (pendingInput.isEmpty()) {
                                if (inputExhausted) break
                                refillPendingInput()
                                if (pendingInput.isEmpty()) break
                            }
                            val row = pendingInput.removeFirst()
                            try {
                                val selection = checkNotNull(row.selection)
                                val sameVersion = selection.sequence == row.firstSequence && selection.ordinal == row.firstOrdinal
                                val latest = selection.location
                                val payloadBytes = checkNotNull(row.payload)
                                withMutation(latest, { decodeMatchedBeforePayload(payloadBytes, selection, row.key) }) { value ->
                                    historyShapeV2(value.table == table && (value.descriptor.version == 1L) == sameVersion)
                                    if (value.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag) {
                                        val tuple = order(value)
                                        if (tuple != null) entry = RuntimeHistoryColdOrder.Entry(tuple, data {
                                            long(latest.version); long(latest.image); long(selection.sequence); int(selection.ordinal)
                                        })
                                    }
                                }
                            } finally { row.clear() }
                        }
                    }
                    entry
                }
            } finally { clearPendingInput(); rangeKey?.fill(0) }
        } catch (failure: Throwable) { closeAfterFailure(failure) { keys?.close() }; throw failure }
        try { keys?.close() }
        catch (failure: Throwable) { closeAfterFailure(failure) { sorted.close() }; throw failure }
        val orderReservation = 64L * 1024
        try { records.memory.reserve(orderReservation) }
        catch (failure: Throwable) { closeAfterFailure(failure) { sorted.close() }; throw failure }
        class PreparedSelected(val selection: SelectedVersion, val payload: ByteArray?, var reservedBytes: Long) {
            fun clear() {
                payload?.fill(0)
                if (reservedBytes > 0L) {
                    records.memory.release(reservedBytes)
                    reservedBytes = 0L
                }
            }
        }
        return mutationCursor(object : RuntimeHistoryColdCursor<PreparedSelected> {
            private var previous: List<StockSqlScalar>? = null
            private var closed = false
            private var exhausted = false
            private val buffered = ArrayDeque<PreparedSelected>()

            private suspend fun nextSelection(): SelectedVersion? {
                val entry = sorted.next() ?: return null
                previous?.let { historyShapeV2(RuntimeHistoryColdOrder.compare(it, entry.order) < 0) }
                previous = entry.order.toList()
                return readData(entry.payload) {
                    val location = Location(long(), long())
                    val sequence = long()
                    val ordinal = int()
                    historyShapeV2(location.version in 1..transcript.itemCount && location.image in 1..transcript.itemCount &&
                        sequence in 1 until before && ordinal >= 0)
                    SelectedVersion(sequence, ordinal, location)
                }
            }

            override suspend fun next(): PreparedSelected? {
                if (!matchedVersions.isSpilled) {
                    val selection = nextSelection() ?: return null
                    return PreparedSelected(selection, null, 0L)
                }
                if (buffered.isEmpty() && !exhausted) {
                    val selections = ArrayList<SelectedVersion>(SORTED_OUTPUT_BATCH_SIZE)
                    while (selections.size < SORTED_OUTPUT_BATCH_SIZE) {
                        val next = nextSelection()
                        if (next == null) { exhausted = true; break }
                        selections += next
                    }
                    if (selections.isNotEmpty()) {
                        val images = LongArray(selections.size) { selections[it].location.image }
                        transcript.prefetchItems(images, images.size)
                        val missingIndices = ArrayList<Int>(selections.size)
                        for ((index, selection) in selections.withIndex()) {
                            if (lookupMatchedPayloadCache(selection.sequence, selection.ordinal) == null) {
                                missingIndices += index
                            }
                        }
                        if (missingIndices.isEmpty()) {
                            for (selection in selections) buffered.addLast(PreparedSelected(selection, null, 0L))
                        } else {
                            val fetched = arrayOfNulls<ByteArray>(selections.size)
                            val fetchedCosts = LongArray(selections.size)
                            val seqs = LongArray(missingIndices.size) { selections[missingIndices[it]].sequence }
                            val ords = IntArray(missingIndices.size) { selections[missingIndices[it]].ordinal }
                            try {
                                matchedVersions.visitExactPayloads(SelfOwnedNativeHistoryDataPartition.MUTATION, MATCHED_VERSIONS,
                                    seqs, ords, MATCHED_RECORD_MAX_BYTES) { missIdx, payload ->
                                    val actual = payload ?: malformed()
                                    rememberMatchedPayload(seqs[missIdx], ords[missIdx], actual)
                                    val cost = actual.size.toLong() + 64L
                                    records.memory.reserve(cost)
                                    val copy = try { actual.copyOf() } catch (failure: Throwable) {
                                        records.memory.release(cost); throw failure
                                    }
                                    val targetIdx = missingIndices[missIdx]
                                    fetched[targetIdx] = copy
                                    fetchedCosts[targetIdx] = cost
                                }
                                for (index in selections.indices) {
                                    buffered.addLast(PreparedSelected(selections[index], fetched[index], fetchedCosts[index]))
                                    fetched[index] = null
                                    fetchedCosts[index] = 0L
                                }
                            } finally {
                                for (index in fetched.indices) {
                                    fetched[index]?.fill(0)
                                    if (fetchedCosts[index] > 0L) records.memory.release(fetchedCosts[index])
                                }
                            }
                        }
                    }
                }
                return if (buffered.isEmpty()) null else buffered.removeFirst()
            }

            override suspend fun close() {
                if (closed) return
                closed = true
                while (buffered.isNotEmpty()) buffered.removeFirst().clear()
                try { sorted.close() } finally { previous = null; records.memory.release(orderReservation) }
            }
        }) { prepared ->
            // The sorter only admitted the exact already-matched native version.
            // Reopen the same independently matched wire, rather than reloading
            // its transcript page. The output also reopens the physical image.
            try {
                mutation(prepared.selection.location) {
                    val value = prepared.payload?.let { decodeMatchedBeforePayload(it, prepared.selection, null) }
                        ?: readMatchedBefore(prepared.selection)
                    try {
                        historyShapeV2(value.table == table)
                        value
                    } catch (failure: Throwable) { value.clear(); throw failure }
                }
            } finally { prepared.clear() }
        }
    }

    private fun openAllocationKeys(owners: List<DomainId>, before: Long):
        RuntimeHistoryColdCursor<RuntimeHistoryColdIndexStore.Record> =
        object : RuntimeHistoryColdCursor<RuntimeHistoryColdIndexStore.Record> {
            private val remaining = owners.iterator()
            private var current: RuntimeHistoryColdCursor<RuntimeHistoryColdIndexStore.Record>? = null
            private var closed = false

            override suspend fun next(): RuntimeHistoryColdIndexStore.Record? {
                historyShapeV2(!closed)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val group = current ?: run {
                        if (!remaining.hasNext()) return null
                        val key = stockCandidateKey(StockQueryV2.ReservationMembers(remaining.next()))
                        try { stockSelectors.openCursor(SelfOwnedNativeHistoryDataPartition.MUTATION, key) }
                        finally { key.fill(0) }
                    }.also { current = it }
                    val row = group.next()
                    if (row != null && row.sequence < before) return row
                    row?.clear()
                    group.close()
                    current = null
                }
            }

            override suspend fun close() {
                if (closed) return
                closed = true
                current?.close()
                current = null
            }
        }

    override suspend fun openStockRangeBefore(query: StockQueryV2, beforeSequenceExclusive: Long): RuntimeHistoryColdCursor<StockIndexRecordV2> {
        ready()
        currentCoroutineContext().ensureActive()
        if (query is StockQueryV2.ReservingPositionMembers && beforeSequenceExclusive in 1L..eventCount) {
            return reservationTimeline.withActiveOwners(beforeSequenceExclusive) { owners ->
                if (owners == null) return@withActiveOwners openStockRowsBefore(query, beforeSequenceExclusive)
                // Rejoin the exact command cut even when its proven owner set is empty.
                val cut = eventRange(beforeSequenceExclusive) ?: malformed()
                historyShapeV2(cut.first in 1L..transcript.itemCount && cut.afterLast > cut.first)
                if (owners.isNotEmpty()) return@withActiveOwners openStockRowsBefore(query, beforeSequenceExclusive, owners)
                object : RuntimeHistoryColdCursor<StockIndexRecordV2> {
                    private var closed = false
                    override suspend fun next(): StockIndexRecordV2? {
                        currentCoroutineContext().ensureActive()
                        historyShapeV2(!closed)
                        return null
                    }
                    override suspend fun close() { closed = true }
                }
            }
        }
        return openStockRowsBefore(query, beforeSequenceExclusive)
    }

    private suspend fun openStockRowsBefore(query: StockQueryV2, beforeSequenceExclusive: Long,
        activeReservations: List<DomainId>? = null): RuntimeHistoryColdCursor<StockIndexRecordV2> {
        val table = when (query) {
            StockQueryV2.AllPositions, is StockQueryV2.SkuPositions, is StockQueryV2.Positions, is StockQueryV2.LotPositions -> RuntimeHistoryTableV2.STOCK_POSITION
            StockQueryV2.AllReservations, is StockQueryV2.OrderReservations, is StockQueryV2.CollectionReservations -> RuntimeHistoryTableV2.STOCK_RESERVATION
            is StockQueryV2.PositionMembers, is StockQueryV2.ReservingPositionMembers,
            is StockQueryV2.ReservationMembers -> RuntimeHistoryTableV2.STOCK_ALLOCATION
            is StockQueryV2.PoolValues, is StockQueryV2.SourceValues, is StockQueryV2.IssueValues, is StockQueryV2.LinkedValues -> RuntimeHistoryTableV2.STOCK_VALUE
        }
        // Every non-tombstone image of a key contributed to this check during capture.
        // A key that changed selector uses the original full table traversal for its table.
        val candidates = when (query) {
            is StockQueryV2.SkuPositions ->
                query.takeUnless { movedStockSelector[table.ordinal] }
            is StockQueryV2.Positions ->
                StockQueryV2.SkuPositions(query.skuId).takeUnless { movedStockSelector[table.ordinal] }
            is StockQueryV2.LotPositions ->
                StockQueryV2.SkuPositions(query.skuId).takeUnless { movedStockSelector[table.ordinal] }
            is StockQueryV2.PositionMembers, is StockQueryV2.ReservationMembers,
            is StockQueryV2.OrderReservations, is StockQueryV2.CollectionReservations,
            is StockQueryV2.PoolValues, is StockQueryV2.SourceValues,
            is StockQueryV2.IssueValues, is StockQueryV2.LinkedValues ->
                query.takeUnless { movedStockSelector[table.ordinal] }
            is StockQueryV2.ReservingPositionMembers ->
                StockQueryV2.PositionMembers(query.positionId).takeUnless { movedStockSelector[table.ordinal] }
            else -> null
        }
        val sorted = sortedBefore(table, beforeSequenceExclusive, candidates, activeReservations = activeReservations) { value -> withImage(value) { row ->
            val stock = row.runtimeStockIndex()
            if (!runtimeStockMatchesCoordinates(query, stock)) null
            else if (query is StockQueryV2.ReservingPositionMembers &&
                !reservationRetainsStockBefore(row.text("scope"), (stock as StockIndexRecordV2.Allocation).reservationId,
                    beforeSequenceExclusive)) null
            else runtimeStockOrder(query, stock)
        } }
        return object : RuntimeHistoryColdCursor<StockIndexRecordV2> {
            override suspend fun next(): StockIndexRecordV2? = try {
                sorted.next()?.let { withImage(it) { row -> row.runtimeStockIndex() } }
            } catch (failure: Throwable) { closeAfterFailure(failure) { sorted.close() }; throw failure }
            override suspend fun close() = sorted.close()
        }
    }

    private suspend fun reservationRetainsStockBefore(scopeKey: String, reservationId: DomainId, before: Long): Boolean {
        historyShapeV2(scopeKey == session.original.record.allocation.coordinates.scope.storageKey())
        val table = RuntimeHistoryTableV2.STOCK_RESERVATION
        val cells = listOf(scopeKey, StockRelationalKindsV2.RESERVATION, reservationId.value).map { text ->
            val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
            try { NativeHistoryPhysicalCellV2.Text(bytes) } finally { bytes.fill(0) }
        }
        val key = try { RuntimeHistoryRowCodecV2.encodeKey(table, cells) }
        finally { cells.forEach { it.clear() } }
        try {
            return withBefore(table, key, before) { mutation ->
                val actual = mutation ?: malformed()
                historyShapeV2(actual.seen && actual.descriptor.sequence < before && actual.descriptor.key.contentEquals(key) &&
                    actual.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
                withImage(actual) { row ->
                    val owner = row.runtimeStockIndex() as? StockIndexRecordV2.Reservation ?: malformed()
                    historyShapeV2(row.text("scope") == scopeKey && owner.identity.key.id == reservationId)
                    owner.retainsStockClaim
                }
            }
        } finally { key.fill(0) }
    }

    private fun <T> mutationCursor(source: RuntimeHistoryColdCursor<T>,
        load: suspend (T) -> MutationLoan): RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation> =
        object : RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation> {
            private var current: MutationLoan? = null
            private var closed = false
            override suspend fun next(): RuntimeBusinessHistoryJoin.Mutation? {
                historyShapeV2(!closed)
                try {
                    ready(); current?.close(); current = null
                    return source.next()?.let { load(it).also { loan -> current = loan }.value }
                } catch (failure: Throwable) { closeAfterFailure(failure) { close() }; throw failure }
            }
            override suspend fun close() {
                if (closed) return
                closed = true
                try { source.close() } finally { current?.close(); current = null }
            }
        }

    private suspend fun <T> withImage(value: RuntimeBusinessHistoryJoin.Mutation,
        use: suspend (RuntimeHistoryRowViewV2) -> T): T {
        historyShapeV2(value.seen && value.coldImagePosition > 0L)
        return withVersionImage(value.coldImagePosition) { row ->
            matchAfter(value.descriptor, row)
            use(row)
        }
    }

    internal suspend fun eventRange(sequence: Long): EventRange? {
        ready()
        return directory.withSmallPayload(SelfOwnedNativeHistoryDataPartition.EVENT, EVENTS, sequence, 0, 16) { bytes ->
            bytes?.let { readData(it) { EventRange(long(), long()) } }
        }
    }

    internal suspend fun sequenceForOperation(operationId: OperationId): Long? {
        ready()
        val key = operationId.value.encodeToByteArray()
        return try {
            directory.withSmallPayload(SelfOwnedNativeHistoryDataPartition.COMMAND, key, 0, 0, 24) { bytes ->
                bytes?.let { readData(it) { long().also { long(); long() } } }
            }
        } finally { key.fill(0) }
    }

    private class IndependentCommand(val sequence: Long, val context: CoroutineContext,
        val journal: JournalRow, val operation: OperationRow)

    private var independentCommand: IndependentCommand? = null

    internal suspend fun <T> withIndependentCommand(sequence: Long, use: suspend (JournalRow, OperationRow) -> T): T {
        ready()
        val positions = directory.withSmallPayload(SelfOwnedNativeHistoryDataPartition.COMMAND, COMMANDS, sequence, 0, 24) { bytes ->
            readData(checkNotNull(bytes)) { historyShapeV2(long() == sequence); long() to long() }
        }
        transcript.warmSequential(positions.first)
        transcript.warmSequential(positions.second)
        return transcript.withItem(positions.first) { journalItem ->
            val journal = ((journalItem as? RuntimeHistoryReadItem.Row)?.row ?: malformed()).journal()
            try { transcript.withItem(positions.second) { operationItem ->
                val operation = ((operationItem as? RuntimeHistoryReadItem.Row)?.row ?: malformed()).operation()
                val previous = independentCommand
                independentCommand = IndependentCommand(sequence, currentCoroutineContext(), journal, operation)
                try { use(journal, operation) }
                finally {
                    independentCommand = previous
                    operation.result.fill(0)
                }
            } } finally { journal.envelope.fill(0) }
        }
    }

    override suspend fun markBusinessJoined(header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest,
        producer: StreamedProducerIdentityV2, streamed: RetainedCommandIdentityV2?) {
        ready(); historyShapeV2(header.sequence > lastJoinedSequence)
        val range = checkNotNull(eventRange(header.sequence))
        transcript.withItem(range.first) { item ->
            val row = ((item as? RuntimeHistoryReadItem.Row)?.row ?: malformed()).event()
            try { historyShapeV2(row.eventDigest == eventDigest.value && RuntimeHistoryCodecV2.decodeHeader(row.header) == header) }
            finally { row.header.fill(0) }
        }
        fun requireProducer(journal: JournalRow, operation: OperationRow) {
            historyShapeV2(operation.operationId == producer.operationId.value && operation.actorId == producer.originalActorId.value &&
                operation.command == producer.command.name && operation.commandVersion == producer.command.version &&
                operation.digest == producer.semanticDigest.value && journal.hash == header.commandDigest.value)
        }
        // The chronological caller is still inside this exact independent
        // native row traversal. Compare those same rows after its typed join.
        // Separate earlier-original reads restore the still-owned parent.
        val alreadyRead = independentCommand
        if (alreadyRead?.sequence == header.sequence && alreadyRead.context == currentCoroutineContext())
            requireProducer(alreadyRead.journal, alreadyRead.operation)
        else withIndependentCommand(header.sequence, ::requireProducer)
        if (streamed != null) {
            historyShapeV2(header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && streamed.producer == producer &&
                streamed.scope == session.original.record.allocation.coordinates.scope &&
                streamed.scope.storageKey() == header.scope && streamed.assignmentId == header.assignmentId &&
                streamed.authorityEpoch.value == header.commandEpoch && streamed.sequence.value == header.commandSequence)
        }
        transcript.appendJoinedOperation(header.sequence, producer.operationId, streamed)
        if (streamed != null) transcript.retainJoinedStreamedWriter(header.sequence, streamed)
        lastJoinedSequence = header.sequence; joined = increment(joined)
        joinedMutations = historyAddV2(joinedMutations, header.changeCount.toLong(), RuntimeHistoryProfileV2.MAX_MUTATIONS)
    }

    override suspend fun matchesJoinedStreamedWriter(header: RuntimeHistoryEventHeaderV2,
        mutation: RuntimeBusinessHistoryJoin.Mutation, producer: StreamedProducerIdentityV2): Boolean {
        ready()
        currentCoroutineContext().ensureActive()
        val sequence = mutation.descriptor.sequence
        // withBefore independently matches the literal mutation and image from
        // the same sealed capture. Only the earlier completed chronological
        // writer can record that exact image's producer.
        return sequence > 1L && sequence < header.sequence && mutation.seen &&
            mutation.table == RuntimeHistoryTableV2.AGGREGATE && mutation.coldImagePosition > 0 &&
            mutation.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag &&
            transcript.matchesJoinedStreamedWriter(sequence, header, producer)
    }

    override suspend fun openEarlierOperations(beforeSequenceExclusive: Long): RuntimeHistoryColdCursor<OperationId> {
        ready(); historyShapeV2(beforeSequenceExclusive > 0L)
        val pending = ArrayDeque<Pair<Long, OperationId>>()
        var nextSequence = 0L
        var exhausted = false
        val sorted = try {
            RuntimeHistoryColdOrder.open(records, increment(nextSort).also { nextSort = it }) {
                if (pending.isEmpty() && !exhausted) {
                    var received = 0
                    transcript.visitJoinedOperations(nextSequence, JOINED_OP_BATCH_SIZE) { seq, id ->
                        received++
                        if (seq >= beforeSequenceExclusive) {
                            exhausted = true
                            return@visitJoinedOperations
                        }
                        pending.addLast(seq to id)
                        nextSequence = seq + 1L
                    }
                    if (received == 0) exhausted = true
                }
                if (pending.isEmpty()) null
                else {
                    val (seq, id) = pending.removeFirst()
                    RuntimeHistoryColdOrder.Entry(listOf(StockSqlScalar.Text(id.value)), data { long(seq) })
                }
            }
        } finally {
            pending.clear()
        }
        return object : RuntimeHistoryColdCursor<OperationId> {
            override suspend fun next(): OperationId? {
                try {
                    val value = sorted.next() ?: return null
                    return OperationId((value.order.single() as StockSqlScalar.Text).value)
                } catch (failure: Throwable) { closeAfterFailure(failure) { sorted.close() }; throw failure }
            }
            override suspend fun close() = sorted.close()
        }
    }

    override suspend fun requireBusinessClosure(expectedCommands: Long, expectedMutations: Long) {
        ready()
        historyShapeV2(joined == expectedCommands && joined == commands && joinedMutations == expectedMutations)
        transcript.flushJoinedOperations()
    }

    private fun readLocation(bytes: ByteArray): Location = readData(bytes) { Location(long(), long()) }.also {
        historyShapeV2(it.version in 1..transcript.itemCount && it.image in 0..transcript.itemCount)
    }
    private suspend fun <T> withTableKey(table: RuntimeHistoryTableV2, purpose: String, use: suspend (ByteArray) -> T): T {
        val key = "$purpose/${table.tag}/v1".encodeToByteArray()
        return try { use(key) } finally { key.fill(0) }
    }
    private fun ready() { historyShapeV2(built) }
    private fun increment(value: Long): Long = historyAddV2(value, 1, RuntimeHistoryProfileV2.MAX_DATASET_BYTES)

    companion object {
        private val BIJECTION_CENSUS_TABLES = setOf(
            RuntimeHistoryTableV2.ROW_VERSION,
            RuntimeHistoryTableV2.ROW_TIP,
            RuntimeHistoryTableV2.AGGREGATE,
            RuntimeHistoryTableV2.CLAIM,
        )
        private val COMMAND_CENSUS_TABLES = setOf(
            RuntimeHistoryTableV2.JOURNAL,
            RuntimeHistoryTableV2.OPERATION,
            RuntimeHistoryTableV2.AUDIT,
            RuntimeHistoryTableV2.OUTBOX,
            RuntimeHistoryTableV2.JOURNAL_FRAGMENT,
        )
        private val LINEAGE_AND_COMMAND_CENSUS_TABLES = COMMAND_CENSUS_TABLES + setOf(
            RuntimeHistoryTableV2.EVENT,
            RuntimeHistoryTableV2.ROW_VERSION,
            RuntimeHistoryTableV2.ROW_TIP,
        )
        private val STOCK_SELECTOR_TABLES = setOf(
            RuntimeHistoryTableV2.STOCK_POSITION,
            RuntimeHistoryTableV2.STOCK_RESERVATION,
            RuntimeHistoryTableV2.STOCK_ALLOCATION,
            RuntimeHistoryTableV2.STOCK_VALUE,
        )
        private const val MAX_FRAGMENT_COPY_BYTES = 2L * 1024 * 1024
        private const val MAX_MATCHED_PAYLOAD_CACHE_BYTES = 12L * 1024 * 1024
        private const val SORTED_BATCH_SIZE = 512
        private const val SORTED_KEY_BATCH_BYTES = 512 * 1024
        private const val SORTED_OUTPUT_BATCH_SIZE = 256
        private const val LOCATION_BATCH_SIZE = 512
        private const val JOINED_OP_BATCH_SIZE = 512
        private const val POST_CAPTURE_REPLAY_HEADROOM_BYTES = 32L * 1024 * 1024
        private const val CURRENT_FOOD_JOIN_HEADROOM_BYTES = 40L * 1024 * 1024
        private const val COMMAND_LOCATOR_BYTES = 256L
        private const val MAX_COMMAND_LOCATORS = 16_384
        private const val MAX_MATCHED_MUTATION_BYTES = 2_048
        private const val LOCATION_BYTES = 2 * Long.SIZE_BYTES
        private const val MATCHED_PRIOR_BYTES = 8 + 4 + LOCATION_BYTES
        private const val MATCHED_HEADER_BYTES = LOCATION_BYTES + 1 + MATCHED_PRIOR_BYTES
        private const val MATCHED_RECORD_MAX_BYTES = MATCHED_HEADER_BYTES + MAX_MATCHED_MUTATION_BYTES
        private val EVENTS = "events/v1".encodeToByteArray()
        private val MATCHED_VERSIONS = "matched-versions/v1".encodeToByteArray()
        private val BRANCH_SEED = "branch/v1".encodeToByteArray()
        private val COMMANDS = "commands/v1".encodeToByteArray()
        private inline fun data(write: HistoryBinaryWriterV2.() -> Unit): ByteArray {
            val writer = HistoryBinaryWriterV2(128)
            return try { writer.write(); writer.finish() } finally { writer.clear() }
        }
        private inline fun <T> readData(bytes: ByteArray, read: HistoryBinaryReaderV2.() -> T): T {
            val reader = HistoryBinaryReaderV2(bytes, 128)
            return try { reader.read().also { reader.end() } } finally { reader.clear() }
        }
        private fun compareBytes(a: ByteArray, b: ByteArray): Int {
            for (index in 0 until minOf(a.size, b.size)) {
                val difference = (a[index].toInt() and 255) - (b[index].toInt() and 255)
                if (difference != 0) return difference
            }
            return a.size.compareTo(b.size)
        }
        private fun malformed(): Nothing = throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)

        private suspend fun closeAfterFailure(failure: Throwable, close: suspend () -> Unit) = withContext(NonCancellable) {
            try { close() } catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
        }

    }
}
