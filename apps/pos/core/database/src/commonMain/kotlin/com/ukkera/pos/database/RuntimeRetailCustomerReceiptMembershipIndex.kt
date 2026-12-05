package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.OriginalNativeHistorySnapshot
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeHistoryCustody
import com.ukkera.pos.security.SelfOwnedNativeHistoryReadSession
import com.ukkera.pos.security.SelfOwnedNativeReceiptMembershipData
import com.ukkera.pos.security.SelfOwnedNativeRoomSettlement
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** Main-scan projection only. Its caller closes the independent immutable EVENT census,
 * current census and every genuine main original before finishing. DATA additions are not
 * history proofs; a borrowed earlier-original replay must never receive this builder. */
internal class RuntimeRetailCustomerReceiptMembershipBuilder private constructor(
    private val custody: SelfOwnedNativeHistoryCustody,
    private val index: RuntimeRetailCustomerReceiptMembershipIndex,
    private val classifier: RuntimeRetailCustomerReceiptEventClassifier,
) {
    private var finished = false
    private var incremental = false
    private val pending = ArrayList<BuildingReceipt>()
    val count: Long get() = index.count + pending.size

    internal fun requireClassifier(actual: RuntimeRetailCustomerReceiptEventClassifier) {
        check(classifier === actual)
    }

    suspend fun append(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator) {
        check(!finished)
        currentCoroutineContext().ensureActive()
        val memory = index.sharedMemory
        if (incremental || pending.size == RuntimeRetailCustomerReceiptMembershipTree.BUILD_LIMIT ||
            BUILD_BUFFER_BYTES > RuntimeHistoryColdMemory.MAX_BYTES - memory.retainedBytes) {
            custody.runRoomWork(
                block = {
                    flushInRoom()
                    incremental = true
                    index.appendBuilding(saleId, locator)
                },
                discard = {},
            )
            return
        }
        memory.reserve(BUILD_BUFFER_BYTES)
        try { pending += BuildingReceipt(saleId, locator) }
        catch (failure: Throwable) { memory.release(BUILD_BUFFER_BYTES); throw failure }
    }

    /** Actually closes every independently owned DATA handle before the original read can
     * close. The root remains live DATA; it is never reconstructed from a parked file. */
    suspend fun finish(): RuntimeRetailCustomerReceiptMembershipSeed {
        check(!finished)
        custody.runRoomWork(
            block = {
                flushInRoom()
                index.parkBuiltProjection()
            },
            discard = {},
        )
        finished = true
        return RuntimeRetailCustomerReceiptMembershipSeed(classifier, index.scope, index.sourceRecordDigest, index)
    }

    /** Also owns a finished candidate when scan cleanup fails before delivery. Native
     * lifetime ownership, not this wrapper, retains final artifact/key disposal. */
    suspend fun abort(inWatchedRoom: Boolean = false) = withContext(NonCancellable) {
        try { discardPending() } finally {
            if (inWatchedRoom || !index.needsNativePark()) {
                index.abort()
            } else {
                try {
                    custody.runRoomWork(block = { index.abort() }, discard = {})
                } catch (failure: Throwable) {
                    index.denyUse()
                    throw failure
                }
            }
        }
    }

    private suspend fun flushInRoom() {
        if (pending.isEmpty()) return
        try { index.buildProjection(pending) } finally { discardPending() }
    }

    private fun discardPending() {
        index.sharedMemory.release(pending.size * BUILD_BUFFER_BYTES)
        pending.clear()
    }

    companion object {
        private const val BUILD_BUFFER_BYTES = 1024L
        suspend fun create(
            custody: SelfOwnedNativeHistoryCustody,
            session: SelfOwnedNativeHistoryReadSession,
            classifier: RuntimeRetailCustomerReceiptEventClassifier,
            sharedMemory: RuntimeHistoryColdMemory,
        ): RuntimeRetailCustomerReceiptMembershipBuilder {
            val index = custody.runRoomWork(
                block = { RuntimeRetailCustomerReceiptMembershipIndex.createBuilding(custody, session, sharedMemory) },
                discard = { it.abort() },
            )
            return try { RuntimeRetailCustomerReceiptMembershipBuilder(custody, index, classifier) }
            catch (failure: Throwable) {
                try {
                    if (index.needsNativePark()) custody.runRoomWork(block = { index.abort() }, discard = {})
                    else index.abort()
                } catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
                throw failure
            }
        }
    }
}

/** The already verified main-scan projection, without an admission or native handle. */
internal class BuildingReceipt(val saleId: DomainId, val locator: RuntimeRetailCustomerReceiptEventLocator)

/** One bounded scalar result loan, retained by the actual Room frame until it closes.
 * Locators are inert immutable values, not native or complete-membership capabilities. */
internal class RuntimeRetailCustomerReceiptMembershipSelection internal constructor(
    entries: List<RuntimeRetailCustomerReceiptEventLocator>,
    private val memory: RuntimeHistoryColdMemory,
    private val reserved: Long,
) {
    private var retained: List<RuntimeRetailCustomerReceiptEventLocator>? = entries
    val entries: List<RuntimeRetailCustomerReceiptEventLocator> get() = checkNotNull(retained)
    fun close() {
        if (retained == null) return
        // Drop our loan, without claiming erasure of immutable values delivered as DATA.
        retained = null
        memory.release(reserved)
    }
}

/** Inert copied DATA blocks only. A writer copies the borrowed bytes before return;
 * append transfers a fresh opaque ID. Read borrows the unchanged ID and transfers a buffer
 * that its caller clears; preflight checks availability, never history completeness.
 * This port creates no custody, historical reader, membership admission or usable root. */
internal interface RuntimeRetailCustomerReceiptMembershipBlockStore {
    suspend fun append(bytes: ByteArray): ByteArray
    suspend fun appendBatch(blocks: List<ByteArray>): List<ByteArray> {
        val ids = ArrayList<ByteArray>(blocks.size)
        try {
            for (block in blocks) ids += append(block)
            return ids
        } catch (failure: Throwable) { ids.forEach { it.fill(0) }; throw failure }
    }
    suspend fun read(blockId: ByteArray): ByteArray
    suspend fun readPair(firstId: ByteArray, secondId: ByteArray): Pair<ByteArray, ByteArray> {
        val first = read(firstId)
        try { return first to read(secondId) }
        catch (failure: Throwable) { first.fill(0); throw failure }
    }
    suspend fun preflight()

    companion object {
        const val MAX_BLOCK_BYTES = 65_536
        const val BLOCK_ID_BYTES = 32
    }
}

/** Genuine native lifetime/origin owner. Its DATA tree has no origin or admission API;
 * only this privately acquired owner can park, prepare and bind the exact native resource. */
internal class RuntimeRetailCustomerReceiptMembershipIndex private constructor(
    internal val nativeData: SelfOwnedNativeReceiptMembershipData,
    internal val sharedMemory: RuntimeHistoryColdMemory,
    val scope: BranchScope,
    val sourceRecordDigest: PayloadDigest,
    private val lifetimeId: DomainId,
    private val allocationDigest: PayloadDigest,
    private val tree: RuntimeRetailCustomerReceiptMembershipTree,
    initialState: State,
) {
    private enum class State { BUILDING, PARKED, PREPARING, PREPARED, LIVE, RELEASED }
    private var state = initialState
    private val denied = MutableStateFlow(false)
    private var operation = false
    private var parkStarted = false
    val count: Long get() = tree.count

    internal fun matchesClosedSeed(selectedScope: BranchScope, digest: PayloadDigest): Boolean =
        state == State.PARKED && !denied.value && !operation && tree.isIdle &&
            scope == selectedScope && sourceRecordDigest == digest

    internal fun matchesPreparedAdmission(original: OriginalNativeHistorySnapshot): Boolean =
        state == State.PREPARED && !denied.value && !operation && tree.isIdle &&
            scope == original.record.allocation.coordinates.scope && lifetimeId == original.lifetimeId &&
            allocationDigest == original.record.allocation.digest && sourceRecordDigest == original.recordDigest

    /** Startup alone calls this after the exact actual original read close/reobservation.
     * Mark the reopen attempt before native IO, so partial preparation still has its own
     * cleanup park rather than being confused with the earlier completed build park. */
    internal suspend fun prepareAfterClosedRead(custody: SelfOwnedNativeHistoryCustody,
        original: OriginalNativeHistorySnapshot) {
        check(matchesClosedSeed(original.record.allocation.coordinates.scope, original.recordDigest) &&
            lifetimeId == original.lifetimeId && allocationDigest == original.record.allocation.digest)
        currentCoroutineContext().ensureActive()
        sharedMemory.reserve(WORK_RESERVATION)
        operation = true
        parkStarted = false; state = State.PREPARING
        try {
            custody.prepareReceiptMembershipDataAfterClosedRead(original, nativeData)
            currentCoroutineContext().ensureActive(); check(!denied.value)
            state = State.PREPARED
        } catch (failure: Throwable) { denyUse(); throw failure }
        finally { operation = false; sharedMemory.release(WORK_RESERVATION) }
    }

    internal fun bindAdmitted(original: OriginalNativeHistorySnapshot) {
        check(matchesPreparedAdmission(original))
        state = State.LIVE
    }

    internal fun denyUse() { denied.value = true; tree.denyUse() }

    internal fun needsNativePark(): Boolean = state != State.RELEASED && !parkStarted

    internal suspend fun parkBuiltProjection() {
        check(state == State.BUILDING)
        nativeWork {
            currentCoroutineContext().ensureActive(); check(!denied.value)
            parkStarted = true
            nativeData.park()
            state = State.PARKED
        }
    }

    /** Cleanup does not reopen an original source or retry an uncertain consumed close. */
    internal suspend fun abort(): Unit = withContext(NonCancellable) {
        denyUse()
        if (state == State.RELEASED) return@withContext
        check(!operation && tree.isIdle)
        try {
            if (!parkStarted) {
                parkStarted = true
                nativeData.park()
            }
        } finally { releaseOwnedState() }
    }

    /** Only after actual terminal native cleanup, while no Room frame or operation remains. */
    internal fun releaseAfterNativeClose() {
        denyUse(); check(!operation && tree.isIdle); releaseOwnedState()
    }

    private fun releaseOwnedState() {
        if (state == State.RELEASED) return
        tree.closeData()
        state = State.RELEASED
        sharedMemory.release(INDEX_RESERVATION)
    }

    internal suspend fun select(saleId: DomainId): RuntimeRetailCustomerReceiptMembershipSelection =
        dataWork(State.LIVE) { tree.select(saleId) }

    internal suspend fun canAppend(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator): Boolean =
        dataWork(State.LIVE) { tree.canAppend(saleId, locator) }

    internal suspend fun appendBuilding(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator) {
        dataWork(State.BUILDING) { tree.append(saleId, locator) }
    }

    internal suspend fun buildProjection(receipts: List<BuildingReceipt>) {
        dataWork(State.BUILDING) { tree.build(receipts) }
    }

    /** Called only by the Room owner after actual COMMITTED, normal outer completion and
     * its exact genuine frame-image/original commit crosswalk. No proposal publishes DATA. */
    internal suspend fun appendCommitted(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator) {
        dataWork(State.LIVE) { tree.append(saleId, locator) }
    }

    /** Tree work reserves the shared operation allowance itself; this wrapper never adds
     * a concurrent second operation reservation around the same native DATA operation. */
    private suspend fun <T> dataWork(requiredState: State, use: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        check(state == requiredState && !denied.value && !operation && tree.isIdle)
        operation = true
        try { return use() }
        catch (failure: Throwable) { denyUse(); throw failure }
        finally { operation = false }
    }

    private suspend fun <T> nativeWork(use: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        check(state != State.RELEASED && !denied.value && !operation && tree.isIdle)
        sharedMemory.reserve(WORK_RESERVATION)
        operation = true
        try {
            nativeData.preflight()
            currentCoroutineContext().ensureActive(); check(!denied.value)
            val result = use()
            currentCoroutineContext().ensureActive(); check(!denied.value)
            return result
        } catch (failure: Throwable) { denyUse(); throw failure }
        finally { operation = false; sharedMemory.release(WORK_RESERVATION) }
    }

    private class NativeBlocks(private val data: SelfOwnedNativeReceiptMembershipData):
        RuntimeRetailCustomerReceiptMembershipBlockStore {
        init {
            check(RuntimeRetailCustomerReceiptMembershipBlockStore.MAX_BLOCK_BYTES ==
                SelfOwnedNativeReceiptMembershipData.MAX_BLOCK_BYTES &&
                RuntimeRetailCustomerReceiptMembershipBlockStore.BLOCK_ID_BYTES ==
                SelfOwnedNativeReceiptMembershipData.BLOCK_ID_BYTES)
        }
        override suspend fun append(bytes: ByteArray): ByteArray = data.append(bytes)
        override suspend fun appendBatch(blocks: List<ByteArray>): List<ByteArray> = data.appendBatch(blocks)
        override suspend fun read(blockId: ByteArray): ByteArray = data.read(blockId)
        override suspend fun readPair(firstId: ByteArray, secondId: ByteArray): Pair<ByteArray, ByteArray> =
            data.readPair(firstId, secondId)
        override suspend fun preflight() { data.preflight() }
    }

    companion object {
        private const val INDEX_RESERVATION = 8192L
        private const val WORK_RESERVATION = 2L * 1024 * 1024

        internal suspend fun createBuilding(custody: SelfOwnedNativeHistoryCustody,
            session: SelfOwnedNativeHistoryReadSession, memory: RuntimeHistoryColdMemory): RuntimeRetailCustomerReceiptMembershipIndex =
            acquire(memory, session.original, State.BUILDING) { custody.openReceiptMembershipData(session) }

        /** The caller has already closed the actual initializer's full empty image census
         * and exact native COMMITTED installation crosswalk. Missing parent is not evidence. */
        internal suspend fun afterCommittedInstallation(custody: SelfOwnedNativeHistoryCustody,
            settlement: SelfOwnedNativeRoomSettlement, memory: RuntimeHistoryColdMemory): RuntimeRetailCustomerReceiptMembershipIndex =
            acquire(memory, settlement.original, State.LIVE) { custody.openEmptyReceiptMembershipDataAfterCommittedInstallation(settlement) }

        private suspend fun acquire(memory: RuntimeHistoryColdMemory, original: OriginalNativeHistorySnapshot,
            state: State, open: suspend () -> SelfOwnedNativeReceiptMembershipData): RuntimeRetailCustomerReceiptMembershipIndex {
            memory.reserve(INDEX_RESERVATION)
            var transferred = false
            var data: SelfOwnedNativeReceiptMembershipData? = null
            var tree: RuntimeRetailCustomerReceiptMembershipTree? = null
            var workReserved = false
            try {
                memory.reserve(WORK_RESERVATION); workReserved = true
                data = open()
                currentCoroutineContext().ensureActive()
                tree = RuntimeRetailCustomerReceiptMembershipTree.create(NativeBlocks(checkNotNull(data)), memory)
                val result = RuntimeRetailCustomerReceiptMembershipIndex(checkNotNull(data), memory,
                    original.record.allocation.coordinates.scope, original.recordDigest, original.lifetimeId,
                    original.record.allocation.digest, checkNotNull(tree), state)
                currentCoroutineContext().ensureActive()
                transferred = true
                return result
            } catch (failure: Throwable) {
                tree?.denyUse()
                withContext(NonCancellable) {
                    try { data?.park() } catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
                    try { tree?.closeData() } catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
                }
                throw failure
            } finally {
                if (workReserved) memory.release(WORK_RESERVATION)
                if (!transferred) memory.release(INDEX_RESERVATION)
            }
        }
    }
}

/** One private live authenticated DATA root, created empty and never imported from disk.
 * The compressed binary tree uses (SALE/EVENT namespace bit, canonical UUID), so a path
 * has at most 129 branches. A SALE leaf commits its entire <=64-entry bucket; EVENT leaves
 * establish copied identity uniqueness. Missing blocks fail, never shorten a bucket.
 * Creating or querying this DATA tree establishes no native existence or completeness. */
internal class RuntimeRetailCustomerReceiptMembershipTree private constructor(
    private val blocks: RuntimeRetailCustomerReceiptMembershipBlockStore,
    private val memory: RuntimeHistoryColdMemory,
) {
    private val denied = MutableStateFlow(false)
    private var closed = false
    private var operation = false
    private var root: NodeRef? = null
    private var eventCount = 0L
    val count: Long get() = eventCount
    val isIdle: Boolean get() = !operation

    fun denyUse() { denied.value = true }

    /** Clears only owned live DATA/accounting after operations finish. Independent result
     * loans keep their own reservations; no native handle is closed or retried here. */
    fun closeData() {
        denyUse(); check(!operation)
        if (closed) return
        root?.clear(); root = null; eventCount = 0L; closed = true
        memory.release(TREE_RESERVATION)
    }

    suspend fun select(saleId: DomainId): RuntimeRetailCustomerReceiptMembershipSelection {
        var candidate: RuntimeRetailCustomerReceiptMembershipSelection? = null
        return try {
            val result = work {
                val key = TreeKey.of(SALE, saleId)
                var node: Node? = null
                try {
                    node = lookup(root, key)
                    val sale = node?.let { it as? Sale ?: malformed() }
                    val size = sale?.events?.size ?: 0
                    val reservation = SELECTION_BASE + size.toLong() * SELECTION_MEMBER
                    memory.reserve(reservation)
                    var transferred = false
                    try {
                        // buildList freezes its backing builder, so a retained DATA loan
                        // cannot be cast and extended beyond its scalar reservation.
                        val entries = buildList(size) {
                            sale?.events?.forEach { event ->
                                add(RuntimeRetailCustomerReceiptEventLocator(
                                    AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, event.id),
                                    Revision(1), RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA, event.digest))
                            }
                        }
                        RuntimeRetailCustomerReceiptMembershipSelection(entries, memory, reservation).also {
                            candidate = it; transferred = true
                        }
                    } finally { if (!transferred) memory.release(reservation) }
                } finally { node?.clear(); key.clear() }
            }
            candidate = null
            result
        } catch (failure: Throwable) {
            try { candidate?.close() }
            catch (cleanup: Throwable) { if (cleanup !== failure) failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    suspend fun canAppend(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator): Boolean =
        work { inspectAppend(saleId, locator) }

    private suspend fun inspectAppend(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator): Boolean {
        if (!locatorShape(locator)) return false
        val start = root ?: return true
        val saleKey = TreeKey.of(SALE, saleId)
        val eventKey = TreeKey.of(EVENT, locator.key.id)
        var paths: AppendPaths? = null
        try {
            paths = readAppendPaths(start, saleKey, eventKey)
            if (paths.event.matchesKey) {
                historyShapeV2(paths.event.match is Event)
                return false
            }
            val entries = paths.sale.match?.let { (it as? Sale ?: malformed()).events }
            historyShapeV2(entries?.none { it.id == locator.key.id } != false)
            return (entries?.size ?: 0) < RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS
        } finally { paths?.clear(); saleKey.clear(); eventKey.clear() }
    }

    suspend fun append(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator): Unit = work {
        historyShapeV2(locatorShape(locator))
        val nextCount = historyAddV2(eventCount, 1L, RuntimeHistoryProfileV2.MAX_EVENTS)
        val saleKey = TreeKey.of(SALE, saleId)
        val eventKey = TreeKey.of(EVENT, locator.key.id)
        var updatedSale: Sale? = null; var newEvent: Event? = null
        var unfinishedEvents: MutableList<Member>? = null
        var stagedSaleRoot: NodeRef? = null; var stagedRoot: NodeRef? = null
        var paths: AppendPaths? = null
        try {
            val start = root
            val insertion = start?.let { readAppendPaths(it, saleKey, eventKey) }.also { paths = it }
            val priorSale = insertion?.let {
                historyShapeV2(!it.event.matchesKey)
                it.sale.match
            }
            val old = priorSale?.let { it as? Sale ?: malformed() }
            historyCapacityV2((old?.events?.size ?: 0) < RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS)
            historyShapeV2(old?.events?.none { it.id == locator.key.id } != false)
            val events = ArrayList<Member>((old?.events?.size ?: 0) + 1); unfinishedEvents = events
            old?.events?.let(events::addAll)
            events += Member(locator.key.id, locator.digest)
            events.sortBy { it.id.value }
            updatedSale = Sale(saleKey.copy(), events); unfinishedEvents = null
            newEvent = Event(eventKey.copy(), saleId, locator.digest)
            if (insertion == null) {
                stagedSaleRoot = insert(start, updatedSale, replace = old != null)
                stagedRoot = insert(stagedSaleRoot, newEvent, replace = false)
            } else {
                val (saleRoot, eventRoot) = writeInsertionPair(insertion.sale, updatedSale, replaceSale = old != null,
                    insertion.event, newEvent)
                stagedSaleRoot = saleRoot
                try {
                    val merged = Branch(saleKey.prefix(0), 0, stagedSaleRoot.copy(), eventRoot.copy())
                    stagedRoot = try { writeNode(merged) } finally { merged.clear() }
                } finally { eventRoot.clear() }
            }
            blocks.preflight()
            currentCoroutineContext().ensureActive(); check(!denied.value)
            val before = root
            root = stagedRoot; stagedRoot = null; eventCount = nextCount
            before?.clear()
        } finally {
            stagedRoot?.clear(); stagedSaleRoot?.clear()
            paths?.clear()
            unfinishedEvents?.clear()
            updatedSale?.clear(); newEvent?.clear()
            saleKey.clear(); eventKey.clear()
        }
    }

    /** Build from complete, already joined startup DATA. Each leaf and branch
     * is written once in the existing authenticated block format. Live append
     * continues to copy the affected paths of its actual committed tree. */
    suspend fun build(receipts: List<BuildingReceipt>): Unit = work {
        historyShapeV2(root == null && eventCount == 0L)
        historyCapacityV2(receipts.size in 1..BUILD_LIMIT)
        val reserved = receipts.size * BUILD_ITEM_BYTES
        memory.reserve(reserved)
        val leaves = ArrayList<Node>(receipts.size * 2)
        val levels = mutableListOf<MutableList<BuildNode>>()
        try {
            val bySale = linkedMapOf<DomainId, MutableList<Member>>()
            val events = mutableSetOf<DomainId>()
            for (receipt in receipts) {
                currentCoroutineContext().ensureActive()
                val saleId = receipt.saleId
                val locator = receipt.locator
                historyShapeV2(locatorShape(locator) && events.add(locator.key.id))
                val sale = bySale.getOrPut(saleId) { mutableListOf() }
                historyCapacityV2(sale.size < RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS)
                sale += Member(locator.key.id, locator.digest)
                leaves += Event(TreeKey.of(EVENT, locator.key.id), saleId, locator.digest)
            }
            for ((saleId, members) in bySale) {
                members.sortBy { it.id.value }
                leaves += Sale(TreeKey.of(SALE, saleId), members)
            }
            leaves.sortWith { first, second -> first.key.compare(second.key) }
            val plan = planBuild(leaves, 0, leaves.size, levels)
            for (level in levels) {
                for (offset in level.indices step SelfOwnedNativeReceiptMembershipData.MAX_APPEND_BLOCKS) {
                    currentCoroutineContext().ensureActive()
                    val end = minOf(level.size, offset + SelfOwnedNativeReceiptMembershipData.MAX_APPEND_BLOCKS)
                    writeBuildLevel(level.subList(offset, end))
                }
            }
            blocks.preflight()
            currentCoroutineContext().ensureActive(); check(!denied.value)
            root = checkNotNull(plan.reference).copy()
            eventCount = receipts.size.toLong()
        } finally {
            for (level in levels) for (node in level) {
                node.reference?.clear()
                if (node is BuildFork) node.key.clear()
            }
            leaves.forEach(Node::clear)
            memory.release(reserved)
        }
    }

    private sealed class BuildNode(val key: TreeKey, val level: Int) { var reference: NodeRef? = null }
    private class BuildLeaf(val node: Node) : BuildNode(node.key, 0)
    private class BuildFork(key: TreeKey, val split: Int, val left: BuildNode, val right: BuildNode) :
        BuildNode(key, maxOf(left.level, right.level) + 1)

    private suspend fun planBuild(leaves: List<Node>, first: Int, end: Int,
        levels: MutableList<MutableList<BuildNode>>): BuildNode {
        currentCoroutineContext().ensureActive()
        val node = if (end - first == 1) BuildLeaf(leaves[first]) else {
            val key = leaves[first].key
            val split = key.common(leaves[end - 1].key)
            historyShapeV2(split < KEY_BITS && key.bit(split) == 0)
            var low = first + 1
            var high = end - 1
            while (low < high) {
                val middle = (low + high) / 2
                if (leaves[middle].key.bit(split) == 0) low = middle + 1 else high = middle
            }
            val left = planBuild(leaves, first, low, levels)
            val right = planBuild(leaves, low, end, levels)
            BuildFork(key.prefix(split), split, left, right)
        }
        while (levels.size <= node.level) levels.add(mutableListOf())
        levels[node.level] += node
        return node
    }

    private suspend fun writeBuildLevel(level: List<BuildNode>) {
        val reserved = level.size * (3L * RuntimeRetailCustomerReceiptMembershipBlockStore.MAX_BLOCK_BYTES + 256L)
        memory.reserve(reserved)
        val encoded = ArrayList<ByteArray>(level.size)
        var ids: List<ByteArray>? = null
        try {
            for (planned in level) when (planned) {
                is BuildLeaf -> encoded += encodeNode(planned.node)
                is BuildFork -> {
                    val node = Branch(planned.key.copy(), planned.split,
                        checkNotNull(planned.left.reference).copy(), checkNotNull(planned.right.reference).copy())
                    try { encoded += encodeNode(node) } finally { node.clear() }
                }
            }
            val recorded = blocks.appendBatch(encoded).also { ids = it }
            historyShapeV2(recorded.size == level.size)
            for ((index, item) in level.withIndex()) {
                val bytes = encoded[index]
                item.reference = NodeRef(recorded[index].copyOf(), sha256(bytes), bytes.size)
            }
        } finally {
            ids?.forEach { it.fill(0) }
            encoded.forEach { it.fill(0) }
            memory.release(reserved)
        }
    }

    private suspend fun <T> work(use: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        check(!closed && !denied.value && !operation)
        historyShapeV2((root == null) == (eventCount == 0L))
        memory.reserve(WORK_RESERVATION)
        operation = true
        try {
            blocks.preflight()
            currentCoroutineContext().ensureActive(); check(!denied.value)
            val result = use()
            currentCoroutineContext().ensureActive(); check(!denied.value)
            return result
        } catch (failure: Throwable) { denyUse(); throw failure }
        finally { operation = false; memory.release(WORK_RESERVATION) }
    }

    private class NodeRef(val id: ByteArray, val digest: PayloadDigest, val bytes: Int) {
        init {
            historyShapeV2(id.size == RuntimeRetailCustomerReceiptMembershipBlockStore.BLOCK_ID_BYTES)
            historyCapacityV2(bytes in 1..RuntimeRetailCustomerReceiptMembershipBlockStore.MAX_BLOCK_BYTES)
        }
        fun copy(): NodeRef = NodeRef(id.copyOf(), digest, bytes)
        fun clear() { id.fill(0) }
    }

    private class TreeKey private constructor(val bytes: ByteArray) {
        init { historyShapeV2(bytes.size == KEY_BYTES && bytes[0].toInt() in SALE..EVENT) }
        fun bit(at: Int): Int {
            historyShapeV2(at in 0 until KEY_BITS)
            return if (at == 0) bytes[0].toInt() else
                (bytes[1 + (at - 1) / 8].toInt() ushr (7 - (at - 1) % 8)) and 1
        }
        fun common(other: TreeKey): Int {
            for (at in 0 until KEY_BITS) if (bit(at) != other.bit(at)) return at
            return KEY_BITS
        }
        fun compare(other: TreeKey): Int {
            for (index in bytes.indices) {
                val compared = (bytes[index].toInt() and 255).compareTo(other.bytes[index].toInt() and 255)
                if (compared != 0) return compared
            }
            return 0
        }
        fun matches(prefix: TreeKey, bits: Int): Boolean = common(prefix) >= bits
        fun prefix(bits: Int): TreeKey {
            historyShapeV2(bits in 0 until KEY_BITS)
            val result = copy()
            for (at in bits until KEY_BITS) {
                if (at == 0) result.bytes[0] = 0 else {
                    val position = 1 + (at - 1) / 8
                    result.bytes[position] = (result.bytes[position].toInt() and (1 shl (7 - (at - 1) % 8)).inv()).toByte()
                }
            }
            return result
        }
        fun masked(bits: Int): Boolean = (bits until KEY_BITS).all { bit(it) == 0 }
        fun copy(): TreeKey = TreeKey(bytes.copyOf())
        fun clear() { bytes.fill(0) }
        companion object {
            fun of(namespace: Int, id: DomainId): TreeKey {
                historyShapeV2(namespace in SALE..EVENT)
                val bytes = ByteArray(KEY_BYTES); bytes[0] = namespace.toByte()
                var at = 1; var high = -1
                for (character in id.value) if (character != '-') {
                    val value = character.digitToInt(16)
                    if (high < 0) high = value else { bytes[at++] = ((high shl 4) or value).toByte(); high = -1 }
                }
                historyShapeV2(at == KEY_BYTES && high == -1)
                return TreeKey(bytes)
            }
            fun decode(bytes: ByteArray): TreeKey = try { TreeKey(bytes) }
            catch (failure: Throwable) { bytes.fill(0); throw failure }
        }
    }

    private sealed class Node(val key: TreeKey) {
        abstract fun clear()
    }
    private class Branch(key: TreeKey, val split: Int, val left: NodeRef, val right: NodeRef): Node(key) {
        init { historyShapeV2(split in 0 until KEY_BITS && key.masked(split)) }
        fun child(bit: Int): NodeRef = if (bit == 0) left else right
        override fun clear() { key.clear(); left.clear(); right.clear() }
    }
    private class Member(val id: DomainId, val digest: PayloadDigest)
    private class Sale(key: TreeKey, val events: MutableList<Member>): Node(key) {
        init {
            historyShapeV2(key.bytes[0].toInt() == SALE)
            historyCapacityV2(events.size in 1..RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS)
            for (at in 1 until events.size) historyShapeV2(events[at - 1].id.value < events[at].id.value)
        }
        override fun clear() { key.clear(); events.clear() }
    }
    private class Event(key: TreeKey, val saleId: DomainId, val digest: PayloadDigest): Node(key) {
        init { historyShapeV2(key.bytes[0].toInt() == EVENT) }
        override fun clear() { key.clear() }
    }

    private fun requireChild(node: Node, parent: Branch?, direction: Int) {
        if (parent == null) return
        historyShapeV2(node.key.matches(parent.key, parent.split) && node.key.bit(parent.split) == direction &&
            (node !is Branch || node.split > parent.split))
    }

    /** A prefix divergence or different authenticated leaf proves only copied-key absence
     * in this live DATA root. Missing blocks cannot enter either branch: exact length and
     * authenticated parent/root digest must match before any decoded key is used. */
    private suspend fun lookup(start: NodeRef?, key: TreeKey): Node? {
        var selected = start?.copy() ?: return null
        var parent: Branch? = null
        var direction = 0; var depth = 0
        try {
            while (true) {
                currentCoroutineContext().ensureActive(); check(!denied.value)
                historyCapacityV2(depth++ <= KEY_BITS)
                val node = readNode(selected)
                var transferred = false
                try {
                    requireChild(node, parent, direction)
                    if (node !is Branch) {
                        if (node.key.common(key) != KEY_BITS) return null
                        transferred = true; return node
                    }
                    if (!key.matches(node.key, node.split)) return null
                    direction = key.bit(node.split)
                    val next = node.child(direction).copy()
                    selected.clear(); selected = next
                    parent?.clear(); parent = node; transferred = true
                } finally { if (!transferred) node.clear() }
            }
        } finally { selected.clear(); parent?.clear() }
    }

    private class Ancestor(val branch: Branch, val direction: Int)

    /** A single exact insertion position from an authenticated root. The terminal may
     * be the selected leaf or an authenticated divergence. References are borrowed
     * from the retained decoded parents, and never leave the append. */
    private inner class InsertionPath(
        val key: TreeKey,
        start: NodeRef?,
        private val firstParent: Branch? = null,
        private var direction: Int = 0,
    ) {
        val ancestors = ArrayList<Ancestor>()
        var selected: NodeRef? = start
            private set
        private var terminal: Node? = null
        var difference: Int = KEY_BITS
            private set
        val next: NodeRef? get() = if (terminal == null) selected else null
        val matchesKey: Boolean get() = terminal != null && difference == KEY_BITS
        val match: Node? get() = terminal?.takeIf { matchesKey }

        fun visit(node: Node) {
            var retained = false
            try {
                historyShapeV2(next != null)
                requireChild(node, ancestors.lastOrNull()?.branch ?: firstParent, direction)
                difference = node.key.common(key)
                if (node is Branch && difference >= node.split) {
                    historyCapacityV2(ancestors.size < KEY_BITS)
                    direction = key.bit(node.split)
                    selected = node.child(direction)
                    ancestors += Ancestor(node, direction)
                } else terminal = node
                retained = true
            } finally { if (!retained) node.clear() }
        }

        fun clear() {
            terminal?.clear()
            ancestors.forEach { it.branch.clear() }
            ancestors.clear()
        }
    }

    private inner class AppendPaths(private val top: Branch, saleKey: TreeKey, eventKey: TreeKey) {
        val sale = InsertionPath(saleKey, top.left, top, SALE)
        val event = InsertionPath(eventKey, top.right, top, EVENT)
        fun clear() { sale.clear(); event.clear(); top.clear() }
    }

    /** Both namespaces are present after the first append. Read their insertion paths
     * together from the same authenticated root. Only these bounded paths are retained
     * for the rewrite, so those blocks need no second native read in this append. */
    private suspend fun readAppendPaths(start: NodeRef, saleKey: TreeKey, eventKey: TreeKey): AppendPaths {
        val node = readNode(start)
        var paths: AppendPaths? = null
        var transferred = false
        try {
            val top = node as? Branch ?: malformed()
            historyShapeV2(top.split == 0)
            val selected = AppendPaths(top, saleKey, eventKey).also { paths = it }
            while (true) {
                currentCoroutineContext().ensureActive(); check(!denied.value)
                val sale = selected.sale.next
                val event = selected.event.next
                when {
                    sale != null && event != null -> {
                        val (saleBytes, eventBytes) = blocks.readPair(sale.id, event.id)
                        try {
                            selected.sale.visit(decodeNode(sale, saleBytes))
                            selected.event.visit(decodeNode(event, eventBytes))
                        } finally { saleBytes.fill(0); eventBytes.fill(0) }
                    }
                    sale != null -> selected.sale.visit(readNode(sale))
                    event != null -> selected.event.visit(readNode(event))
                    else -> break
                }
            }
            transferred = true
            return selected
        } finally {
            if (!transferred) {
                if (paths == null) node.clear() else paths.clear()
            }
        }
    }

    /** Path-copy immutable nodes; intermediate roots never become an accepted cut. */
    private suspend fun insert(start: NodeRef?, leaf: Node, replace: Boolean): NodeRef {
        val path = InsertionPath(leaf.key, start)
        try {
            while (true) {
                currentCoroutineContext().ensureActive(); check(!denied.value)
                val next = path.next ?: break
                path.visit(readNode(next))
            }
            return writeInsertion(path, leaf, replace)
        } finally { path.clear() }
    }

    private suspend fun writeInsertionPair(
        salePath: InsertionPath,
        saleLeaf: Node,
        replaceSale: Boolean,
        eventPath: InsertionPath,
        eventLeaf: Node,
    ): Pair<NodeRef, NodeRef> {
        historyShapeV2(saleLeaf !is Branch && salePath.next == null && salePath.key.common(saleLeaf.key) == KEY_BITS)
        historyShapeV2(if (replaceSale) salePath.match is Sale && saleLeaf is Sale else !salePath.matchesKey)
        historyShapeV2(eventLeaf !is Branch && eventPath.next == null && eventPath.key.common(eventLeaf.key) == KEY_BITS && !eventPath.matchesKey)

        class PathWriter(val path: InsertionPath, val leaf: Node, val replace: Boolean) {
            // -2 = leaf, -1 = split branch (if needed), path.ancestors.lastIndex..0 = ancestors, Int.MIN_VALUE = done
            var stage: Int = -2
            var replacement: NodeRef? = null
            val done: Boolean get() = stage == Int.MIN_VALUE

            fun encodeNext(): ByteArray = when (stage) {
                -2 -> encodeNode(leaf)
                -1 -> {
                    val selected = checkNotNull(path.selected)
                    val split = path.difference
                    val fresh = checkNotNull(replacement)
                    val branch = if (leaf.key.bit(split) == 0)
                        Branch(leaf.key.prefix(split), split, fresh.copy(), selected.copy())
                    else Branch(leaf.key.prefix(split), split, selected.copy(), fresh.copy())
                    try { encodeNode(branch) } finally { branch.clear() }
                }
                else -> {
                    val ancestor = path.ancestors[stage]
                    val fresh = checkNotNull(replacement)
                    val branch = if (ancestor.direction == 0)
                        Branch(ancestor.branch.key.copy(), ancestor.branch.split, fresh.copy(), ancestor.branch.right.copy())
                    else Branch(ancestor.branch.key.copy(), ancestor.branch.split, ancestor.branch.left.copy(), fresh.copy())
                    try { encodeNode(branch) } finally { branch.clear() }
                }
            }

            fun accept(id: ByteArray, digest: PayloadDigest, size: Int) {
                val next = NodeRef(id, digest, size)
                replacement?.clear()
                replacement = next
                stage = when (stage) {
                    -2 -> if (path.selected != null && !replace) -1
                        else if (path.ancestors.isNotEmpty()) path.ancestors.lastIndex
                        else Int.MIN_VALUE
                    -1 -> if (path.ancestors.isNotEmpty()) path.ancestors.lastIndex else Int.MIN_VALUE
                    0 -> Int.MIN_VALUE
                    else -> stage - 1
                }
            }

            fun clear() { replacement?.clear(); replacement = null }
        }

        val saleWriter = PathWriter(salePath, saleLeaf, replaceSale)
        val eventWriter = PathWriter(eventPath, eventLeaf, false)
        try {
            while (!saleWriter.done || !eventWriter.done) {
                currentCoroutineContext().ensureActive(); check(!denied.value)
                val writers = ArrayList<PathWriter>(2)
                if (!saleWriter.done) writers += saleWriter
                if (!eventWriter.done) writers += eventWriter
                val encoded = ArrayList<ByteArray>(writers.size)
                var ids: List<ByteArray>? = null
                try {
                    for (writer in writers) encoded += writer.encodeNext()
                    val recorded = if (encoded.size == 1) listOf(blocks.append(encoded[0]))
                        else blocks.appendBatch(encoded)
                    ids = recorded
                    historyShapeV2(recorded.size == writers.size)
                    for (index in writers.indices) {
                        val bytes = encoded[index]
                        writers[index].accept(recorded[index].copyOf(), sha256(bytes), bytes.size)
                    }
                } finally {
                    ids?.forEach { it.fill(0) }
                    encoded.forEach { it.fill(0) }
                }
            }
            val saleRoot = checkNotNull(saleWriter.replacement).also { saleWriter.replacement = null }
            val eventRoot = checkNotNull(eventWriter.replacement).also { eventWriter.replacement = null }
            return saleRoot to eventRoot
        } finally {
            saleWriter.clear()
            eventWriter.clear()
        }
    }

    private suspend fun writeInsertion(path: InsertionPath, leaf: Node, replace: Boolean): NodeRef {
        historyShapeV2(leaf !is Branch && path.next == null && path.key.common(leaf.key) == KEY_BITS)
        historyShapeV2(if (replace) path.match is Sale && leaf is Sale else !path.matchesKey)
        var replacement: NodeRef? = null
        try {
            replacement = writeNode(leaf)
            val selected = path.selected
            if (selected != null && !replace) {
                val split = path.difference
                val fresh = checkNotNull(replacement)
                val branch = if (leaf.key.bit(split) == 0)
                    Branch(leaf.key.prefix(split), split, fresh.copy(), selected.copy())
                else Branch(leaf.key.prefix(split), split, selected.copy(), fresh.copy())
                val next = try { writeNode(branch) } finally { branch.clear() }
                fresh.clear(); replacement = next
            }
            for (at in path.ancestors.lastIndex downTo 0) {
                val ancestor = path.ancestors[at]
                val fresh = checkNotNull(replacement)
                val branch = if (ancestor.direction == 0)
                    Branch(ancestor.branch.key.copy(), ancestor.branch.split, fresh.copy(), ancestor.branch.right.copy())
                else Branch(ancestor.branch.key.copy(), ancestor.branch.split, ancestor.branch.left.copy(), fresh.copy())
                val next = try { writeNode(branch) } finally { branch.clear() }
                fresh.clear(); replacement = next
            }
            return checkNotNull(replacement).also { replacement = null }
        } finally { replacement?.clear() }
    }

    private suspend fun readNode(ref: NodeRef): Node {
        val bytes = blocks.read(ref.id)
        return try { decodeNode(ref, bytes) } finally { bytes.fill(0) }
    }

    private fun decodeNode(ref: NodeRef, bytes: ByteArray): Node {
        historyShapeV2(bytes.size == ref.bytes && sha256(bytes) == ref.digest)
        return decodeNode(bytes)
    }

    private suspend fun writeNode(node: Node): NodeRef {
        val bytes = encodeNode(node)
        var id: ByteArray? = null
        try {
            val digest = sha256(bytes)
            id = blocks.append(bytes)
            return NodeRef(checkNotNull(id), digest, bytes.size).also { id = null }
        } finally { id?.fill(0); bytes.fill(0) }
    }

    private fun writeRef(out: HistoryBinaryWriterV2, ref: NodeRef) {
        out.bytes(ref.id, RuntimeRetailCustomerReceiptMembershipBlockStore.BLOCK_ID_BYTES); out.digest(ref.digest); out.int(ref.bytes)
    }
    private fun readRef(input: HistoryBinaryReaderV2): NodeRef {
        val id = input.bytes(RuntimeRetailCustomerReceiptMembershipBlockStore.BLOCK_ID_BYTES)
        return try { NodeRef(id, input.digest(), input.int()) }
        catch (failure: Throwable) { id.fill(0); throw failure }
    }
    private fun encodeNode(node: Node): ByteArray {
        val out = HistoryBinaryWriterV2(RuntimeRetailCustomerReceiptMembershipBlockStore.MAX_BLOCK_BYTES)
        return try {
            out.int(1)
            out.byte(when (node) { is Branch -> 1; is Sale -> 2; is Event -> 3 })
            out.bytes(node.key.bytes, KEY_BYTES)
            when (node) {
                is Branch -> { out.int(node.split); writeRef(out, node.left); writeRef(out, node.right) }
                is Sale -> {
                    out.int(node.events.size)
                    for (event in node.events) { out.id(event.id); out.digest(event.digest) }
                }
                is Event -> { out.id(node.saleId); out.digest(node.digest) }
            }
            out.finish()
        } finally { out.clear() }
    }
    private fun decodeNode(bytes: ByteArray): Node {
        val input = HistoryBinaryReaderV2(bytes, RuntimeRetailCustomerReceiptMembershipBlockStore.MAX_BLOCK_BYTES)
        var key: TreeKey? = null; var left: NodeRef? = null; var right: NodeRef? = null; var node: Node? = null
        var members: MutableList<Member>? = null
        try {
            historyShapeV2(input.int() == 1)
            val type = input.byte()
            key = TreeKey.decode(input.bytes(KEY_BYTES))
            node = when (type) {
                1 -> {
                    val split = input.int(); left = readRef(input); right = readRef(input)
                    Branch(checkNotNull(key), split, checkNotNull(left), checkNotNull(right)).also { left = null; right = null }
                }
                2 -> {
                    val size = input.int()
                    historyCapacityV2(size in 1..RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS)
                    val entries = ArrayList<Member>(size); members = entries
                    repeat(size) { entries += Member(input.id(), input.digest()) }
                    Sale(checkNotNull(key), entries).also { members = null }
                }
                3 -> Event(checkNotNull(key), input.id(), input.digest())
                else -> malformed()
            }
            key = null
            input.end()
            return checkNotNull(node).also { node = null }
        } finally { node?.clear(); members?.clear(); key?.clear(); left?.clear(); right?.clear(); input.clear() }
    }

    companion object {
        private const val SALE = 0
        private const val EVENT = 1
        private const val KEY_BYTES = 17
        private const val KEY_BITS = 129
        private const val TREE_RESERVATION = 8192L
        // Includes two bounded ancestor paths and two native read blocks, along with
        // leaf/scalar copies, codec growth and native encryption/input/output overlap.
        private const val WORK_RESERVATION = 2L * 1024 * 1024
        private const val SELECTION_BASE = 4096L
        private const val SELECTION_MEMBER = 1024L
        internal const val BUILD_LIMIT = 2_048
        private const val BUILD_ITEM_BYTES = 4096L

        private fun locatorShape(locator: RuntimeRetailCustomerReceiptEventLocator): Boolean =
            locator.key.kind == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND && locator.revision == Revision(1) &&
                locator.schema == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA
        private fun malformed(): Nothing = throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)

        fun create(blocks: RuntimeRetailCustomerReceiptMembershipBlockStore,
            memory: RuntimeHistoryColdMemory): RuntimeRetailCustomerReceiptMembershipTree {
            memory.reserve(TREE_RESERVATION)
            return try { RuntimeRetailCustomerReceiptMembershipTree(blocks, memory) }
            catch (failure: Throwable) { memory.release(TREE_RESERVATION); throw failure }
        }
    }
}
