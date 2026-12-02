package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryPhysicalCellV2
import com.ukkera.pos.security.NativeHistoryPhysicalRowV2
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

/** Advances one authenticated root using actual native BEFORE and AFTER capture digests.
 * A frame may touch one physical key repeatedly. Collapse changes within a batch only
 * after checking their continuity. Every batch writes inside the same SQLite transaction. */
internal class RuntimeHistoryStateWriter(
    private val nodes: RuntimeStateTreeNodeStoreV1,
    parent: RuntimeHistoryStateCheckpoint?,
    scope: BranchScope,
    private val sequence: Long,
) {
    private class Change(val before: ByteArray?, var after: ByteArray?)

    private var root = if (parent == null) RuntimeStateTreeRootV1.EMPTY else {
        RuntimeHistoryStateValues.requireRoot(parent)
    }
    private val changes = LinkedHashMap<RuntimeStateTreeKeyV1, Change>()
    private val spans = HashMap<RuntimeStateTreeKeyV1, ByteArray?>()
    private val protectedMemberDeltas = mutableMapOf<RuntimeHistoryTableV2, Long>()
    private val scopeKey = scope.storageKey()
    private val stock = StockStateTreeCutCaptureV1(scope)
    private var receiptMembershipRecorded = false
    private var nodesRead = 0L
    private var nodesWritten = 0L
    private var nodesDeleted = 0L

    suspend fun capture(key: ByteArray, beforeRow: NativeHistoryPhysicalRowV2?, afterRow: NativeHistoryPhysicalRowV2?,
        beforeDigest: PayloadDigest?, afterDigest: PayloadDigest?) {
        val old = beforeRow?.let(::RuntimeHistoryRowViewV2)
        val new = afterRow?.let(::RuntimeHistoryRowViewV2)
        stock.capture(old, new)
        val selected = new ?: checkNotNull(old)
        val stateKey = RuntimeHistoryStateValues.capturedKey(selected, key)
        val before = old?.let { RuntimeHistoryStateValues.capturedValue(it, checkNotNull(beforeDigest), scopeKey) }
        val after = new?.let { RuntimeHistoryStateValues.capturedValue(it, checkNotNull(afterDigest), scopeKey) }
        stage(stateKey, before, after)
        if (old == null || new == null) {
            val inserted = old == null
            recordSpan(RuntimeHistoryStateValues.tableSpanKey(selected.table), inserted)
            if (RuntimeHistoryStateValues.tracksProtectedMembership(selected.table)) {
                historyShapeV2(selected.text("scope") == scopeKey)
                val previous = protectedMemberDeltas[selected.table] ?: 0L
                protectedMemberDeltas[selected.table] = previous + if (inserted) 1L else -1L
            }
            when (selected.table) {
                RuntimeHistoryTableV2.AGGREGATE ->
                    recordSpan(RuntimeHistoryStateValues.aggregateKindSpanKey(selected.text("kind")), inserted)
                RuntimeHistoryTableV2.CLAIM ->
                    recordSpan(RuntimeHistoryStateValues.claimNamespaceSpanKey(selected.text("namespace")), inserted)
                else -> Unit
            }
        }
        if (selected.table == RuntimeHistoryTableV2.CONFIGURATION) {
            historyShapeV2(selected.text("scope") == scopeKey)
            val actor = DomainId(selected.text("actorId")).value.encodeToByteArray()
            val beforeLogin = old?.let { PayloadDigest(it.text("loginKey")) }
            val afterLogin = new?.let { PayloadDigest(it.text("loginKey")) }
            if (beforeLogin == afterLogin) {
                stage(RuntimeHistoryStateValues.authLoginKey(checkNotNull(beforeLogin)), actor, actor)
            } else {
                if (beforeLogin != null) stage(RuntimeHistoryStateValues.authLoginKey(beforeLogin), actor, null)
                if (afterLogin != null) stage(RuntimeHistoryStateValues.authLoginKey(afterLogin), null, actor)
            }
        }
        if (selected.table == RuntimeHistoryTableV2.JOURNAL) {
            historyShapeV2(old == null && new != null && selected.text("scope") == scopeKey)
            val journalOperation = OperationId(selected.text("operationId"))
            val encodedSequence = HistoryBinaryWriterV2(8)
            try {
                encodedSequence.long(sequence)
                stage(RuntimeHistoryStateValues.journalOperationKey(journalOperation), null, encodedSequence.finish())
            } finally { encodedSequence.clear() }
        }
    }

    /** Insert-once first insert, and the latest delete, of one kind, namespace or table.
     * Every row in the tree was inserted through [capture], so a delete always has a span. */
    private suspend fun recordSpan(spanKey: RuntimeStateTreeKeyV1, inserted: Boolean) {
        val before = if (spans.containsKey(spanKey)) spans[spanKey] else {
            val value = when (val point = readHistoryStatePoint(root, spanKey, nodes)) {
                RuntimeStateTreePointResultV1.Absent -> null
                is RuntimeStateTreePointResultV1.Present -> point.entry.copyValue()
            }
            spans[spanKey] = value
            value
        }
        val current = before?.let(RuntimeHistoryStateValues::decodeSpan)
        historyShapeV2(current != null || inserted)
        val next = if (inserted) RuntimeHistoryStateSpanV1(current?.firstInsert ?: sequence, current?.lastDelete ?: 0L)
            else RuntimeHistoryStateSpanV1(checkNotNull(current).firstInsert, sequence)
        if (next == current) return
        val after = RuntimeHistoryStateValues.spanValue(next)
        stage(spanKey, before, after)
        spans[spanKey] = after
    }

    suspend fun recordVersion(version: RuntimeHistoryRowVersionRowV2) {
        val table = RuntimeHistoryTableV2.fromTag(version.tableTag)
        if (RuntimeHistoryStateValues.hasVersions(table)) {
            stage(RuntimeHistoryStateValues.versionKey(version.key, version.sequence, version.ordinal),
                null, RuntimeHistoryStateValues.versionValue(version))
        }
    }

    /** Authenticate the per-ordinal prior row_tip against the settled/staged root and advance
     * it to the canonical post-mutation tip in namespace [RuntimeStateTreeNamespaceV1.ROW_TIP]. */
    suspend fun recordTip(
        table: RuntimeHistoryTableV2,
        key: ByteArray,
        prior: RuntimeHistoryRowTipRowV2?,
        version: RuntimeHistoryRowVersionRowV2,
        after: NativeHistoryPhysicalRowV2?,
        afterDigest: PayloadDigest?,
    ) {
        historyShapeV2(table.application)
        RuntimeHistoryRowCodecV2.requireKey(table, key)
        version.requireShape()
        historyShapeV2(version.tableTag == table.tag && version.key.contentEquals(key) && version.sequence == sequence)
        val mutation = RuntimeHistoryMutationKindV2.fromTag(version.mutationKind)
        if (prior == null) {
            historyShapeV2(version.version == 1L && version.previousSequence == null &&
                version.previousOrdinal == null && version.previousVersion == null &&
                mutation == RuntimeHistoryMutationKindV2.INSERT &&
                version.beforeRowId == null && version.beforeDigest == null)
        } else {
            prior.requireShape()
            historyShapeV2(prior.tableTag == table.tag && prior.key.contentEquals(key) &&
                (prior.sequence < sequence || (prior.sequence == sequence && prior.ordinal < version.ordinal)) &&
                version.version == prior.version + 1L &&
                version.previousSequence == prior.sequence &&
                version.previousOrdinal == prior.ordinal &&
                version.previousVersion == prior.version)
            if (prior.tombstone == 1) {
                historyShapeV2(!table.immutable && prior.targetRowId == null && prior.rowDigest == null &&
                    mutation == RuntimeHistoryMutationKindV2.INSERT &&
                    version.beforeRowId == null && version.beforeDigest == null)
            } else {
                historyShapeV2(prior.tombstone == 0 && prior.targetRowId != null && prior.rowDigest != null &&
                    mutation != RuntimeHistoryMutationKindV2.INSERT &&
                    version.beforeRowId == prior.targetRowId && version.beforeDigest == prior.rowDigest)
            }
        }
        if (after == null) {
            historyShapeV2(!table.immutable && afterDigest == null &&
                mutation == RuntimeHistoryMutationKindV2.DELETE &&
                version.afterRowId == null && version.afterDigest == null &&
                version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
        } else {
            val afterKey = RuntimeHistoryRowCodecV2.key(after)
            try { historyShapeV2(after.table == table && afterKey.contentEquals(key)) } finally { afterKey.fill(0) }
            val expectedDigest = afterDigest ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
            historyShapeV2(expectedDigest == RuntimeHistoryRowCodecV2.rowDigest(after) &&
                mutation != RuntimeHistoryMutationKindV2.DELETE &&
                version.afterRowId == after.rowId && version.afterDigest == expectedDigest.value &&
                version.afterKind == (if (table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag
                    else RuntimeHistoryAfterKindV2.IMAGE.tag))
        }
        val nextTip = RuntimeHistoryRowTipRowV2(
            tableTag = table.tag,
            key = key.copyOf(),
            version = version.version,
            sequence = version.sequence,
            ordinal = version.ordinal,
            tombstone = if (after == null) 1 else 0,
            targetRowId = after?.rowId,
            rowDigest = afterDigest?.value,
        )
        try {
            val tipKey = RuntimeHistoryStateValues.rowTipKey(table, key)
            val beforeValue = prior?.let { RuntimeHistoryStateValues.rowTipValue(it) }
            val afterValue = RuntimeHistoryStateValues.rowTipValue(nextTip)
            stage(tipKey, beforeValue, afterValue)
        } finally { nextTip.key.fill(0) }
    }

    private suspend fun currentStagedOrRootValue(key: RuntimeStateTreeKeyV1): ByteArray? =
        if (changes.containsKey(key)) changes[key]?.after
        else when (val point = readHistoryStatePoint(root, key, nodes)) {
            RuntimeStateTreePointResultV1.Absent -> null
            is RuntimeStateTreePointResultV1.Present -> point.entry.copyValue()
        }

    /** Root one captured retail customer receipt EVENT membership delta atomically in the
     * state checkpoint under namespace [RuntimeStateTreeNamespaceV1.RETAIL_CUSTOMER_RECEIPT_EVENTS]. */
    suspend fun recordReceiptMembership(delta: RuntimeRetailCustomerReceiptMembershipDelta) {
        RuntimeHistoryStateValues.requireReceiptLocator(delta.locator)
        historyShapeV2(!receiptMembershipRecorded)
        receiptMembershipRecorded = true
        val aggregateBytes = currentStagedOrRootValue(RuntimeHistoryStateValues.aggregateKey(delta.locator.key))
        val expectedAggregate = RuntimeHistoryStateValues.aggregateValue(
            delta.locator.revision, delta.locator.schema, delta.locator.digest,
        )
        historyShapeV2(aggregateBytes != null && aggregateBytes.contentEquals(expectedAggregate))
        val existing = RuntimeHistoryStateValues.readReceiptEvents(root, nodes, delta.saleId)
        historyCapacityV2(existing.size < RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS)
        historyShapeV2(existing.none { it.key.id == delta.locator.key.id })
        val spanKey = RuntimeHistoryStateValues.aggregateKindSpanKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND)
        val spanBytes = if (spans.containsKey(spanKey)) spans[spanKey] else currentStagedOrRootValue(spanKey)
        val span = RuntimeHistoryStateValues.decodeSpan(checkNotNull(spanBytes))
        historyShapeV2(span.lastDelete == 0L && span.firstInsert <= sequence)
        val prior = RuntimeHistoryStateValues.receiptClassifierProfile(root, nodes)
        val currentProfile = delta.classifierProfile
        if (span.firstInsert == sequence) {
            historyShapeV2(prior == null)
            if (currentProfile != null) {
                stage(RuntimeHistoryStateValues.receiptClassifierKey(), null, currentProfile.value.encodeToByteArray())
            }
        } else if (prior != null && prior != currentProfile) {
            // Mixing classifier profiles keeps the fully audited route available.
            // A later write cannot re-establish this commitment for earlier events.
            stage(RuntimeHistoryStateValues.receiptClassifierKey(), prior.value.encodeToByteArray(), null)
        }
        stage(
            RuntimeHistoryStateValues.receiptEventKey(delta.saleId, delta.locator.key.id),
            null,
            RuntimeHistoryStateValues.receiptEventValue(delta.saleId, delta.locator),
        )
    }

    suspend fun recordCommand(operationId: DomainId, header: RuntimeHistoryEventHeaderV2) {
        historyShapeV2(header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY || header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT)
        stage(RuntimeHistoryStateValues.originalKey(operationId), null, RuntimeHistoryStateValues.originalValue(header))
    }

    suspend fun recordParent(parent: NativeHistoryRecordedHeadV2) {
        // The current checkpoint commits to its parent digest. Its own event digest
        // becomes available at the next advance, or directly from the settled head.
        stage(RuntimeHistoryStateValues.eventKey(parent.historySequence), null, parent.historyDigest.value.encodeToByteArray())
    }

    /** HELD qualification only. Call after every parent-root read of this frame: a flush
     * reclaims parent nodes. Each change names its exact authenticated before-value. */
    suspend fun recordNativeDeadlineArchive(changes: List<RuntimeNativeDeadlineArchiveCutV1.Change>) {
        for (change in changes) {
            historyShapeV2(RuntimeStateTreeKeyDecoderV1.decode(change.key).namespace ==
                RuntimeStateTreeNamespaceV1.NATIVE_DEADLINE_ARCHIVE && (change.before != null || change.after != null))
            stage(change.key, change.before, change.after)
        }
    }

    private suspend fun stage(stateKey: RuntimeStateTreeKeyV1, before: ByteArray?, after: ByteArray?) {
        val pending = changes[stateKey]
        if (pending == null) changes[stateKey] = Change(before, after)
        else {
            historyShapeV2(pending.after.contentEquals(before))
            pending.after = after
        }
        if (changes.size == BATCH_ROWS) flush()
    }

    suspend fun finish(): RuntimeHistoryStateCheckpoint {
        for ((table, delta) in protectedMemberDeltas) {
            if (delta == 0L) continue
            val key = RuntimeHistoryStateValues.protectedMemberCountKey(table)
            val current = RuntimeHistoryStateValues.protectedMemberCount(root, nodes, table)
            historyShapeV2(delta in -current..(Long.MAX_VALUE - current))
            val next = current + delta
            stage(key, RuntimeHistoryStateValues.protectedMemberCountValue(current),
                RuntimeHistoryStateValues.protectedMemberCountValue(next))
        }
        protectedMemberDeltas.clear()
        // Earlier flushes change physical rows and history. Ordered stock namespaces
        // still hold the parent's membership, so both sets can advance in one tree batch.
        val stockMutations = if (stock.isEmpty) null else stock.planMutations(root, nodes)
        flush(stockMutations)
        try {
            if (retainedOriginalReadProfileEnabled()) reportRetainedOriginalReadProfile(
                "POS_CHECKPOINT_PREPARE nodes_read=$nodesRead nodes_written=$nodesWritten nodes_deleted=$nodesDeleted")
        } catch (_: Throwable) { /* Profiling cannot change native preparation or settlement. */ }
        return RuntimeHistoryStateCheckpoint(root.digest, root.byteLength, RuntimeHistoryStateValues.PROFILE)
    }

    private suspend fun flush(stockMutations: List<RuntimeStateTreeMutationV1>? = null) {
        if (changes.isEmpty()) {
            if (stockMutations != null) apply(stockMutations)
            return
        }
        val mutations = ArrayList<RuntimeStateTreeMutationV1>(changes.size)
        for ((key, change) in changes) {
            val before = change.before
            val after = change.after
            when {
                before != null && after != null -> mutations += RuntimeStateTreeMutationV1.Put.update(key, before, after)
                before != null -> mutations += RuntimeStateTreeMutationV1.Delete.of(key, before)
                after != null -> mutations += RuntimeStateTreeMutationV1.Put.insert(key, after)
                else -> historyShapeV2(readHistoryStatePoint(root, key, nodes) == RuntimeStateTreePointResultV1.Absent)
            }
        }
        if (stockMutations == null) {
            apply(mutations)
        } else if (stockMutations.size <= RuntimeStateTreeProfileV1.MAX_MUTATION_BATCH - mutations.size) {
            mutations.addAll(stockMutations)
            apply(mutations)
        } else {
            apply(mutations)
            apply(stockMutations)
        }
        changes.clear()
    }

    private suspend fun apply(mutations: List<RuntimeStateTreeMutationV1>) {
        val applied = if (nodes is RoomRuntimeHistoryStateNodes) nodes.applyMutations(root, mutations)
            else RuntimeStateTreeV1.applyMutations(root, mutations, nodes)
        root = applied.newRoot
        nodesRead += applied.nodesRead
        nodesWritten += applied.nodesWritten
        nodesDeleted += applied.nodesDeleted
    }

    private companion object {
        const val BATCH_ROWS = 1_024
    }
}

/** Shared commitment for captured aggregates and the validated SQL values used by checkout. */
internal object RuntimeHistoryStateValues {
    private const val ROW_TIP_DOMAIN = "ukkera.runtime-history/row-tip/v1"
    private const val RECEIPT_EVENT_DOMAIN = "ukkera.runtime-history/receipt-event/v1"
    private const val SPAN_DOMAIN = "ukkera.runtime-history/state-span/v1"

    val PROFILE = sha256(("ukkera.runtime-history/versioned-state-checkpoint/v13-receipt-classifier/" +
        RuntimeStockStateTreeProjectionV1.PROFILE.value).encodeToByteArray())

    fun requireRoot(checkpoint: RuntimeHistoryStateCheckpoint): RuntimeStateTreeRootV1 {
        historyShapeV2(checkpoint.profile == PROFILE)
        return RuntimeStateTreeRootV1(checkpoint.root, checkpoint.rootBytes)
    }

    fun authLoginKey(loginKey: PayloadDigest): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AUTH_LOGIN) { text(loginKey.value) }

    suspend fun requireLoginActor(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1,
        loginKey: PayloadDigest, actor: DomainId?) {
        val expected = readHistoryStatePoint(root, authLoginKey(loginKey), nodes)
        historyShapeV2(when (expected) {
            RuntimeStateTreePointResultV1.Absent -> actor == null
            is RuntimeStateTreePointResultV1.Present ->
                actor != null && expected.entry.unsafeValue().contentEquals(actor.value.encodeToByteArray())
        })
    }

    fun tracksProtectedMembership(table: RuntimeHistoryTableV2): Boolean =
        table == RuntimeHistoryTableV2.ACCOUNT || table == RuntimeHistoryTableV2.ADMISSION

    fun protectedMemberCountKey(table: RuntimeHistoryTableV2): RuntimeStateTreeKeyV1 {
        historyShapeV2(tracksProtectedMembership(table))
        return RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AUTH_MEMBER_COUNT) { int64(table.tag.toLong()) }
    }

    fun protectedMemberCountValue(count: Long): ByteArray? {
        historyShapeV2(count >= 0)
        if (count == 0L) return null
        val out = HistoryBinaryWriterV2(8)
        return try { out.long(count); out.finish() } finally { out.clear() }
    }

    suspend fun protectedMemberCount(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1,
        table: RuntimeHistoryTableV2): Long = when (val result = readHistoryStatePoint(root, protectedMemberCountKey(table), nodes)) {
        RuntimeStateTreePointResultV1.Absent -> 0L
        is RuntimeStateTreePointResultV1.Present -> {
            val input = HistoryBinaryReaderV2(result.entry.unsafeValue(), 8)
            try { input.long().also { historyShapeV2(it > 0); input.end() } }
            finally { input.clear() }
        }
    }

    fun physicalKey(key: ByteArray): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.PHYSICAL_ROW) { text(sha256(key).value) }

    fun protectedAuthPhysicalKey(
        table: RuntimeHistoryTableV2,
        scope: BranchScope,
        recordId: DomainId,
        dimension: String? = null,
    ): ByteArray {
        historyShapeV2(table.protectedTable != null && (table == RuntimeHistoryTableV2.THROTTLE) == (dimension != null))
        return runtimeSecurityKey(table, listOf(scope.storageKey(), recordId.value) + listOfNotNull(dimension))
    }

    suspend fun requirePhysicalRow(
        root: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
        table: RuntimeHistoryTableV2,
        packedKey: ByteArray,
        physical: NativeHistoryPhysicalRowV2?,
    ) {
        val commitment = physicalRowCommitment(table, packedKey, physical)
        requirePhysicalRowCommitment(commitment, readHistoryStatePoint(root, commitment.key, nodes))
    }

    data class PhysicalRowCommitment(val key: RuntimeStateTreeKeyV1, val digest: PayloadDigest?)

    fun physicalRowCommitment(
        table: RuntimeHistoryTableV2,
        packedKey: ByteArray,
        physical: NativeHistoryPhysicalRowV2?,
    ): PhysicalRowCommitment {
        historyShapeV2(table.application)
        RuntimeHistoryRowCodecV2.requireKey(table, packedKey)
        val digest = physical?.let {
            historyShapeV2(it.table == table)
            val actualKey = RuntimeHistoryRowCodecV2.key(it)
            try { historyShapeV2(actualKey.contentEquals(packedKey)) } finally { actualKey.fill(0) }
            RuntimeHistoryRowCodecV2.rowDigest(it)
        }
        return PhysicalRowCommitment(physicalKey(packedKey), digest)
    }

    suspend fun requireProtectedPhysicalRows(
        root: RuntimeStateTreeRootV1,
        nodes: RoomRuntimeHistoryStateNodes,
        commitments: List<PhysicalRowCommitment>,
    ) {
        val proofs = nodes.readPoints(root, commitments.map { it.key })
        for (index in commitments.indices) {
            requirePhysicalRowCommitment(commitments[index], proofs[index])
        }
    }

    private fun requirePhysicalRowCommitment(
        commitment: PhysicalRowCommitment,
        proof: RuntimeStateTreePointResultV1,
    ) {
        val digest = commitment.digest
        if (digest == null) {
            historyShapeV2(proof == RuntimeStateTreePointResultV1.Absent)
        } else {
            historyShapeV2(
                proof is RuntimeStateTreePointResultV1.Present && proof.entry.key == commitment.key &&
                    proof.entry.unsafeValue().contentEquals(digest.value.encodeToByteArray()),
            )
        }
    }

    fun capturedKey(row: RuntimeHistoryRowViewV2, packedKey: ByteArray): RuntimeStateTreeKeyV1 = when (row.table) {
        RuntimeHistoryTableV2.AGGREGATE -> aggregateKey(AggregateKey(row.text("kind"), DomainId(row.text("id"))))
        RuntimeHistoryTableV2.CLAIM -> claimKey(ClaimKey(row.text("namespace"), row.text("key")))
        else -> physicalKey(packedKey)
    }

    fun capturedValue(row: RuntimeHistoryRowViewV2, digest: PayloadDigest, scopeKey: String): ByteArray = when (row.table) {
        RuntimeHistoryTableV2.AGGREGATE -> {
            historyShapeV2(row.text("scope") == scopeKey)
            RuntimeHistoryStateValues.aggregateValue(Revision(row.number("revision")), row.text("schema"),
                PayloadDigest(row.text("payloadHash")))
        }
        RuntimeHistoryTableV2.CLAIM -> {
            historyShapeV2(row.text("scope") == scopeKey)
            DomainId(row.text("ownerId")).value.encodeToByteArray()
        }
        else -> digest.value.encodeToByteArray()
    }

    fun aggregateKey(key: AggregateKey): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE) { text(key.kind); text(key.id.value) }

    /** Exact key page at the supplied cut. The authenticated terminal observation is
     * part of the result, including the empty page at the end of an exact multiple. */
    suspend fun aggregateKeys(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1,
        kind: String, after: DomainId?, maximum: Int): AggregateKeyPage {
        historyShapeV2(maximum in 1..256)
        val range = RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.AGGREGATE) { text(kind) }
        val keys = ArrayList<AggregateKey>(maximum)
        val scan = RuntimeStateTreeV1.scanPrefix(root, range, RuntimeStateTreeScanLimitsV1(maximum),
            nodes, after?.let { aggregateKey(AggregateKey(kind, it)) }) { entry ->
            val id = pageSecondField(entry.key, RuntimeStateTreeNamespaceV1.AGGREGATE, kind)
            historyIdV2(id)
            historyShapeV2((after == null || id > after.value) && (keys.isEmpty() || id > keys.last().id.value))
            keys += AggregateKey(kind, DomainId(id))
        }
        historyShapeV2(scan.entryCount == keys.size)
        return AggregateKeyPage(keys, if (scan.hasMore) keys.last().id else null)
    }

    /** Also authenticates the owner from each live claim leaf, not a separate SQL read. */
    suspend fun claimKeys(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1,
        namespace: String, prefix: String, after: String?, maximum: Int): ClaimKeyPage {
        historyShapeV2(maximum in 1..256 && (after == null || after.startsWith(prefix)))
        val range = RuntimeStateTreeKeyEncoderV1.textPrefix(RuntimeStateTreeNamespaceV1.CLAIM, prefix) { text(namespace) }
        val entries = ArrayList<ClaimKeyEntry>(maximum)
        val scan = RuntimeStateTreeV1.scanPrefix(root, range, RuntimeStateTreeScanLimitsV1(maximum),
            nodes, after?.let { claimKey(ClaimKey(namespace, it)) }) { entry ->
            val key = pageSecondField(entry.key, RuntimeStateTreeNamespaceV1.CLAIM, namespace)
            historyShapeV2(key.startsWith(prefix) && (after == null || key > after) &&
                (entries.isEmpty() || key > entries.last().key.key))
            val owner = historyUtf8V2(entry.unsafeValue())
            historyIdV2(owner)
            entries += ClaimKeyEntry(ClaimKey(namespace, key), DomainId(owner))
        }
        historyShapeV2(scan.entryCount == entries.size)
        return ClaimKeyPage(entries, if (scan.hasMore) entries.last().key.key else null)
    }

    private fun pageSecondField(key: RuntimeStateTreeKeyV1, namespace: Int,
        first: String): String {
        val decoded = RuntimeStateTreeKeyDecoderV1.decode(key)
        historyShapeV2(decoded.namespace == namespace && decoded.fields.size == 2 &&
            (decoded.fields[0] as? RuntimeStateTreeKeyFieldV1.Text)?.value == first)
        return (decoded.fields[1] as? RuntimeStateTreeKeyFieldV1.Text)?.value
            ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
    }

    fun claimKey(key: ClaimKey): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM) { text(key.namespace); text(key.key) }

    fun originalKey(operationId: DomainId): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.RETAINED_ORIGINAL) { text(operationId.value) }

    fun eventKey(sequence: Long): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.HISTORY_EVENT) { int64(sequence) }

    fun originalValue(header: RuntimeHistoryEventHeaderV2): ByteArray {
        // The checkpoint includes this pointer, so it cannot include its own final event
        // digest. Commit the independently authenticated event metadata and capsule digests.
        val core = RuntimeHistoryCodecV2.encodeHeaderCommitment(header.copy(checkpoint = null, bodyDigest = null))
        val out = HistoryBinaryWriterV2(ORIGINAL_VALUE_BYTES)
        return try {
            out.long(header.sequence)
            out.long(header.commandEpoch)
            out.long(header.commandSequence)
            out.digest(header.commandDigest)
            out.digest(sha256(core))
            out.finish()
        } finally { out.clear(); core.fill(0) }
    }

    const val ORIGINAL_VALUE_BYTES: Int = 8 + 8 + 8 + 32 + 32

    fun journalOperationKey(operationId: OperationId): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.JOURNAL_OPERATION) { text(operationId.value) }

    fun rowTipKey(table: RuntimeHistoryTableV2, key: ByteArray): RuntimeStateTreeKeyV1 {
        historyShapeV2(table.application)
        RuntimeHistoryRowCodecV2.requireKey(table, key)
        return RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.ROW_TIP) {
            int32(table.tag)
            text(sha256(key).value)
        }
    }

    fun rowTipValue(tip: RuntimeHistoryRowTipRowV2): ByteArray {
        tip.requireShape()
        val out = HistoryBinaryWriterV2(256)
        return try {
            out.text(ROW_TIP_DOMAIN, 64)
            out.int(tip.tableTag)
            out.digest(sha256(tip.key))
            out.long(tip.version)
            out.long(tip.sequence)
            out.int(tip.ordinal)
            out.byte(tip.tombstone)
            out.optionalLong(tip.targetRowId)
            out.optionalDigest(tip.rowDigest)
            out.finish()
        } finally { out.clear() }
    }

    fun aggregateKindSpanKey(kind: String): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.AGGREGATE_KIND_SPAN) { text(kind) }

    fun claimNamespaceSpanKey(namespace: String): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.CLAIM_NAMESPACE_SPAN) { text(namespace) }

    fun tableSpanKey(table: RuntimeHistoryTableV2): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.TABLE_SPAN) { int32(table.tag) }

    fun spanValue(span: RuntimeHistoryStateSpanV1): ByteArray {
        val out = HistoryBinaryWriterV2(96)
        return try {
            out.text(SPAN_DOMAIN, 64); out.long(span.firstInsert); out.long(span.lastDelete)
            out.finish()
        } finally { out.clear() }
    }

    fun decodeSpan(value: ByteArray): RuntimeHistoryStateSpanV1 {
        val input = HistoryBinaryReaderV2(value, 96)
        return try {
            historyShapeV2(input.text(64) == SPAN_DOMAIN)
            val span = RuntimeHistoryStateSpanV1(input.long(), input.long())
            input.end()
            span
        } finally { input.clear() }
    }

    fun hasVersions(table: RuntimeHistoryTableV2): Boolean = when (table) {
        RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM, RuntimeHistoryTableV2.BRANCH,
        RuntimeHistoryTableV2.OPERATION, RuntimeHistoryTableV2.JOURNAL, RuntimeHistoryTableV2.AUDIT,
        RuntimeHistoryTableV2.OUTBOX -> true
        else -> false
    }

    fun versionKey(key: ByteArray, sequence: Long, ordinal: Int): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.HISTORICAL_VERSION) {
            text(sha256(key).value); int64(sequence); int32(ordinal)
        }

    fun versionsThrough(key: ByteArray, through: Long): RuntimeStateTreeRangeV1 = RuntimeStateTreeRangeV1.between(
        RuntimeStateTreeBoundV1.Inclusive.of(versionKey(key, 1, 0)),
        RuntimeStateTreeBoundV1.Inclusive.of(versionKey(key, through, RuntimeHistoryProfileV2.MAX_CHANGES - 1)),
    )

    fun versionValue(version: RuntimeHistoryRowVersionRowV2): ByteArray {
        val bytes = RuntimeHistoryCodecV2.encodeMutation(version)
        return try { sha256(bytes).value.encodeToByteArray() } finally { bytes.fill(0) }
    }

    fun aggregateValue(revision: Revision, schema: String, digest: PayloadDigest): ByteArray {
        val out = HistoryBinaryWriterV2(256)
        return try {
            out.long(revision.value); out.text(schema, 96); out.digest(digest)
            out.finish()
        } finally { out.clear() }
    }

    fun requireReceiptLocator(locator: RuntimeRetailCustomerReceiptEventLocator) {
        historyShapeV2(
            locator.key.kind == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND &&
                locator.revision == Revision(1) &&
                locator.schema == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA,
        )
    }

    fun receiptEventKey(saleId: DomainId, eventId: DomainId): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.RETAIL_CUSTOMER_RECEIPT_EVENTS) {
            text(saleId.value)
            text(eventId.value)
        }

    fun receiptSalePrefix(saleId: DomainId): RuntimeStateTreePrefixV1 =
        RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.RETAIL_CUSTOMER_RECEIPT_EVENTS) {
            text(saleId.value)
        }

    fun receiptEventValue(saleId: DomainId, locator: RuntimeRetailCustomerReceiptEventLocator): ByteArray {
        requireReceiptLocator(locator)
        val out = HistoryBinaryWriterV2(256)
        return try {
            out.text(RECEIPT_EVENT_DOMAIN, 64)
            out.id(saleId)
            out.id(locator.key.id)
            out.long(locator.revision.value)
            out.text(locator.schema, 96)
            out.digest(locator.digest)
            out.finish()
        } finally { out.clear() }
    }

    fun decodeReceiptEventLocator(
        expectedSaleId: DomainId,
        key: RuntimeStateTreeKeyV1,
        value: ByteArray,
    ): RuntimeRetailCustomerReceiptEventLocator {
        val decodedKey = RuntimeStateTreeKeyDecoderV1.decode(key)
        historyShapeV2(
            decodedKey.namespace == RuntimeStateTreeNamespaceV1.RETAIL_CUSTOMER_RECEIPT_EVENTS &&
                decodedKey.fields.size == 2,
        )
        val keySaleRaw = (decodedKey.fields[0] as? RuntimeStateTreeKeyFieldV1.Text)?.value
            ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        val keyEventRaw = (decodedKey.fields[1] as? RuntimeStateTreeKeyFieldV1.Text)?.value
            ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        historyIdV2(keySaleRaw)
        historyIdV2(keyEventRaw)
        val keySaleId = DomainId(keySaleRaw)
        val keyEventId = DomainId(keyEventRaw)
        historyShapeV2(keySaleId == expectedSaleId)
        val input = HistoryBinaryReaderV2(value, 256)
        return try {
            historyShapeV2(input.text(64) == RECEIPT_EVENT_DOMAIN)
            val valueSaleId = input.id()
            val valueEventId = input.id()
            val rawRevision = input.long()
            historyShapeV2(rawRevision == 1L)
            val schema = input.text(96)
            val digest = input.digest()
            input.end()
            historyShapeV2(valueSaleId == expectedSaleId && valueEventId == keyEventId)
            val locator = RuntimeRetailCustomerReceiptEventLocator(
                key = AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, keyEventId),
                revision = Revision(rawRevision),
                schema = schema,
                digest = digest,
            )
            requireReceiptLocator(locator)
            locator
        } finally { input.clear() }
    }

    suspend fun readReceiptEvents(
        root: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
        saleId: DomainId,
    ): List<RuntimeRetailCustomerReceiptEventLocator> {
        val out = ArrayList<RuntimeRetailCustomerReceiptEventLocator>()
        var previousEventId: String? = null
        val scan = RuntimeStateTreeV1.scanPrefix(
            root = root,
            prefix = receiptSalePrefix(saleId),
            limits = RuntimeStateTreeScanLimitsV1(
                maxEntries = RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS,
                failIfTruncated = true,
            ),
            store = nodes,
        ) { entry ->
            val locator = decodeReceiptEventLocator(saleId, entry.key, entry.unsafeValue())
            val last = previousEventId
            if (last != null) historyShapeV2(last < locator.key.id.value)
            previousEventId = locator.key.id.value
            out.add(locator)
        }
        historyShapeV2(!scan.hasMore && out.size == scan.entryCount)
        historyCapacityV2(out.size <= RuntimeRetailCustomerReceiptMembershipProfile.MAX_EVENTS)
        return out.toList()
    }

    fun aggregatePhysicalKey(scope: BranchScope, key: AggregateKey): ByteArray {
        val scopeBytes = scope.storageKey().encodeToByteArray()
        val kindBytes = key.kind.encodeToByteArray()
        val idBytes = key.id.value.encodeToByteArray()
        val scopeCell = NativeHistoryPhysicalCellV2.Text(scopeBytes)
        val kindCell = NativeHistoryPhysicalCellV2.Text(kindBytes)
        val idCell = NativeHistoryPhysicalCellV2.Text(idBytes)
        return try {
            RuntimeHistoryRowCodecV2.encodeKey(RuntimeHistoryTableV2.AGGREGATE, listOf(scopeCell, kindCell, idCell))
        } finally {
            scopeBytes.fill(0)
            kindBytes.fill(0)
            idBytes.fill(0)
            scopeCell.clear()
            kindCell.clear()
            idCell.clear()
        }
    }

    fun receiptNamespacePrefix(): RuntimeStateTreePrefixV1 =
        RuntimeStateTreeKeyEncoderV1.tuplePrefix(RuntimeStateTreeNamespaceV1.RETAIL_CUSTOMER_RECEIPT_EVENTS) {}

    fun decodeAnyReceiptEventEntry(
        key: RuntimeStateTreeKeyV1,
        value: ByteArray,
    ): Pair<DomainId, RuntimeRetailCustomerReceiptEventLocator> {
        val decodedKey = RuntimeStateTreeKeyDecoderV1.decode(key)
        historyShapeV2(
            decodedKey.namespace == RuntimeStateTreeNamespaceV1.RETAIL_CUSTOMER_RECEIPT_EVENTS &&
                decodedKey.fields.size == 2,
        )
        val saleRaw = (decodedKey.fields[0] as? RuntimeStateTreeKeyFieldV1.Text)?.value
            ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        historyIdV2(saleRaw)
        val saleId = DomainId(saleRaw)
        return saleId to decodeReceiptEventLocator(saleId, key, value)
    }

    suspend fun verifyReceiptEventMembership(
        root: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
        saleId: DomainId,
        locator: RuntimeRetailCustomerReceiptEventLocator,
    ) {
        requireReceiptLocator(locator)
        val receiptProof = readHistoryStatePoint(root, receiptEventKey(saleId, locator.key.id), nodes)
        val expectedReceipt = receiptEventValue(saleId, locator)
        try {
            historyShapeV2(
                receiptProof is RuntimeStateTreePointResultV1.Present &&
                    receiptProof.entry.unsafeValue().contentEquals(expectedReceipt),
            )
        } finally { expectedReceipt.fill(0) }
        val aggregateProof = readHistoryStatePoint(root, aggregateKey(locator.key), nodes)
        val expectedAggregate = aggregateValue(locator.revision, locator.schema, locator.digest)
        try {
            historyShapeV2(
                aggregateProof is RuntimeStateTreePointResultV1.Present &&
                    aggregateProof.entry.unsafeValue().contentEquals(expectedAggregate),
            )
        } finally { expectedAggregate.fill(0) }
    }

    fun receiptClassifierKey(): RuntimeStateTreeKeyV1 =
        RuntimeStateTreeKeyEncoderV1.key(RuntimeStateTreeNamespaceV1.RECEIPT_CLASSIFIER) {}

    suspend fun receiptClassifierProfile(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1): PayloadDigest? =
        when (val point = readHistoryStatePoint(root, receiptClassifierKey(), nodes)) {
            RuntimeStateTreePointResultV1.Absent -> null
            is RuntimeStateTreePointResultV1.Present -> PayloadDigest(historyUtf8V2(point.entry.unsafeValue()))
        }

    suspend fun receiptEventSpan(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1): RuntimeHistoryStateSpanV1? =
        when (val point = readHistoryStatePoint(root,
            aggregateKindSpanKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND), nodes)) {
            RuntimeStateTreePointResultV1.Absent -> null
            is RuntimeStateTreePointResultV1.Present -> decodeSpan(point.entry.unsafeValue())
        }

    suspend fun requireEmptyReceiptEvents(
        root: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
    ) {
        val scan = RuntimeStateTreeV1.scanPrefix(
            root = root,
            prefix = receiptNamespacePrefix(),
            limits = RuntimeStateTreeScanLimitsV1(maxEntries = 1, failIfTruncated = true),
            store = nodes,
        ) { _ ->
            throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        }
        historyShapeV2(!scan.hasMore && scan.entryCount == 0)
    }

    /** Authenticate one selected retained original (or proved both-absent result) against
     * both `RETAINED_ORIGINAL` and `JOURNAL_OPERATION` in the settled state checkpoint root. */
    suspend fun verifyRetainedOriginal(
        root: RuntimeStateTreeRootV1,
        nodes: RuntimeStateTreeNodeStoreV1,
        scope: BranchScope,
        maxHistorySequence: Long,
        operationId: OperationId,
        original: RetainedOriginalV2?,
    ) {
        historyShapeV2(maxHistorySequence >= 1L)
        val retainedKey = originalKey(DomainId(operationId.value))
        val journalKey = journalOperationKey(operationId)
        val (originalProof, journalProof) = if (nodes is RoomRuntimeHistoryStateNodes) {
            nodes.readPoints(root, listOf(retainedKey, journalKey))
        } else {
            listOf(RuntimeStateTreeV1.get(root, retainedKey, nodes), RuntimeStateTreeV1.get(root, journalKey, nodes))
        }
        if (original == null) {
            historyShapeV2(
                originalProof == RuntimeStateTreePointResultV1.Absent &&
                    journalProof == RuntimeStateTreePointResultV1.Absent,
            )
            return
        }
        val originalEntry = (originalProof as? RuntimeStateTreePointResultV1.Present)?.entry
            ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        val journalEntry = (journalProof as? RuntimeStateTreePointResultV1.Present)?.entry
            ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        val originalReader = HistoryBinaryReaderV2(originalEntry.unsafeValue(), ORIGINAL_VALUE_BYTES)
        val historySequence: Long
        val epoch: Long
        val sequence: Long
        val digest: PayloadDigest
        try {
            historySequence = originalReader.long().also(::historySequenceV2)
            epoch = originalReader.long()
            sequence = originalReader.long()
            digest = originalReader.digest()
            originalReader.digest()
            originalReader.end()
        } finally { originalReader.clear() }
        val journalReader = HistoryBinaryReaderV2(journalEntry.unsafeValue(), 8)
        val journalHistorySequence = try {
            journalReader.long().also(::historySequenceV2).also { journalReader.end() }
        } finally { journalReader.clear() }
        historyShapeV2(journalHistorySequence == historySequence && historySequence in 1L..maxHistorySequence)
        when (original) {
            is RetainedOriginalV2.Legacy -> {
                val evidence = original.evidence
                historyShapeV2(
                    evidence.scope == scope &&
                        evidence.operationId == operationId &&
                        evidence.authorityEpoch.value == epoch &&
                        evidence.sequence.value == sequence &&
                        evidence.journalHash == digest,
                )
            }
            is RetainedOriginalV2.Streamed -> {
                val evidence = original.evidence
                historyShapeV2(
                    evidence.identity.scope == scope &&
                        evidence.identity.producer.operationId == operationId &&
                        evidence.identity.authorityEpoch.value == epoch &&
                        evidence.identity.sequence.value == sequence &&
                        evidence.journalHash == digest,
                )
            }
        }
    }

}

/** First insert and latest delete (0 when none) of one kind, namespace or table. A key
 * live at cut S is still live at a later cut P whenever [lastDelete] is at or before S. */
internal data class RuntimeHistoryStateSpanV1(val firstInsert: Long, val lastDelete: Long) {
    init {
        historyShapeV2(firstInsert >= 1L && lastDelete >= 0L && (lastDelete == 0L || lastDelete >= firstInsert))
    }
}

/** One verified root, tied to the same writer and settled cut as the visible SQLite reads.
 * Every ordinary state has no point guard; a [guarded] copy re-asserts it before each proof. */
internal class RuntimeHistoryCheckoutState private constructor(
    private val root: RuntimeStateTreeRootV1,
    private val nodes: RuntimeStateTreeNodeStoreV1,
    private val pointGuard: PointGuard?,
    private val unguardedCut: suspend () -> Unit,
) {
    constructor(root: RuntimeStateTreeRootV1, nodes: RuntimeStateTreeNodeStoreV1, requireCut: suspend () -> Unit) :
        this(root, nodes, null, requireCut)

    private class PointGuard(val run: suspend () -> Unit)

    val requireCut: suspend () -> Unit = pointGuard?.let { guard -> suspend { guard.run(); unguardedCut() } } ?: unguardedCut

    /** The SAME root, nodes and original cut. Every later proof and cut first runs any existing
     * guard and then [guard]. Used only for a rooted commit-phase proof of the unmutated parent. */
    fun guarded(guard: suspend () -> Unit): RuntimeHistoryCheckoutState {
        val previous = pointGuard
        return RuntimeHistoryCheckoutState(root, nodes, PointGuard { previous?.run?.invoke(); guard() }, unguardedCut)
    }

    suspend fun requireAggregate(key: AggregateKey, row: StoredAggregate?) {
        val value = row?.let { RuntimeHistoryStateValues.aggregateValue(it.revision, it.schema, it.digest) }
        requireValue(RuntimeHistoryStateValues.aggregateKey(key), value)
    }

    suspend fun requireClaim(key: ClaimKey, owner: DomainId?) =
        requireValue(RuntimeHistoryStateValues.claimKey(key), owner?.value?.encodeToByteArray())

    suspend fun requireAggregateKeys(kind: String, after: DomainId?, maximum: Int, actual: AggregateKeyPage) {
        pointGuard?.run?.invoke()
        val expected = RuntimeHistoryStateValues.aggregateKeys(root, nodes, kind, after, maximum)
        historyShapeV2(actual.keys == expected.keys && actual.nextAfter == expected.nextAfter)
    }

    suspend fun requireClaimKeys(namespace: String, prefix: String, after: String?, maximum: Int, actual: ClaimKeyPage) {
        pointGuard?.run?.invoke()
        val expected = RuntimeHistoryStateValues.claimKeys(root, nodes, namespace, prefix, after, maximum)
        historyShapeV2(actual.nextAfter == expected.nextAfter && actual.entries.size == expected.entries.size)
        for (i in expected.entries.indices) {
            val wanted = expected.entries[i]
            val read = actual.entries[i]
            historyShapeV2(read.key == wanted.key && read.ownerId == wanted.ownerId)
        }
    }

    suspend fun requirePage(query: StockQueryV2, after: StockPageCursor?, page: StockIndexPage) {
        pointGuard?.run?.invoke()
        RuntimeStockStateTreeProjectionV1.authenticatePage(root, query, after?.order, page.records, page.next != null, nodes)
    }

    suspend fun reservingPositionPage(query: StockQueryV2.ReservingPositionMembers,
        after: StockPageCursor?): StockStateTreePageV1 {
        pointGuard?.run?.invoke()
        return RuntimeStockStateTreeProjectionV1.scanPage(root, query, after?.order, nodes)
    }

    suspend fun requireRetainedOriginal(operationId: OperationId, operation: OperationRow?, journal: JournalRow?) {
        pointGuard?.run?.invoke()
        val proof = readHistoryStatePoint(root, RuntimeHistoryStateValues.originalKey(DomainId(operationId.value)), nodes)
        when (proof) {
            RuntimeStateTreePointResultV1.Absent -> historyShapeV2(operation == null && journal == null)
            is RuntimeStateTreePointResultV1.Present -> {
                val row = operation ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                val envelope = journal ?: throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
                val value = HistoryBinaryReaderV2(proof.entry.unsafeValue(), RuntimeHistoryStateValues.ORIGINAL_VALUE_BYTES)
                try {
                    historySequenceV2(value.long())
                    val epoch = value.long()
                    val sequence = value.long()
                    val digest = value.digest()
                    value.digest()
                    value.end()
                    historyShapeV2(row.operationId == operationId.value && envelope.operationId == row.operationId &&
                        epoch == row.epoch && envelope.epoch == epoch &&
                        sequence == row.sequence && envelope.sequence == sequence && envelope.hash == digest.value)
                } finally { value.clear() }
            }
        }
    }

    suspend fun requireRowTip(table: RuntimeHistoryTableV2, key: ByteArray, tip: RuntimeHistoryRowTipRowV2?) {
        if (tip != null) {
            tip.requireShape()
            historyShapeV2(tip.tableTag == table.tag && tip.key.contentEquals(key))
        }
        requireValue(RuntimeHistoryStateValues.rowTipKey(table, key), tip?.let { RuntimeHistoryStateValues.rowTipValue(it) })
    }

    suspend fun receiptEvents(saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator> {
        pointGuard?.run?.invoke()
        return RuntimeHistoryStateValues.readReceiptEvents(root, nodes, saleId)
    }

    suspend fun requirePhysicalRow(
        table: RuntimeHistoryTableV2,
        packedKey: ByteArray,
        physical: NativeHistoryPhysicalRowV2?,
    ) {
        pointGuard?.run?.invoke()
        RuntimeHistoryStateValues.requirePhysicalRow(root, nodes, table, packedKey, physical)
    }

    private suspend fun requireValue(key: RuntimeStateTreeKeyV1, value: ByteArray?) {
        pointGuard?.run?.invoke()
        val proof = readHistoryStatePoint(root, key, nodes)
        historyShapeV2(when (proof) {
            RuntimeStateTreePointResultV1.Absent -> value == null
            is RuntimeStateTreePointResultV1.Present -> value != null && proof.entry.unsafeValue().contentEquals(value)
        })
    }
}

internal suspend fun readHistoryStatePoint(
    root: RuntimeStateTreeRootV1,
    key: RuntimeStateTreeKeyV1,
    nodes: RuntimeStateTreeNodeStoreV1,
): RuntimeStateTreePointResultV1 =
    if (nodes is RoomRuntimeHistoryStateNodes) nodes.readPoint(root, key) else RuntimeStateTreeV1.get(root, key, nodes)
