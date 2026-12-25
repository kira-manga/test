package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryReadPassV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.StoredBytes
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant

internal data class JobIdentity(val kind: String, val digest: PayloadDigest, val bytes: Int)

internal data class AggregateIdentity(
    val scope: String,
    val kind: String,
    val id: String,
    val revision: Long,
    val hash: String,
)

internal data class IndexIdentity(
    val table: RuntimeHistoryTableV2,
    val scope: String,
    val kind: String,
    val id: String,
    val revision: Long,
    val hash: String,
    val producerOperationId: String,
)

internal fun RuntimeHistoryScanner.startCommand(row: JournalRow) {
    try {
        historyShapeV2(command == null && row.scope == scopeKey && row.assignmentId == coordinates.assignmentId.value)
        val previousEpoch = previousCommandEpoch
        if (previousEpoch == null && row.epoch == definition.definition.authorityEpoch.value)
            historyShapeV2(row.sequence == 1L && row.previousHash == firstChild.installationGenesisDigest.value)
        else if (previousEpoch == row.epoch)
            historyShapeV2(row.sequence == previousCommandSequence + 1 && row.previousHash == previousCommandHash)
        else {
            historyShapeV2(row.sequence == 1L && row.epoch > (previousEpoch ?: definition.definition.authorityEpoch.value))
            holds += RuntimeHistoryReadHold.RECOVERY_ORIGIN_AND_RESOURCE_CROSSWALKS_UNJOINED
        }
        // The first fragment may contain only a four-byte frame length. The
        // decoder allocates that announced frame before further chunks arrive.
        coldScanMemory?.beforeTraversalAllocation(16L * STOCK_FRAME_BYTES_V2 + 32L * 1024)
        command = CommandScan(this, row)
    } catch (failure: Throwable) { row.envelope.fill(0); throw failure }
}

internal class CommandScan(
    private val scanner: RuntimeHistoryScanner,
    val journal: JournalRow,
) {
    private var operation: OperationRow? = null
    private var legacy: RetainedCommandEvidence? = null
    private val root: JournalRootV2? = if (RetainedCommandFramesV2.isRoot(journal.envelope)) RetainedCommandFramesV2.decodeRoot(journal.envelope) else null
    private var operationRows = 0
    private var commandAudits = 0
    private var outboxRows = 0
    private var fragmentRows = 0L
    private var previousFragmentBytes: Int? = null
    private val jobs = mutableListOf<JobIdentity>() // Existing bounded <=32 jobs, not the write stream.
    private val fragmentChain = StockFragmentChainV2()
    private val frameOrder = StockFrameOrderV2()
    private var normalized: StoredBytes? = null
    private var result: StoredBytes? = null
    private var parsedJobs = 0
    private val parser = StockFrameStreamDecoderV2 { bytes ->
        try {
            val frame = RetainedCommandFramesV2.decode(bytes)
            val canonical = RetainedCommandFramesV2.encode(frame)
            try { historyShapeV2(canonical.contentEquals(bytes)) } finally { canonical.fill(0) }
            frameOrder.append(frame, bytes.size)
            when (frame) {
                is RetainedCommandFrameV2.Normalized -> { historyShapeV2(normalized == null); normalized = frame.body }
                is RetainedCommandFrameV2.Result -> {
                    historyShapeV2(result == null); result = frame.body
                    val raw = frame.body.copyBytes()
                    try { historyShapeV2(sha256(raw) == requireNotNull(root).identity.resultHash) } finally { raw.fill(0) }
                }
                is RetainedCommandFrameV2.Job -> {
                    historyShapeV2(frame.ordinal == parsedJobs.toLong() + 1 && parsedJobs < jobs.size)
                    val expected = jobs[parsedJobs++]; val raw = frame.value.body.copyBytes()
                    try { historyShapeV2(frame.value.kind == expected.kind && raw.size == expected.bytes && sha256(raw) == expected.digest) }
                    finally { raw.fill(0) }
                }
                is RetainedCommandFrameV2.Write -> {
                    val raw = frame.value.payload.copyBytes()
                    try { historyShapeV2(sha256(raw) == frame.value.payloadDigest) } finally { raw.fill(0) }
                }
                is RetainedCommandFrameV2.Claim, is RetainedCommandFrameV2.Source,
                is RetainedCommandFrameV2.Effect, is RetainedCommandFrameV2.Resource -> Unit
            }
            // Typed framing alone is not a native mutation/producer crosswalk. The
            // separately core-owned join must close EVERY source, mutation and actual
            // installed business producer before any ordinary hold can be removed.
        } finally { bytes.fill(0) }
    }
    var operationsEnded = false
    var auditsEnded = false
    var outboxEnded = false

    fun operation(row: OperationRow) {
        try {
            historyShapeV2(++operationRows == 1 && operation == null && row.scope == scanner.scopeKey && row.operationId == journal.operationId)
            operation = row
            if (root == null) legacy = requireNotNull(decodeRetainedCommand(scanner.scope, OperationId(row.operationId), row, journal))
            else {
                val i = root.identity; val producer = i.producer
                historyShapeV2(i.scope == scanner.scope && row.operationId == producer.operationId.value && row.actorId == producer.originalActorId.value &&
                    row.command == producer.command.name && row.commandVersion == producer.command.version && row.digest == producer.semanticDigest.value &&
                    row.outcome == "committed" && row.resultHash == i.resultHash.value && sha256(row.result) == i.resultHash &&
                    row.sequence == i.sequence.value && journal.sequence == row.sequence && row.epoch == i.authorityEpoch.value && journal.epoch == row.epoch &&
                    row.committedAt == i.recordedAt.toString() && row.authenticationId == i.authenticationId.value && row.policyRevision == i.policyRevision.value &&
                    journal.assignmentId == i.assignmentId.value && journal.previousHash == i.previousJournalHash.value)
            }
        } catch (failure: Throwable) { row.result.fill(0); throw failure }
    }

    fun audit(row: AuditRow) {
        historyShapeV2(operationsEnded && !auditsEnded)
        val op = requireNotNull(operation)
        historyShapeV2(row.scope == scanner.scopeKey && row.operationId == op.operationId && row.originalActorId == op.actorId)
        val originalKind = if (legacy?.nativeOriginalProvenance == null) "command.${op.outcome}" else "native-original.retained"
        if (row.kind == originalKind) {
            historyShapeV2(++commandAudits == 1 && row.actorId == op.actorId && row.policyRevision == op.policyRevision &&
                row.recordedAt == op.committedAt && row.digest == op.digest)
        } else {
            historyShapeV2(row.kind == "result.supervisor-read")
            val raw = runtimeHistoryFramedText(listOf(op.operationId, op.actorId))
            try { historyShapeV2(row.digest == sha256(raw).value) } finally { raw.fill(0) }
            historyShapeV2(UtcInstant.parseCanonical(row.recordedAt) >= UtcInstant.parseCanonical(op.committedAt))
        }
    }

    fun outbox(row: OutboxRow) {
        historyShapeV2(auditsEnded && !outboxEnded && row.scope == scanner.scopeKey && row.operationId == journal.operationId && row.ordinal == outboxRows)
        if (outboxRows == 0) {
            val fields = listOf("ukkera.journal-upload/v1", scanner.scope.branchId.value, journal.epoch.toString(), journal.sequence.toString(), journal.hash)
            val raw = runtimeHistoryFramedText(fields)
            try { historyShapeV2(row.kind == SYNC_JOB && row.body.contentEquals(raw) && sha256(raw).value == row.bodyHash) }
            finally { raw.fill(0) }
        } else {
            historyShapeV2(row.kind != SYNC_JOB && jobs.size < MAX_JOBS)
            jobs += JobIdentity(row.kind, PayloadDigest(row.bodyHash), row.body.size)
            legacy?.let { old ->
                historyShapeV2(outboxRows <= old.jobs.size)
                val expected = old.jobs[outboxRows - 1]
                val raw = expected.body.copyBytes()
                try { historyShapeV2(expected.kind == row.kind && raw.contentEquals(row.body)) } finally { raw.fill(0) }
            }
        }
        outboxRows++
    }

    suspend fun fragment(row: RuntimeHistoryRowViewV2) {
        val actualRoot = requireNotNull(root)
        historyShapeV2(outboxEnded && row.text("scope") == scanner.scopeKey && row.text("operationId") == journal.operationId &&
            row.number("ordinal") == fragmentRows && fragmentRows < actualRoot.fragmentCount &&
            (previousFragmentBytes == null || previousFragmentBytes == STOCK_JOURNAL_FRAGMENT_BYTES_V2))
        val expectedByteCount = row.number("byteCount")
        val stored = row.bytes("payload")
        val raw = try {
            StorageBlobCompressionV1.decode(
                stored,
                STOCK_JOURNAL_FRAGMENT_BYTES_V2,
                expectedLength = expectedByteCount.toInt(),
            )
        } catch (_: IllegalStateException) {
            stored.fill(0); historyShapeV2(false); error("unreachable")
        } catch (_: IllegalArgumentException) {
            stored.fill(0); historyShapeV2(false); error("unreachable")
        }
        if (raw !== stored) stored.fill(0)
        try {
            historyShapeV2(raw.size.toLong() == expectedByteCount && sha256(raw).value == row.text("payloadHash"))
            fragmentChain.append(fragmentRows, raw); parser.append(raw)
            fragmentRows = scanner.addCount(fragmentRows); previousFragmentBytes = raw.size
        } finally {
            raw.fill(0)
        }
    }

    fun endOperations() { historyShapeV2(!operationsEnded && operationRows == 1); operationsEnded = true }
    fun endAudits() { historyShapeV2(operationsEnded && !auditsEnded && commandAudits == 1); auditsEnded = true }
    fun endOutbox() { historyShapeV2(auditsEnded && !outboxEnded && outboxRows > 0); outboxEnded = true }

    suspend fun finish() {
        historyShapeV2(operationsEnded && auditsEnded && outboxEnded && commandAudits == 1 && outboxRows > 0)
        val op = requireNotNull(operation)
        if (root == null) historyShapeV2(fragmentRows == 0L && outboxRows == requireNotNull(legacy).jobs.size + 1)
        else {
            parser.finish(); frameOrder.finish(root.counts, root.sectionBytes)
            val actual = fragmentChain.finish()
            historyShapeV2(fragmentRows == root.fragmentCount && actual.count == root.fragmentCount && actual.bytes == root.streamBytes &&
                actual.commitment == root.commitment && parsedJobs == jobs.size && root.counts[4] == jobs.size.toLong())
            val raw = requireNotNull(result).copyBytes()
            try { historyShapeV2(raw.contentEquals(op.result)) } finally { raw.fill(0) }
            historyShapeV2(semanticDigest(scanner.scope, root.identity.producer.originalActorId, root.identity.producer.command,
                requireNotNull(normalized)) == root.identity.producer.semanticDigest)
        }
        val joinedBusiness = scanner.business
        if (scanner.cold == null && joinedBusiness?.enabled == true) {
            when (joinedBusiness.joinWithOutcome(journal, op)) {
                RuntimeBusinessHistoryJoinOutcome.JOINED -> Unit
                RuntimeBusinessHistoryJoinOutcome.UNQUALIFIED_FINITE_APPROVAL_ABSENT ->
                    scanner.holds += RuntimeHistoryReadHold.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE
                RuntimeBusinessHistoryJoinOutcome.UNSUPPORTED -> scanner.holdUnjoinedAuthorization()
            }
        }
        val retainedLegacy = legacy
        if (scanner.earlierTarget == null && !scanner.pendingOriginalRecovery && !scanner.heldSnapshotOverflow &&
            retainedLegacy != null && retainedLegacy.command in HELD_PURCHASING_PRODUCER_COMMANDS
        ) {
            if (scanner.heldPurchasingProducers.size < 512) {
                scanner.heldPurchasingProducers[retainedLegacy.operationId] = retainedLegacy
            } else scanner.heldSnapshotOverflow = true
        }
        scanner.previousCommandEpoch = journal.epoch
        scanner.previousCommandSequence = journal.sequence
        scanner.previousCommandHash = journal.hash
        scanner.commandCount = scanner.addCount(scanner.commandCount)
    }

    fun clear() {
        journal.envelope.fill(0); operation?.result?.fill(0); operation = null
        // The original fixed decoder owns its unfinished frame; its explicit disposal
        // is part of the coordinated stock source, not a second decoder implementation.
        parser.clear()
        normalized = null; result = null; legacy = null; jobs.clear()
    }
}

internal fun aggregateIdentity(row: RuntimeHistoryRowViewV2): AggregateIdentity =
    AggregateIdentity(row.text("scope"), row.text("kind"), row.text("id"), row.number("revision"), row.text("payloadHash"))

internal fun indexIdentity(row: RuntimeHistoryRowViewV2): IndexIdentity = IndexIdentity(row.table, row.text("scope"), row.text("recordKind"),
    row.text("recordId"), row.number("aggregateGeneration"), row.text("payloadHash"), row.text("producerOperationId"))

internal fun matches(index: IndexIdentity, aggregate: AggregateIdentity) {
    historyShapeV2(index.table == projectionTable(aggregate.kind) && index.scope == aggregate.scope && index.kind == aggregate.kind &&
        index.id == aggregate.id && index.revision == aggregate.revision && index.hash == aggregate.hash)
}

internal fun RuntimeHistoryScanner.consumeStock(row: RuntimeHistoryRowViewV2, pass: NativeHistoryReadPassV2) {
    when (pass) {
        NativeHistoryReadPassV2.STOCK_AGGREGATES -> {
            finishStockAggregate()
            stockAggregate = aggregateIdentity(row); stockProjectionCount = 0; stockProjectionEnded = false
            stockAggregateCount = addCount(stockAggregateCount)
        }
        NativeHistoryReadPassV2.STOCK_PROJECTION -> {
            historyShapeV2(++stockProjectionCount == 1); matches(indexIdentity(row), requireNotNull(stockAggregate))
        }
        NativeHistoryReadPassV2.STOCK_REVERSE -> {
            historyShapeV2(stockIndex == null)
            stockIndex = indexIdentity(row); stockReverseAggregateCount = 0; stockReverseCount = addCount(stockReverseCount)
        }
        NativeHistoryReadPassV2.STOCK_REVERSE_AGGREGATE -> {
            historyShapeV2(++stockReverseAggregateCount == 1); matches(requireNotNull(stockIndex), aggregateIdentity(row))
        }
        else -> error("unreachable")
    }
}

internal fun RuntimeHistoryScanner.finishStockAggregate() {
    stockAggregate?.let {
        if (projectionTable(it.kind) == null) historyShapeV2(stockProjectionCount == 0 && !stockProjectionEnded)
        else historyShapeV2(stockProjectionCount == 1 && stockProjectionEnded)
    }
    stockAggregate = null
}

internal fun projectionTable(kind: String): RuntimeHistoryTableV2? = runtimeStockProjectionTable(kind)

internal suspend fun RuntimeHistoryScanner.consumeCommandOrStockRow(
    pass: NativeHistoryReadPassV2,
    row: RuntimeHistoryRowViewV2,
): Boolean {
    when (pass) {
        NativeHistoryReadPassV2.COMMANDS -> startCommand(row.journal())
        NativeHistoryReadPassV2.COMMAND_OPERATION -> requireNotNull(command).operation(row.operation())
        NativeHistoryReadPassV2.COMMAND_AUDIT -> {
            requireNotNull(command).audit(row.audit()); commandAuditCount = addCount(commandAuditCount)
        }
        NativeHistoryReadPassV2.COMMAND_OUTBOX -> {
            val outbox = row.outbox()
            try { requireNotNull(command).outbox(outbox); commandOutboxCount = addCount(commandOutboxCount) }
            finally { outbox.body.fill(0) }
        }
        NativeHistoryReadPassV2.COMMAND_FRAGMENT -> {
            requireNotNull(command).fragment(row); commandFragmentCount = addCount(commandFragmentCount)
        }
        NativeHistoryReadPassV2.STOCK_AGGREGATES, NativeHistoryReadPassV2.STOCK_PROJECTION,
        NativeHistoryReadPassV2.STOCK_REVERSE, NativeHistoryReadPassV2.STOCK_REVERSE_AGGREGATE -> consumeStock(row, pass)
        else -> return false
    }
    return true
}

internal suspend fun RuntimeHistoryScanner.commandOrStockBoundary(
    pass: NativeHistoryReadPassV2,
    table: RuntimeHistoryTableV2,
): Boolean {
    when (pass) {
        NativeHistoryReadPassV2.COMMAND_OPERATION -> { historyShapeV2(table == RuntimeHistoryTableV2.OPERATION); requireNotNull(command).endOperations() }
        NativeHistoryReadPassV2.COMMAND_AUDIT -> { historyShapeV2(table == RuntimeHistoryTableV2.AUDIT); requireNotNull(command).endAudits() }
        NativeHistoryReadPassV2.COMMAND_OUTBOX -> { historyShapeV2(table == RuntimeHistoryTableV2.OUTBOX); requireNotNull(command).endOutbox() }
        NativeHistoryReadPassV2.COMMAND_FRAGMENT -> {
            historyShapeV2(table == RuntimeHistoryTableV2.JOURNAL_FRAGMENT)
            val active = requireNotNull(command)
            try { active.finish() } finally { active.clear(); command = null }
        }
        NativeHistoryReadPassV2.STOCK_PROJECTION -> {
            historyShapeV2(table == projectionTable(requireNotNull(stockAggregate).kind) && stockProjectionCount == 1 && !stockProjectionEnded)
            stockProjectionEnded = true
        }
        NativeHistoryReadPassV2.STOCK_REVERSE_AGGREGATE -> {
            historyShapeV2(table == RuntimeHistoryTableV2.AGGREGATE && stockIndex != null && stockReverseAggregateCount == 1)
            stockIndex = null
        }
        else -> return false
    }
    return true
}
