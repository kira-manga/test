package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** One genuine chronological command, after the complete same-session native
 * transcript has closed. Every independent version is crossmatched here; images
 * remain scoped store loans when consumed, rather than a second retained estate. */
internal suspend fun <T> RuntimeBusinessHistoryJoin.withPreparedColdCommand(
    operationId: OperationId,
    use: suspend (RuntimeBusinessHistoryJoin.CommandCapture) -> T,
): T {
    val store = coldStore ?: runtimeHistoryMalformed()
    historyShapeV2(enabled && active == null && currentFood == null && !historyComplete &&
        coldOriginalLoans.isEmpty() && captures.size == 1 && originals.isEmpty())
    val captured = byOperation[operationId] ?: runtimeHistoryMalformed()
    historyShapeV2(captures[captured.header.sequence] === captured && !captured.joined &&
        coldOwnedCommandVersions == captured.mutations.size)
    return store.withMatchedVersionImages(captured.header.sequence, captured.mutations.size,
        { captured.mutations[it].wire }, { captured.mutations[it].descriptor.key }, observe = { ordinal, image, receiptEvent ->
        val mutation = captured.mutations[ordinal]
        historyShapeV2(mutation.descriptor.ordinal == ordinal && !mutation.seen && mutation.image == null &&
            (image == 0L) == (mutation.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) &&
            (!receiptEvent || image > 0L && mutation.table == RuntimeHistoryTableV2.AGGREGATE))
        mutation.coldImagePosition = image
        mutation.coldReceiptEvent = receiptEvent
        mutation.seen = true
    }) {
        withLiteralPrefetchKeys(store, captured.dependencies) { keys ->
            store.withBeforeKeyCut(captured.header.sequence, keys) {
                lineageClosed = true
                historyShapeV2(coldOriginalLoans[operationId] == null && captured.producer.operationId == operationId)
                use(captured)
            }
        }
    }
}

/** Retire only after the complete original, business producer and resource join.
 * The scanner retires its exact authorization proof separately before proceeding. */
internal fun RuntimeBusinessHistoryJoin.retireColdCommand(operationId: OperationId) {
    val store = coldStore ?: runtimeHistoryMalformed()
    val captured = completedColdCapture(operationId)
    coldLastRetiredSequence = captured.header.sequence
    clearOwnedColdValues()
    captured.clear(); captures.clear(); byOperation.clear(); originals.clear(); versionCount = 0
    releaseColdOwnedCommand()
    val released = retainedBytes - coldRecipientBytes; retainedBytes = coldRecipientBytes
    store.releaseOwnedBytes(released)
}

internal fun RuntimeBusinessHistoryJoin.completedColdCapture(
    operationId: OperationId,
    allowUnqualifiedFiniteApproval: Boolean = false,
): RuntimeBusinessHistoryJoin.CommandCapture {
    historyShapeV2(enabled && lineageClosed && active == null && currentFood == null && context == null &&
        coldStore != null && coldOriginalLoans.isEmpty() && captures.size == 1 && originals.size == 1)
    val captured = byOperation[operationId] ?: runtimeHistoryMalformed()
    historyShapeV2((captured.joined || (allowUnqualifiedFiniteApproval && captured.integrityVerified())) &&
        captured.header.sequence > coldLastRetiredSequence &&
        captures[captured.header.sequence] === captured && coldOwnedCommandVersions == captured.mutations.size &&
        originals[operationId]?.let { runtimeHistoryProducerIdentity(it) } == captured.producer)
    return captured
}

internal fun RuntimeBusinessHistoryJoin.retireUnqualifiedFiniteApprovalColdCommand(operationId: OperationId) {
    val store = coldStore ?: runtimeHistoryMalformed()
    val captured = completedColdCapture(operationId, allowUnqualifiedFiniteApproval = true)
    historyShapeV2(!captured.joined && captured.unqualifiedFiniteApprovalAbsent)
    coldLastRetiredSequence = captured.header.sequence
    clearOwnedColdValues()
    captured.clear(); captures.clear(); byOperation.clear(); originals.clear(); versionCount = 0
    releaseColdOwnedCommand()
    val released = retainedBytes - coldRecipientBytes; retainedBytes = coldRecipientBytes
    store.releaseOwnedBytes(released)
}

/** Transfer this completed capture and its exact earlier original within the
 * owning native read. A streamed original keeps a real reader using the same
 * independently matched lineage and every fragment/EOF check. */
internal suspend fun RuntimeBusinessHistoryJoin.retainCompletedRetailOriginal(
    operationId: OperationId,
    codec: StockCanonicalProjectionV2,
    retireEmployeeProof: (() -> Unit)? = null,
    replayForRetained: RuntimeHistoryColdOriginalRejoin? = null,
): RuntimeHistoryColdReplayLoan? {
    val store = coldStore ?: runtimeHistoryMalformed()
    val captured = completedColdCapture(operationId)
    val original = checkNotNull(originals[operationId])
    val eligible = when (original) {
        is RetainedOriginalV2.Legacy -> original.evidence.committed &&
            captured.producer.command in RETAINED_RETAIL_LITERAL_ORIGINALS
        is RetainedOriginalV2.Streamed -> captured.producer.command in RETAINED_RETAIL_STREAMED_ORIGINALS
    }
    if (captured.header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY || !eligible ||
        captured.approvalHistory != null ||
        captured.nativeEmployeeStart != null || captured.foundingAdditionalSupervisorReview != null) return null
    val employee = captured.employee
    val native = captured.nativeOriginal
    if (employee != null) {
        if (native != null || employee.actionApprovalId != null) return null
        if (captured.producer.originalActorId == coordinates.firstActorId) {
            if (captured.employeeHistory != null || retireEmployeeProof != null ||
                employee.authorization.actorId != coordinates.firstActorId ||
                employee.authorization.deviceId != coordinates.deviceId) return null
        } else {
            val proof = captured.employeeHistory ?: return null
            if (retireEmployeeProof == null ||
                employee.authorization.actorId != captured.producer.originalActorId) return null
            proof.requireCaptured(session, captured.header, captured.eventDigest, employee)
            historyShapeV2(proof.joined)
        }
    } else {
        if (captured.employeeHistory != null || retireEmployeeProof != null) return null
        val provenance = native?.provenance ?: return null
        val sources = provenance.nativeOriginal
        val domain = RuntimeBusinessHistoryJoin.supportedColdNativeOriginalDomain(native)
        if ((domain != NativeOriginalDomain.RETAIL_PAYMENT_V3 && domain != NativeOriginalDomain.RETAIL_REFUND_V3) ||
            provenance.historicalStart.masterDeviceId != coordinates.deviceId ||
            provenance.currentWriter.installationId != coordinates.installationId ||
            provenance.currentWriter.masterDeviceId != coordinates.deviceId ||
            sources.masterSource.installationId != coordinates.installationId ||
            sources.clientSource.installationId != coordinates.installationId ||
            sources.masterSource.deviceId != coordinates.deviceId ||
            sources.clientSource.deviceId != coordinates.deviceId) return null
    }
    val current = currentCoroutineContext()
    current.ensureActive()
    // The native certificate and provenance are already charged by captureBound.
    // Here only the fixed event header and closed cohost authorization evidence
    // outlive the chronological parser. Its decoding budget retires separately.
    val facts = RuntimeBusinessHistoryJoin.COLD_COMPLETED_EVENT_FACTS_BYTES
    val readerBytes = if (original is RetainedOriginalV2.Streamed) RuntimeBusinessHistoryJoin.COLD_COMPLETED_STREAM_READER_BYTES else 0L
    val additional = facts + readerBytes
    // Only the completed capture and original are transferred. BEFORE rows
    // from its producer have been consumed and their plaintext can retire.
    clearOwnedColdAggregates()
    val owned = historyAddV2(retainedBytes - coldRecipientBytes, additional, RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES)
    try { store.reserveOwnedBytes(additional) }
    catch (rejected: RuntimeHistoryFormatRejectedV2) {
        if (rejected.failure == RuntimeHistoryFormatFailureV2.CAPACITY) return null
        throw rejected
    }
    var transferred = false
    try {
        val retained = when (original) {
            is RetainedOriginalV2.Legacy -> CompletedRetailOriginal(store, captured, original, owned, retireEmployeeProof)
            is RetainedOriginalV2.Streamed -> {
                val reader = RuntimeBusinessHistoryJoin(session, producer, codec, store,
                    checkNotNull(replayForRetained ?: coldOriginalRejoin), sharedContext = contextData)
                reader.takeCompletedColdStream(captured, original.evidence, owned, current, retireEmployeeProof)
            }
        }
        coldLastRetiredSequence = captured.header.sequence
        captures.clear(); byOperation.clear(); originals.clear(); versionCount = 0
        coldOwnedCommandVersions = null
        retainedBytes = coldRecipientBytes
        transferred = true
        return retained
    } finally { if (!transferred) store.releaseOwnedBytes(additional) }
}

internal fun RuntimeBusinessHistoryJoin.takeCompletedColdStream(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedStreamedCommand,
    bytes: Long,
    current: CoroutineContext,
    retireEmployeeProof: (() -> Unit)?,
): RuntimeHistoryColdReplayLoan {
    val retained = RetainedOriginalV2.Streamed(
        RetainedStreamedCommand(this, original.root, original.journalHash, original.normalized, original.result))
    val command = RuntimeHistoricalCommand(this, captured, retained)
    val loan = object : RuntimeHistoryColdReplayLoan {
        private var retired = false
        override val session get() = this@takeCompletedColdStream.session
        override val capture get() = command.capture
        override val original get() = command.original

        override suspend fun settleEarlierLoans() = settleColdLoanDependencies(command)

        override fun retireSettled() {
            historyShapeV2(!retired)
            deactivateSettledColdLoan(command)
            retired = true
            var retireFailure: Throwable? = null
            try {
                try { retireEmployeeProof?.invoke() } catch (caught: Throwable) { retireFailure = caught }
                retireColdCommand(command.operationId)
            } catch (caught: Throwable) {
                if (retireFailure == null) retireFailure = caught else if (retireFailure !== caught) retireFailure.addSuppressed(caught)
            } finally {
                try { clear() } catch (cleanup: Throwable) {
                    if (retireFailure == null) retireFailure = cleanup else if (retireFailure !== cleanup) retireFailure.addSuppressed(cleanup)
                }
            }
            retireFailure?.let { throw it }
        }

        override suspend fun close(): Unit = withContext(NonCancellable) {
            if (!retired) {
                retired = true
                var closeFailure: Throwable? = null
                try { closeColdLoan(command) } catch (caught: Throwable) { closeFailure = caught }
                try { retireEmployeeProof?.invoke() } catch (caught: Throwable) {
                    if (closeFailure == null) closeFailure = caught else if (closeFailure !== caught) closeFailure.addSuppressed(caught)
                }
                try { clearCold() } catch (cleanup: Throwable) {
                    if (closeFailure == null) closeFailure = cleanup else if (closeFailure !== cleanup) closeFailure.addSuppressed(cleanup)
                }
                closeFailure?.let { throw it }
            }
        }
    }
    captures[captured.header.sequence] = captured
    byOperation[command.operationId] = captured
    originals[command.operationId] = retained
    lineageClosed = true
    active = command
    heldColdOriginal = command
    context = current
    versionCount = captured.mutations.size
    coldOwnedCommandVersions = versionCount
    retainedBytes = bytes
    return loan
}

/** A fresh genuine replay may lend only its fully joined, still-active original.
 * The caller owns the surrounding authorization scope and exact proof retirement.
 * No DATA joined marker is written for this rejoin. */
internal suspend fun RuntimeBusinessHistoryJoin.joinForColdLoan(
    journal: JournalRow,
    operation: OperationRow,
): RuntimeHistoricalCommand? {
    historyShapeV2(coldStore != null && heldColdOriginal == null)
    if (joinBound(journal, operation, holdColdOriginal = true) != RuntimeBusinessHistoryJoinOutcome.JOINED) return null
    return heldColdOriginal ?: runtimeHistoryMalformed()
}

/** Deactivate only this exact held owner, after releasing its independent earlier
 * loans. Cleanup deliberately does not require a live/cancellable read context.
 * Its current capture/proof stays owned until the caller retires authorization and
 * calls retireColdCommand; no second activation is possible. */
internal suspend fun RuntimeBusinessHistoryJoin.closeColdLoan(command: RuntimeHistoricalCommand) {
    requireHeldColdLoan(command)
    try { closeColdOriginalLoans() }
    finally { heldColdOriginal = null; active = null; context = null }
}

internal suspend fun RuntimeBusinessHistoryJoin.settleColdLoanDependencies(command: RuntimeHistoricalCommand) {
    requireHeldColdLoan(command)
    closeColdOriginalLoans()
    clearOwnedColdAggregates()
}

internal fun RuntimeBusinessHistoryJoin.deactivateSettledColdLoan(command: RuntimeHistoricalCommand) {
    requireHeldColdLoan(command)
    historyShapeV2(coldOriginalLoans.isEmpty())
    heldColdOriginal = null; active = null; context = null
}

internal fun RuntimeBusinessHistoryJoin.requireHeldColdLoan(command: RuntimeHistoricalCommand) {
    historyShapeV2(coldStore != null && heldColdOriginal === command && active === command &&
        command.capture.joined && captures[command.capture.header.sequence] === command.capture &&
        byOperation[command.operationId] === command.capture && originals[command.operationId] === command.original)
}

internal suspend fun RuntimeBusinessHistoryJoin.aggregateBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    key: AggregateKey,
): StoredAggregate? =
    withBefore(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, key), capture.header.sequence) {
        it?.let { value -> storedAggregate(value) }
    }

/** Pre-selects exact native BEFORE floors for a bounded set of known aggregate and
 * claim keys using the existing audited `withBeforeKeyCut` cut. Falls back cleanly
 * to ordinary individual lookups if cold memory headroom is tight. */
internal suspend fun <T> RuntimeBusinessHistoryJoin.withBeforePrefetch(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    aggregates: List<AggregateKey>,
    claims: List<ClaimKey>,
    use: suspend () -> T,
): T {
    historyShapeV2(enabled && lineageClosed)
    val store = coldStore ?: return use()
    val sequence = capture.header.sequence
    if (sequence <= 1L || (aggregates.isEmpty() && claims.isEmpty())) return use()
    val limit = minOf(256, SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT)
    val uniqueAggregates = LinkedHashSet<AggregateKey>(minOf(aggregates.size, limit))
    for (key in aggregates) {
        if (uniqueAggregates.size >= limit) break
        uniqueAggregates += key
    }
    val remainingForClaims = limit - uniqueAggregates.size
    val uniqueClaims = LinkedHashSet<ClaimKey>(minOf(claims.size, remainingForClaims))
    if (remainingForClaims > 0) {
        for (key in claims) {
            if (uniqueClaims.size >= remainingForClaims) break
            uniqueClaims += key
        }
    }
    val count = uniqueAggregates.size + uniqueClaims.size
    if (count == 0) return use()
    val reserved = 256L + count.toLong() * (RuntimeHistoryProfileV2.MAX_KEY_BYTES + 256L)
    try { store.reserveOwnedBytes(reserved) }
    catch (failure: RuntimeHistoryFormatRejectedV2) {
        if (failure.failure != RuntimeHistoryFormatFailureV2.CAPACITY) throw failure
        return use()
    }
    val keys = ArrayList<ByteArray>(count)
    var owned = reserved
    var totalInputBytes = 0L
    val maxBatchBytes = SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_BYTES.toLong()
    fun tryAddKey(encoded: ByteArray): Boolean {
        val nextInputBytes = totalInputBytes + encoded.size.toLong() + 64L
        if (nextInputBytes > maxBatchBytes) {
            encoded.fill(0)
            return false
        }
        keys += encoded
        totalInputBytes = nextInputBytes
        return true
    }
    try {
        var budgetOk = true
        for (key in uniqueAggregates) {
            if (!tryAddKey(runtimeHistoryTokenKey(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, key)))) {
                budgetOk = false
                break
            }
        }
        if (budgetOk) {
            for (key in uniqueClaims) {
                if (!tryAddKey(runtimeHistoryTokenKey(RuntimeHistoryTableV2.CLAIM, runtimeHistoryClaimToken(scope, key)))) break
            }
        }
        if (keys.isEmpty()) return use()
        val selectionBytes = 256L + keys.sumOf { it.size + 256L }
        historyShapeV2(selectionBytes <= owned)
        store.releaseOwnedBytes(owned - selectionBytes)
        owned = selectionBytes
        return store.withBeforeKeyCut(sequence, keys, use)
    } finally {
        keys.forEach { it.fill(0) }
        keys.clear()
        store.releaseOwnedBytes(owned)
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.originalBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    operationId: OperationId,
): RetainedOriginalV2? {
    historyShapeV2(enabled && lineageClosed)
    if (coldStore != null) return pinnedEarlierOriginal(capture, operationId)?.original
    val prior = byOperation[operationId] ?: return null
    historyShapeV2(prior.header.sequence < capture.header.sequence && prior.header.commandEpoch == capture.header.commandEpoch &&
        prior.header.assignmentId == capture.header.assignmentId && prior.scope == capture.scope &&
        prior.scope == scope && prior.integrityVerified())
    return originals[operationId] ?: runtimeHistoryMalformed()
}

internal suspend fun RuntimeBusinessHistoryJoin.aggregateSourceBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    key: AggregateKey,
): RuntimeHistoricalAggregateSource? {
    return withBefore(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, key), capture.header.sequence) { mutation ->
        if (mutation == null) return@withBefore null
        val row = storedAggregate(mutation)
        historyShapeV2(row.key == key)
        RuntimeHistoricalAggregateSource(row, requireAggregateWriter(capture, mutation, row))
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireAggregateWriter(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    mutation: RuntimeBusinessHistoryJoin.Mutation,
    row: StoredAggregate,
): RetainedOriginalV2 {
    historyShapeV2(mutation.seen && mutation.token == runtimeHistoryAggregateToken(scope, row.key))
    val coldLoan = if (coldStore == null) null else pinnedEarlierOriginalAt(capture, mutation.descriptor.sequence)
    val original = coldLoan?.original ?: run {
        val prior = captures[mutation.descriptor.sequence] ?: runtimeHistoryMalformed()
        originalBefore(capture, prior.producer.operationId) ?: runtimeHistoryMalformed()
    }
    when (original) {
        is RetainedOriginalV2.Legacy -> {
            val write = original.evidence.aggregateWrites.singleOrNull { it.key == row.key } ?: runtimeHistoryMalformed()
            historyShapeV2(write.storageGeneration == row.revision && write.schema == row.schema &&
                write.payload == row.payload && write.payloadDigest == row.digest)
        }
        is RetainedOriginalV2.Streamed -> {
            if (coldLoan != null) requireJoinedColdWrite(coldLoan.capture, original.evidence, mutation)
            else {
                val write = original.evidence.writeRow(row.key) ?: runtimeHistoryMalformed()
                historyShapeV2(write.key == row.key && write.revision == row.revision && write.schema == row.schema &&
                    write.payload == row.payload && write.digest == row.digest)
            }
        }
    }
    return original
}

internal suspend fun RuntimeBusinessHistoryJoin.aggregatesBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
): List<StoredAggregate> {
    if (coldStore != null) runtimeHistoryUnavailable()
    return beforeRows(RuntimeHistoryTableV2.AGGREGATE, capture.header.sequence).map { storedAggregate(it) }
}

internal suspend fun RuntimeBusinessHistoryJoin.forEachAggregateBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    kind: String,
    requireSource: Boolean,
    consume: suspend (StoredAggregate) -> Unit,
) {
    val selected = coldStore?.openAggregateKindBefore(kind, capture.header.sequence)
    forEachBeforeRow(RuntimeHistoryTableV2.AGGREGATE, capture.header.sequence, indexed = selected) { mutation ->
        withImage(mutation) { row ->
            val matches = row.text("kind") == kind
            historyShapeV2(selected == null || matches)
            if (matches) withAggregate(row) { aggregate ->
                if (requireSource) requireAggregateWriter(capture, mutation, aggregate)
                consume(aggregate)
            }
        }
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.forEachIndexedReceiptEventBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    saleId: DomainId,
    consume: suspend (StoredAggregate) -> Unit,
): Boolean {
    historyShapeV2(enabled && lineageClosed && capture.scope == scope)
    val cursor = coldStore?.openReceiptEventsBefore(saleId, capture.header.sequence) ?: return false
    consumeBeforeRows(RuntimeHistoryTableV2.AGGREGATE, capture.header.sequence, cursor) { mutation ->
        withImage(mutation) { row ->
            historyShapeV2(row.text("kind") == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND)
            withAggregate(row, consume)
        }
    }
    return true
}

internal suspend fun RuntimeBusinessHistoryJoin.claimBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    key: ClaimKey,
): DomainId? =
    withBefore(RuntimeHistoryTableV2.CLAIM, runtimeHistoryClaimToken(scope, key), capture.header.sequence) { value ->
        value?.let { withImage(it) { row -> DomainId(row.text("ownerId")) } }
    }

internal suspend fun RuntimeBusinessHistoryJoin.claimKeysBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    namespace: String,
    prefix: String,
): List<ClaimKey> {
    if (coldStore != null) runtimeHistoryUnavailable()
    historyShapeV2(enabled && lineageClosed && capture.scope == scope)
    return beforeRows(RuntimeHistoryTableV2.CLAIM, capture.header.sequence).mapNotNull { mutation ->
        val prior = captures[mutation.descriptor.sequence] ?: runtimeHistoryMalformed()
        historyShapeV2(mutation.seen && prior.integrityVerified() && prior.scope == scope &&
            prior.header.commandEpoch == capture.header.commandEpoch &&
            prior.header.assignmentId == capture.header.assignmentId)
        withImage(mutation) { row ->
            val claim = row.claim()
            val key = ClaimKey(claim.namespace, claim.key)
            historyShapeV2(claim.scope == scope.storageKey() && mutation.token == runtimeHistoryClaimToken(scope, key))
            key.takeIf { it.namespace == namespace && it.key.startsWith(prefix) }
        }
    }.sortedBy { it.key }
}

internal suspend fun RuntimeBusinessHistoryJoin.forEachClaimKeyBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    namespace: String,
    prefix: String,
    consume: suspend (ClaimKey) -> Unit,
) {
    historyShapeV2(enabled && lineageClosed && capture.scope == scope)
    val indexed = coldStore?.openReceiptMembershipBefore(namespace, prefix, capture.header.sequence)
    forEachBeforeRow(RuntimeHistoryTableV2.CLAIM, capture.header.sequence, RuntimeHistoryColdRowOrder.CANONICAL_KEY,
        indexed) { mutation ->
        if (coldStore == null) {
            val prior = captures[mutation.descriptor.sequence] ?: runtimeHistoryMalformed()
            requireEarlierCapture(capture, prior)
        }
        withImage(mutation) { row ->
            val claim = row.claim()
            val key = ClaimKey(claim.namespace, claim.key)
            historyShapeV2(claim.scope == scope.storageKey() && mutation.token == runtimeHistoryClaimToken(scope, key))
            val matches = key.namespace == namespace && key.key.startsWith(prefix)
            historyShapeV2(indexed == null || matches)
            if (matches) {
                if (coldStore != null) pinnedEarlierOriginalAt(capture, mutation.descriptor.sequence)
                consume(key)
            }
        }
    }
}

internal suspend fun <T> RuntimeBusinessHistoryJoin.withOriginalBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    operationId: OperationId,
    use: suspend (RetainedOriginalV2?) -> T,
): T {
    if (coldStore == null) return use(originalBefore(capture, operationId))
    return withColdOriginalBefore(capture, operationId) { use(it?.original) }
}

internal suspend fun <T> RuntimeBusinessHistoryJoin.withColdOriginalBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    operationId: OperationId,
    use: suspend (RuntimeHistoryColdOriginalLoan?) -> T,
): T {
    coldOriginalLoans[operationId]?.let { loan ->
        requireEarlierLoan(capture, loan)
        return use(loan)
    }
    val loan = checkNotNull(coldOriginalRejoin).byOperation(this, capture, operationId) ?: return use(null)
    var failure: Throwable? = null
    return try {
        requireEarlierLoan(capture, loan)
        historyShapeV2(loan.capture.producer.operationId == operationId)
        use(loan)
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally { cleanupAfter(failure) { loan.close() } }
}

internal suspend fun RuntimeBusinessHistoryJoin.pinnedEarlierOriginal(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    operationId: OperationId,
): RuntimeHistoryColdOriginalLoan? {
    coldOriginalLoans[operationId]?.let { requireEarlierLoan(capture, it); return it }
    historyCapacityV2(captures.size < RuntimeBusinessHistoryJoin.MAX_COMMANDS)
    charge(256L)
    val loan = checkNotNull(coldOriginalRejoin).byOperation(this, capture, operationId) ?: return null
    try { historyShapeV2(loan.capture.producer.operationId == operationId) }
    catch (failure: Throwable) { cleanupAfter(failure) { loan.close() }; throw failure }
    return pinEarlierLoan(capture, loan)
}

internal suspend fun RuntimeBusinessHistoryJoin.pinnedEarlierOriginalAt(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    sequence: Long,
): RuntimeHistoryColdOriginalLoan {
    captures[sequence]?.let { prior ->
        val loan = coldOriginalLoans[prior.producer.operationId] ?: runtimeHistoryMalformed()
        requireEarlierLoan(capture, loan)
        return loan
    }
    historyCapacityV2(captures.size < RuntimeBusinessHistoryJoin.MAX_COMMANDS)
    charge(256L)
    val loan = checkNotNull(coldOriginalRejoin).bySequence(this, capture, sequence) ?: runtimeHistoryMalformed()
    try {
        historyShapeV2(loan.capture.header.sequence == sequence)
    } catch (failure: Throwable) {
        cleanupAfter(failure) { loan.close() }
        throw failure
    }
    return pinEarlierLoan(capture, loan)
}

internal suspend fun RuntimeBusinessHistoryJoin.pinEarlierLoan(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    loan: RuntimeHistoryColdOriginalLoan,
): RuntimeHistoryColdOriginalLoan {
    var retained = false; var failure: Throwable? = null
    return try {
        requireEarlierLoan(capture, loan)
        val prior = loan.capture
        historyShapeV2(prior.header.sequence !in captures && prior.producer.operationId !in byOperation &&
            prior.producer.operationId !in originals && prior.producer.operationId !in coldOriginalLoans)
        coldOriginalLoans[prior.producer.operationId] = loan
        captures[prior.header.sequence] = prior; byOperation[prior.producer.operationId] = prior
        originals[prior.producer.operationId] = loan.original
        retained = true
        loan
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally { if (!retained) { detachColdLoan(loan); cleanupAfter(failure) { loan.close() } } }
}

internal fun RuntimeBusinessHistoryJoin.requireEarlierCapture(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    prior: RuntimeBusinessHistoryJoin.CommandCapture,
) {
    historyShapeV2(prior.header.sequence < capture.header.sequence && prior.header.commandEpoch == capture.header.commandEpoch &&
        prior.header.assignmentId == capture.header.assignmentId && prior.scope == capture.scope &&
        prior.scope == scope && prior.integrityVerified())
}

internal suspend fun RuntimeBusinessHistoryJoin.requireEarlierLoan(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    loan: RuntimeHistoryColdOriginalLoan,
) {
    historyShapeV2(enabled && lineageClosed && coldStore != null && loan.session === session &&
        runtimeHistoryProducerIdentity(loan.original) == loan.capture.producer)
    requireEarlierCapture(capture, loan.capture)
    val prior = loan.capture
    prior.employeeHistory?.requireCaptured(session, prior.header, prior.eventDigest, checkNotNull(prior.employee))
    when (val original = loan.original) {
        is RetainedOriginalV2.Legacy -> historyShapeV2(original.evidence.scope == scope &&
            original.evidence.assignmentId == coordinates.assignmentId && original.evidence.authorityEpoch == epoch &&
            original.evidence.sequence.value == prior.header.commandSequence)
        is RetainedOriginalV2.Streamed -> historyShapeV2(original.evidence.identity.scope == scope &&
            original.evidence.identity.assignmentId == coordinates.assignmentId && original.evidence.identity.authorityEpoch == epoch &&
            original.evidence.identity.sequence.value == prior.header.commandSequence)
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireJoinedColdWrite(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedStreamedCommand,
    mutation: RuntimeBusinessHistoryJoin.Mutation,
) {
    original.requireCurrent()
    val expected = captured.mutations.getOrNull(mutation.descriptor.ordinal) ?: runtimeHistoryMalformed()
    // Closing the earlier owner already joined every streamed Write to its
    // independent physical AFTER row and required a complete mutation census.
    // Here the selected BEFORE row must be that very same verified mutation.
    historyShapeV2(coldStore != null && captured.joined && captured.producer == original.identity.producer &&
        mutation.table == RuntimeHistoryTableV2.AGGREGATE && expected.table == mutation.table &&
        mutation.seen && expected.seen && mutation.descriptor.sequence == captured.header.sequence &&
        mutation.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag &&
        mutation.coldImagePosition > 0 && mutation.coldImagePosition == expected.coldImagePosition &&
        mutation.wire.contentEquals(expected.wire))
}

internal suspend fun <T> RuntimeBusinessHistoryJoin.withBefore(
    table: RuntimeHistoryTableV2,
    token: String,
    sequence: Long,
    use: suspend (RuntimeBusinessHistoryJoin.Mutation?) -> T,
): T {
    historyShapeV2(enabled && lineageClosed)
    val store = coldStore ?: return use(before(table, token, sequence))
    val key = runtimeHistoryTokenKey(table, token)
    return try { store.withBefore(table, key, sequence) { mutation ->
        historyShapeV2(mutation == null || mutation.table == table && mutation.token == token &&
            mutation.descriptor.sequence < sequence && mutation.seen)
        use(mutation?.takeIf { it.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag })
    } } finally { key.fill(0) }
}

internal suspend fun RuntimeBusinessHistoryJoin.forEachBeforeRow(
    table: RuntimeHistoryTableV2,
    sequence: Long,
    order: RuntimeHistoryColdRowOrder = RuntimeHistoryColdRowOrder.AFTER_ROW_ID,
    indexed: RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>? = null,
    use: suspend (RuntimeBusinessHistoryJoin.Mutation) -> Unit,
) {
    historyShapeV2(enabled && lineageClosed)
    val store = coldStore
    if (store == null) {
        val rows = beforeRows(table, sequence)
        val ordered = if (order == RuntimeHistoryColdRowOrder.CANONICAL_KEY) rows.map { mutation ->
            val key = withImage(mutation) { row -> when (table) {
                RuntimeHistoryTableV2.AGGREGATE -> row.text("kind") + '\u0000' + row.text("id")
                RuntimeHistoryTableV2.CLAIM -> row.text("namespace") + '\u0000' + row.text("key")
                else -> mutation.token
            } }
            key to mutation
        }.sortedBy { it.first }.map { it.second } else rows
        for (mutation in ordered) use(mutation)
        return
    }
    consumeBeforeRows(table, sequence, indexed ?: store.openBeforeRows(table, sequence, order), use)
}

internal suspend fun RuntimeBusinessHistoryJoin.consumeBeforeRows(
    table: RuntimeHistoryTableV2,
    sequence: Long,
    cursor: RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>,
    use: suspend (RuntimeBusinessHistoryJoin.Mutation) -> Unit,
) {
    var failure: Throwable? = null
    try {
        while (true) {
            currentCoroutineContext().ensureActive()
            val mutation = cursor.next() ?: break
            historyShapeV2(mutation.seen && mutation.table == table && mutation.descriptor.sequence < sequence &&
                mutation.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
            use(mutation)
        }
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally { cleanupAfter(failure) { cursor.close() } }
}

internal fun RuntimeBusinessHistoryJoin.before(
    table: RuntimeHistoryTableV2,
    token: String,
    sequence: Long,
): RuntimeBusinessHistoryJoin.Mutation? {
    historyShapeV2(enabled && lineageClosed)
    val latest = histories[token]?.lastOrNull { it.descriptor.sequence < sequence } ?: return null
    historyShapeV2(latest.table == table && latest.seen)
    return latest.takeIf { it.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag }
}

internal fun RuntimeBusinessHistoryJoin.beforeRows(
    table: RuntimeHistoryTableV2,
    sequence: Long,
): List<RuntimeBusinessHistoryJoin.Mutation> = histories.values.mapNotNull { values ->
    values.lastOrNull { it.table == table && it.descriptor.sequence < sequence }
        ?.takeIf { it.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag }
}.sortedBy { checkNotNull(it.descriptor.afterRowId) }

internal suspend fun RuntimeBusinessHistoryJoin.branchBefore(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
): BranchRow {
    val store = coldStore
    if (store != null) return withBefore(RuntimeHistoryTableV2.BRANCH,
        runtimeHistoryKeyToken(RuntimeHistoryTableV2.BRANCH, scope.storageKey()), capture.header.sequence) { prior ->
        if (prior != null) withImage(prior) { it.branch() } else store.withSeedBranch { it.branch() }
    }
    val prior = captures.values.lastOrNull { it.header.sequence < capture.header.sequence }
    return if (prior != null) withImage(prior.one(RuntimeHistoryTableV2.BRANCH)) { it.branch() }
    else withRow(checkNotNull(seedBranch)) { it.branch() }
}

internal suspend fun RuntimeBusinessHistoryJoin.storedAggregate(
    mutation: RuntimeBusinessHistoryJoin.Mutation,
): StoredAggregate {
    return withImage(mutation) { row ->
        if (coldStore != null) {
            val bytes = row.encodedByteCount() * 4L
            val next = historyAddV2(coldOwnedAggregateBytes, bytes, RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES)
            charge(bytes)
            coldOwnedAggregateBytes = next
        }
        decodeStoredAggregate(row)
    }.also {
        if (coldStore != null) coldOwnedAggregates += it
    }
}

internal fun decodeStoredAggregate(row: RuntimeHistoryRowViewV2): StoredAggregate {
    val aggregate = row.aggregate()
    return try { StoredAggregate(AggregateKey(aggregate.kind, DomainId(aggregate.id)), Revision(aggregate.revision), aggregate.schema,
        StoredBytes(aggregate.payload), PayloadDigest(aggregate.payloadHash)) } finally { aggregate.payload.fill(0) }
}

internal suspend fun <T> RuntimeBusinessHistoryJoin.withAggregate(
    row: RuntimeHistoryRowViewV2,
    use: suspend (StoredAggregate) -> T,
): T {
    val bytes = if (coldStore == null) 0L else row.encodedByteCount() * 4L
    coldStore?.reserveOwnedBytes(bytes)
    return try {
        val aggregate = decodeStoredAggregate(row)
        try { use(aggregate) } finally { if (coldStore != null) aggregate.payload.bytes().fill(0) }
    } finally { coldStore?.releaseOwnedBytes(bytes) }
}

internal suspend fun RuntimeBusinessHistoryJoin.finish(expectedCommands: Long, expectedMutations: Long) {
    val verifiedCommands = historyAddV2(joinedCommands, unqualifiedFiniteApprovalCommands, Long.MAX_VALUE)
    val store = coldStore
    if (store != null) {
        historyShapeV2(enabled && lineageClosed && active == null && heldColdOriginal == null && currentFood == null && context == null &&
            !historyComplete && coldObservationTarget == null && verifiedCommands == expectedCommands && commandEvents == expectedCommands &&
            commandMutations == expectedMutations && captures.isEmpty() && byOperation.isEmpty() && originals.isEmpty() &&
            coldOriginalLoans.isEmpty() && coldOwnedCommandVersions == null && coldLastRetiredSequence == coldLastCaptureSequence)
        // All counted main joins must have actually retired above. Pending native
        // preparation without a SQL event remains the scanner's unresolved-outcome
        // hold; every other native source must match its exact joined command.
        val expectedSources = businessPublicationSources.values.count { source ->
            !isUnobservedPendingBusinessPublication(source)
        }.toLong()
        historyShapeV2(coldJoinedBusinessPublicationSources == expectedSources)
        store.requireBusinessClosure(expectedCommands, expectedMutations)
        historyComplete = true
        return
    }
    historyShapeV2(enabled && lineageClosed && active == null && currentFood == null && verifiedCommands == expectedCommands && commandEvents == expectedCommands &&
        commandMutations == expectedMutations && originals.size.toLong() == expectedCommands && captures.values.all { it.integrityVerified() })
    if (session.hasBusinessPublicationObservationTraversal) {
        for (source in businessPublicationSources.values) {
            // A native pending capsule without its actual SQL event is not an
            // original source. Keep the scanner's unresolved native-outcome hold;
            // every settled source and every observed pending source is compulsory.
            if (isUnobservedPendingBusinessPublication(source)) continue
            val captured = captures[source.child.historySequence] ?: runtimeHistoryMalformed()
            historyShapeV2(businessPublicationSourceBefore(captured) === source)
        }
    }
    historyComplete = true
}

internal fun RuntimeBusinessHistoryJoin.isUnobservedPendingBusinessPublication(
    source: NativeCompanyBusinessPublicationHistorySource,
): Boolean =
    !source.hasActualOriginalEvent && session.original.record.pending?.businessPublications?.let {
        it.child == source.child && it.frameId == source.frameId &&
            it.observationDigest == source.observationDigest
    } == true

/** Project only a successful main join while its genuine original is still active.
 * Borrowed earlier-original rejoins never contribute another EVENT. This emits inert
 * locator DATA; the scanner independently closes every immutable lineage/current row
 * and the complete census before the candidate can be parked and delivered. */
internal suspend fun RuntimeBusinessHistoryJoin.projectRetailCustomerReceiptEvents(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedOriginalV2,
) {
    val builder = receiptMembershipBuilder
    val crosswalk = receiptCheckpointCrosswalk
    if (builder == null && crosswalk == null) return
    val classifier = checkNotNull(producer.retailCustomerReceiptEventClassifier)
    builder?.requireClassifier(classifier)
    crosswalk?.requireClassifier(classifier)
    val command = checkNotNull(active)
    requireActive(command)
    historyShapeV2(command.capture === captured && command.original === original && captured.joined)
    for (mutation in captured.mutations) {
        currentCoroutineContext().ensureActive()
        if (mutation.table != RuntimeHistoryTableV2.AGGREGATE ||
            mutation.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) continue
        // The sealed lineage already checked the exact native AFTER image.
        // Only those rows classified there as receipt events need this projection.
        if (coldStore != null && !mutation.coldReceiptEvent) continue
        withImage(mutation) { image ->
            if (image.text("kind") != RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND) {
                historyShapeV2(coldStore == null)
                return@withImage
            }
            val version = mutation.descriptor
            historyShapeV2(mutation.seen && version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                version.version == 1L && version.previousSequence == null && version.previousOrdinal == null &&
                version.previousVersion == null && version.beforeRowId == null && version.beforeDigest == null &&
                captured.nativeOriginal == null && captured.employee != null &&
                captured.header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && captured.scope == scope &&
                captured.header.commandEpoch == epoch.value && captured.header.assignmentId == coordinates.assignmentId &&
                captured.producer.command == RuntimeRetailCustomerReceiptMembershipProfile.COMMAND &&
                image.text("scope") == scope.storageKey())
            val evidence = (original as? RetainedOriginalV2.Legacy)?.evidence ?: runtimeHistoryMalformed()
            val bytes = historyAddV2(8_192L, image.encodedByteCount() * 4L, RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES)
            reserveSharedBytes(bytes)
            try {
                val row = decodeStoredAggregate(image)
                try {
                    historyShapeV2(evidence.committed && evidence.nativeOriginalProvenance == null && evidence.scope == scope &&
                        evidence.assignmentId == coordinates.assignmentId && evidence.authorityEpoch == epoch &&
                        evidence.command == captured.producer.command && evidence.operationId == captured.producer.operationId &&
                        evidence.originalActorId == captured.producer.originalActorId && evidence.semanticDigest == captured.producer.semanticDigest &&
                        row.key == AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, DomainId(evidence.operationId.value)) &&
                        row.revision == Revision(1) && row.schema == RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA)
                    val write = evidence.aggregateWrites.singleOrNull { it.key == row.key } ?: runtimeHistoryMalformed()
                    historyShapeV2(write.storageGeneration == row.revision && write.schema == row.schema &&
                        write.payload == row.payload && write.payloadDigest == row.digest)
                    val saleId = classifier.saleId(scope, row, evidence)
                    val locator = RuntimeRetailCustomerReceiptEventLocator(row.key, row.revision, row.schema, row.digest)
                    builder?.append(saleId, locator)
                    crosswalk?.observeAuditedReceipt(saleId, locator)
                } finally { row.payload.bytes().fill(0) }
            } finally { releaseSharedBytes(bytes) }
        }
    }
}

/** The projection's existence is not admission. Call only after the complete
 * producer/native closure; the scanner adds its independent immutable EVENT census. */
internal fun RuntimeBusinessHistoryJoin.requireRetailCustomerReceiptMembershipClosed(
    classifier: RuntimeRetailCustomerReceiptEventClassifier,
    builder: RuntimeRetailCustomerReceiptMembershipBuilder,
) {
    historyShapeV2(enabled && historyComplete && lineageClosed && active == null && currentFood == null && context == null &&
        producer.retailCustomerReceiptEventClassifier === classifier && receiptMembershipBuilder === builder)
    builder.requireClassifier(classifier)
}

/** Closes the audited receipt checkpoint crosswalk alongside the full business join. */
internal fun RuntimeBusinessHistoryJoin.requireRetailCustomerReceiptCrosswalkClosed(
    classifier: RuntimeRetailCustomerReceiptEventClassifier,
    crosswalk: RuntimeRetailCustomerReceiptCheckpointCrosswalk,
) {
    historyShapeV2(enabled && historyComplete && lineageClosed && active == null && currentFood == null && context == null &&
        producer.retailCustomerReceiptEventClassifier === classifier && receiptCheckpointCrosswalk === crosswalk)
    crosswalk.requireClassifier(classifier)
}

internal fun RuntimeBusinessHistoryJoin.detachColdLoan(loan: RuntimeHistoryColdOriginalLoan) {
    val captured = loan.capture; val operationId = captured.producer.operationId
    if (coldOriginalLoans[operationId] === loan) coldOriginalLoans.remove(operationId)
    if (captures[captured.header.sequence] === captured) captures.remove(captured.header.sequence)
    if (byOperation[operationId] === captured) byOperation.remove(operationId)
    if (originals[operationId] === loan.original) originals.remove(operationId)
}

internal suspend fun RuntimeBusinessHistoryJoin.closeColdOriginalLoans(): Unit = withContext(NonCancellable) {
    var failure: Throwable? = null
    while (coldOriginalLoans.isNotEmpty()) {
        val loan = coldOriginalLoans.entries.first().value
        detachColdLoan(loan)
        // The genuine earlier owner alone clears its captured proof/original.
        // Always try every independent loan even if one close fails.
        try { loan.close() } catch (caught: Throwable) {
            if (failure == null) failure = caught else if (failure !== caught) checkNotNull(failure).addSuppressed(caught)
        }
    }
    failure?.let { enabled = false; throw it }
    Unit
}

internal suspend fun cleanupAfter(primary: Throwable?, cleanup: suspend () -> Unit) = withContext(NonCancellable) {
    try { cleanup() } catch (failure: Throwable) {
        if (primary == null) throw failure
        if (primary !== failure) primary.addSuppressed(failure)
    }
}

internal fun RuntimeBusinessHistoryJoin.clearOwnedColdAggregates() {
    for (aggregate in coldOwnedAggregates) aggregate.payload.bytes().fill(0)
    coldOwnedAggregates.clear()
    val released = coldOwnedAggregateBytes
    historyShapeV2(released <= retainedBytes)
    retainedBytes -= released
    coldOwnedAggregateBytes = 0
    releaseSharedBytes(released)
}

internal fun RuntimeBusinessHistoryJoin.clearOwnedColdValues() {
    if (coldStore == null) return
    clearOwnedColdAggregates()
    for (captured in captures.values) if (coldOriginalLoans[captured.producer.operationId]?.capture !== captured) {
        captured.nativeOriginal?.canonicalRequirement?.bytes()?.fill(0)
        captured.nativeOriginal?.certificate?.bytes()?.fill(0)
    }
    for ((operationId, original) in originals) if (coldOriginalLoans[operationId]?.original !== original) when (original) {
        is RetainedOriginalV2.Legacy -> runtimeHistoryClearLegacyOriginal(original.evidence)
        is RetainedOriginalV2.Streamed -> {
            original.evidence.normalized.bytes().fill(0); original.evidence.result.bytes().fill(0)
        }
    }
}

internal fun RuntimeBusinessHistoryJoin.releaseColdOwnedCommand() {
    val versions = coldOwnedCommandVersions ?: return
    checkNotNull(coldStore).releaseOwnedCommand(versions)
    coldOwnedCommandVersions = null
}

internal fun RuntimeBusinessHistoryJoin.charge(bytes: Long) {
    val next = historyAddV2(retainedBytes, bytes, RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES)
    reserveSharedBytes(bytes)
    retainedBytes = next
}

internal fun RuntimeBusinessHistoryJoin.reserveSharedBytes(bytes: Long) {
    if (coldStore != null) coldStore.reserveOwnedBytes(bytes) else guardedMemory?.reserve(bytes)
}

internal fun RuntimeBusinessHistoryJoin.releaseSharedBytes(bytes: Long) {
    if (coldStore != null) coldStore.releaseOwnedBytes(bytes) else guardedMemory?.release(bytes)
}

internal suspend fun <T> RuntimeBusinessHistoryJoin.withImage(
    value: RuntimeBusinessHistoryJoin.Mutation,
    body: suspend (RuntimeHistoryRowViewV2) -> T,
): T {
    val store = coldStore
    if (store == null || value.image != null) return withRow(checkNotNull(value.image), body)
    historyShapeV2(value.seen && value.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
    return store.withVersionImage(value.coldImagePosition) { row ->
        requireMutationImage(value, row)
        body(row)
    }
}

internal suspend fun <T> RuntimeBusinessHistoryJoin.withRow(
    bytes: ByteArray,
    body: suspend (RuntimeHistoryRowViewV2) -> T,
): T {
    val reserved = if (coldStore == null && guardedMemory == null) 0L else bytes.size.toLong() * 4L
    reserveSharedBytes(reserved)
    return try {
        val row = RuntimeHistoryRowViewV2.fromEncoded(bytes)
        try { body(row) } finally { row.clear() }
    } finally { releaseSharedBytes(reserved) }
}

private fun requireMutationImage(value: RuntimeBusinessHistoryJoin.Mutation, row: RuntimeHistoryRowViewV2) {
    val key = row.key()
    try {
        historyShapeV2(row.table == value.table && key.contentEquals(value.descriptor.key) &&
            row.rowId == value.descriptor.afterRowId && row.digest().value == value.descriptor.afterDigest)
    } finally { key.fill(0) }
}

private val COLD_NATIVE_ORIGINAL_TABLE_COUNTS = mapOf(
    RuntimeHistoryTableV2.OPERATION to 1, RuntimeHistoryTableV2.JOURNAL to 1,
    RuntimeHistoryTableV2.AUDIT to 1, RuntimeHistoryTableV2.OUTBOX to 1,
    RuntimeHistoryTableV2.BRANCH to 1, RuntimeHistoryTableV2.AGGREGATE to 2,
)

/** A historical rejoin can be requested only by this actual active cold owner. */
internal suspend fun RuntimeBusinessHistoryJoin.requireColdRejoinRequest(capture: RuntimeBusinessHistoryJoin.CommandCapture) {
    val command = active ?: runtimeHistoryMalformed()
    requireActive(command)
    historyShapeV2(coldStore != null && command.capture === capture &&
        captures[capture.header.sequence] === capture && byOperation[capture.producer.operationId] === capture &&
        coldOwnedCommandVersions == capture.mutations.size && coldOriginalLoans[capture.producer.operationId] == null)
}

/** Only this same-session, fully closed current FOOD computation may borrow through
 * its actual native parent. */
internal suspend fun RuntimeBusinessHistoryJoin.requireColdCurrentFoodRejoin(
    rejoin: RuntimeHistoryColdOriginalRejoin,
    readSession: SelfOwnedNativeHistoryReadSession,
): NativeHistoryRecordedHeadV2 {
    val actual = currentCoroutineContext(); actual.ensureActive()
    historyShapeV2(enabled && historyComplete && lineageClosed && coldCurrentFoodScope != null && actual == context &&
        rejoin === coldOriginalRejoin && readSession === session && coldStore?.session === session &&
        active == null && heldColdOriginal == null && coldOwnedCommandVersions == null && coldObservationTarget == null &&
        captures.size == coldOriginalLoans.size && byOperation.size == coldOriginalLoans.size &&
        originals.size == coldOriginalLoans.size && coldOriginalLoans.values.all { loan ->
            captures[loan.capture.header.sequence] === loan.capture &&
                byOperation[loan.capture.producer.operationId] === loan.capture &&
                originals[loan.capture.producer.operationId] === loan.original
        })
    if (session.original.record.pending != null) runtimeHistoryUnavailable()
    return session.original.record.parent ?: runtimeHistoryMalformed()
}

/** Read-only DATA in a genuinely earlier replay, never a joined command or source. */
internal fun RuntimeBusinessHistoryJoin.observeEarlierColdNativeOriginal(
    target: RuntimeHistoryColdReplayTarget,
    header: RuntimeHistoryEventHeaderV2,
    evidence: RuntimeNativeOriginalImportEvidenceV1,
    intent: NativeHistoryOriginalIntentV2,
    dependencies: ByteArray,
    mutations: List<RuntimeHistoryRowVersionRowV2>,
): Boolean {
    if (!enabled || coldStore == null || !session.hasChronologicalAccountImageTraversal ||
        evidence.producer.command !in supportedCommands ||
        header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY ||
        mutations.size != RuntimeNativeOriginalImportEvidenceV1.CAPTURED_CHANGES) return false
    val domain = RuntimeBusinessHistoryJoin.supportedColdNativeOriginalDomain(evidence) ?: return false
    if (mutations.groupingBy { RuntimeHistoryTableV2.fromTag(it.tableTag) }.eachCount() != COLD_NATIVE_ORIGINAL_TABLE_COUNTS) return false
    historyShapeV2(active == null && heldColdOriginal == null && currentFood == null && !historyComplete &&
        captures.isEmpty() && originals.isEmpty() && coldOriginalLoans.isEmpty() && coldOwnedCommandVersions == null &&
        (coldObservationTarget == null || coldObservationTarget === target) &&
        header.sequence > coldLastObservedNativeSequence && header.sequence < target.header.sequence &&
        header.commandSequence > coldLastObservedNativeCommandSequence && header.commandSequence < target.header.commandSequence &&
        header.scope == target.header.scope && header.assignmentId == target.header.assignmentId &&
        header.commandEpoch == target.header.commandEpoch && header.installationGenesisDigest == target.header.installationGenesisDigest)
    evidence.validate()
    val producer = evidence.producer; val writer = evidence.provenance.currentWriter
    val binding = session.original.nativeOriginalBinding.copyWireBytes()
    try { historyShapeV2(evidence.scope == scope && writer.installationId == coordinates.installationId &&
        writer.masterDeviceId == coordinates.deviceId && writer.assignmentId == coordinates.assignmentId && writer.epoch == epoch &&
        writer.runtimeProfile == SelfOwnedNativeHistoryWireV2.PROFILE && writer.runtimeBindingCommitment == sha256(binding) &&
        header.commandEpoch == epoch.value && header.assignmentId == writer.assignmentId &&
        evidence.provenance.runtimeParent.sequence.value == header.parentSequence &&
        evidence.provenance.runtimeParent.frameHash == header.parentDigest &&
        evidence.capturedChanges == header.changeCount && intent.purposeTag == header.purpose.tag &&
        intent.originalRequestId.value == producer.operationId.value && intent.originalOperationId?.value == producer.operationId.value &&
        intent.originalActorId == producer.originalActorId && intent.originalRequestDigest == producer.semanticDigest)
    } finally { binding.fill(0) }
    val resources = intent.resources
    historyShapeV2(resources.isNotEmpty() && resources.all {
        it.selectorTag == 3 && it.preserveHold && it.originalEvidenceDigest == producer.semanticDigest
    } && resources.map { it.kind to it.resourceId }.toSet().size == resources.size)
    val aggregateTokens = setOf(
        runtimeHistoryAggregateToken(scope, AggregateKey(domain.originalKind, DomainId(producer.operationId.value))),
        runtimeHistoryAggregateToken(scope, AggregateKey(domain.applicationKind, DomainId(producer.operationId.value))))
    val observedTokens = mutableSetOf<String>(); val observedAggregateTokens = mutableSetOf<String>()
    for ((ordinal, value) in mutations.withIndex()) {
        val table = RuntimeHistoryTableV2.fromTag(value.tableTag)
        val token = runtimeHistoryToken(table, value.key)
        historyShapeV2(value.sequence == header.sequence && value.ordinal == ordinal && observedTokens.add(token))
        if (table == RuntimeHistoryTableV2.BRANCH) historyShapeV2(
            value.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag && value.version > 1L &&
                value.beforeRowId != null && value.beforeDigest != null && value.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag)
        else historyShapeV2(value.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && value.version == 1L &&
            value.beforeRowId == null && value.beforeDigest == null &&
            value.afterKind == (if (table.immutable) RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag else RuntimeHistoryAfterKindV2.IMAGE.tag))
        if (table == RuntimeHistoryTableV2.AGGREGATE) historyShapeV2(observedAggregateTokens.add(token))
    }
    historyShapeV2(observedAggregateTokens == aggregateTokens)
    var nativeMarker = false
    val observations = runtimeHistoryFields(dependencies)
    try { for (encoded in observations) {
        val values = runtimeHistoryFields(encoded)
        try {
            val text = values.map { historyUtf8V2(it) }
            when (text.firstOrNull()) {
                "aggregate" -> {
                    historyShapeV2(text.size == 6); AggregateKey(text[1], DomainId(text[2]))
                    if (text[3] == "absent") historyShapeV2(text[4].isEmpty() && text[5].isEmpty())
                    else {
                        val revision = text[3].toLongOrNull() ?: runtimeHistoryMalformed()
                        historyShapeV2(revision > 0L && revision.toString() == text[3])
                        requireProtocolName(text[4]); PayloadDigest(text[5])
                    }
                }
                "claim" -> { historyShapeV2(text.size == 4); ClaimKey(text[1], text[2]); if (text[3] != "absent") DomainId(text[3]) }
                "native-original" -> {
                    val p = evidence.provenance
                    historyShapeV2(!nativeMarker && text == listOf("native-original", p.currentWriter.invocationId.value,
                        p.nativeOriginal.clientSource.allocationId.value, p.nativeOriginal.certificateDigest.value,
                        p.nativeOriginal.originalBodyDigest.value))
                    nativeMarker = true
                }
                else -> runtimeHistoryMalformed()
            }
        } catch (_: IllegalArgumentException) { runtimeHistoryMalformed() }
        finally { values.forEach { it.fill(0) } }
    } } finally { observations.forEach { it.fill(0) } }
    historyShapeV2(nativeMarker)
    coldObservationTarget = target
    coldLastObservedNativeSequence = header.sequence
    coldLastObservedNativeCommandSequence = header.commandSequence
    return true
}

internal val RETAINED_RETAIL_LITERAL_ORIGINALS: Set<CommandKey> = setOf(
    CommandKey("local.configuration.write", 1), CommandKey("local.configuration.batch.write", 1),
    CommandKey("local.branch.activity.activate-initial", 1), CommandKey("local.food.configuration", 1),
    CommandKey("local.food.floor-configuration", 1), CommandKey("local.return-rights.activate", 1),
    CommandKey("sales.cash.control", 1), CommandKey("sales.order.write", 1), CommandKey("sales.food.write", 1),
    CommandKey("sales.food.table.assignment", 1), CommandKey("sales.food.payment", 1),
    CommandKey("sales.food.financial", 1), CommandKey("sales.food.refund", 1), CommandKey("sales.return.case.write", 1),
    RuntimeRetailCustomerReceiptMembershipProfile.COMMAND,
    NativeOriginalDomain.RETAIL_PAYMENT_V3.command, NativeOriginalDomain.RETAIL_REFUND_V3.command,
)

internal val RETAINED_RETAIL_STREAMED_ORIGINALS: Set<CommandKey> = setOf(
    StockStreamingCommandsV2.STOCK, StockStreamingCommandsV2.FOOD, StockStreamingCommandsV2.COLLECTION,
    StockStreamingCommandsV2.RETURN, StockStreamingCommandsV2.PRODUCTION,
    StockStreamingCommandsV2.FLOOR_TABLE_OPS, StockStreamingCommandsV2.SUPPLIER_RETURN,
)

private const val COLD_NATIVE_PROVENANCE_BYTES: Long = 32L * 1024

internal fun RuntimeBusinessHistoryJoin.copyNativeOriginalForCold(
    nativeOriginal: RuntimeNativeOriginalImportEvidenceV1,
): RuntimeNativeOriginalImportEvidenceV1 {
    charge(COLD_NATIVE_PROVENANCE_BYTES + nativeOriginal.canonicalRequirement.size.toLong() +
        nativeOriginal.certificate.size)
    var requirement: StoredBytes? = null; var certificate: StoredBytes? = null
    var copy: RuntimeNativeOriginalImportEvidenceV1? = null
    try {
        requirement = StoredBytes(nativeOriginal.canonicalRequirement.bytes())
        certificate = StoredBytes(nativeOriginal.certificate.bytes())
        return RuntimeNativeOriginalImportEvidenceV1(nativeOriginal.scope, nativeOriginal.producer,
            checkNotNull(requirement), checkNotNull(certificate), nativeOriginal.provenance,
            nativeOriginal.nativeRecordDigest, nativeOriginal.capturedChanges).also { copy = it }
    } finally {
        if (copy == null) { requirement?.bytes()?.fill(0); certificate?.bytes()?.fill(0) }
    }
}

internal fun RuntimeBusinessHistoryJoin.copyCapturedMutations(
    header: RuntimeHistoryEventHeaderV2,
    mutations: List<RuntimeHistoryRowVersionRowV2>,
    target: MutableList<RuntimeBusinessHistoryJoin.Mutation>,
) {
    for ((ordinal, value) in mutations.withIndex()) {
        historyShapeV2(value.sequence == header.sequence && value.ordinal == ordinal)
        val workBytes = if (coldStore == null) 0L else 8_192L + value.key.size.toLong() * 4L
        coldStore?.reserveOwnedBytes(workBytes)
        try {
            val descriptor = value.copy(key = value.key.copyOf())
            try {
                val wire = RuntimeHistoryCodecV2.encodeMutation(descriptor)
                try {
                    charge(wire.size.toLong() + descriptor.key.size.toLong() * (if (coldStore == null) 1L else 5L) +
                        if (coldStore == null) 0L else 256L)
                    target += RuntimeBusinessHistoryJoin.Mutation(descriptor, wire)
                } catch (caught: Throwable) { wire.fill(0); throw caught }
            } catch (caught: Throwable) { descriptor.key.fill(0); throw caught }
        } finally { coldStore?.releaseOwnedBytes(workBytes) }
    }
    historyShapeV2(target.map { it.token }.distinct().size == target.size)
}

internal fun RuntimeBusinessHistoryJoin.recordColdCaptureCounters(
    header: RuntimeHistoryEventHeaderV2,
    mutationCount: Int,
    employeeHistory: RuntimeEmployeeCommandHistoryAuthorization?,
    nativeOriginal: RuntimeNativeOriginalImportEvidenceV1?,
    rejection: RuntimeCapturedRejection?,
) {
    coldCommandEvents = historyAddV2(coldCommandEvents, 1L, Long.MAX_VALUE)
    coldCommandMutations = historyAddV2(coldCommandMutations, mutationCount.toLong(), Long.MAX_VALUE)
    if (employeeHistory != null) {
        coldEmployeeCommandEvents = historyAddV2(coldEmployeeCommandEvents, 1L, Long.MAX_VALUE)
        coldEmployeeCommandMutations = historyAddV2(coldEmployeeCommandMutations, mutationCount.toLong(), Long.MAX_VALUE)
    }
    if (nativeOriginal != null && nativeOriginal.producer.originalActorId != coordinates.firstActorId) {
        coldEmployeeNativeOriginalEvents = historyAddV2(coldEmployeeNativeOriginalEvents, 1L, Long.MAX_VALUE)
        coldEmployeeNativeOriginalMutations = historyAddV2(coldEmployeeNativeOriginalMutations, mutationCount.toLong(), Long.MAX_VALUE)
    }
    if (rejection?.family == RuntimeHistoryRejectionFamily.FOOD_PAYMENT) {
        coldFoodPaymentRejectionEvents = historyAddV2(coldFoodPaymentRejectionEvents, 1L, Long.MAX_VALUE)
        coldFoodPaymentRejectionMutations = historyAddV2(coldFoodPaymentRejectionMutations, mutationCount.toLong(), Long.MAX_VALUE)
        if (rejection.hasEmployeeProof) {
            coldEmployeeFoodPaymentRejectionEvents = historyAddV2(coldEmployeeFoodPaymentRejectionEvents, 1L, Long.MAX_VALUE)
            coldEmployeeFoodPaymentRejectionMutations = historyAddV2(coldEmployeeFoodPaymentRejectionMutations, mutationCount.toLong(), Long.MAX_VALUE)
        }
    }
    coldLastCaptureSequence = header.sequence
}

/** An auth-only ordinary prefix observation cannot hide security or protocol-row mutations. */
internal fun RuntimeBusinessHistoryJoin.hasUnprotectedColdOrdinaryMutations(
    header: RuntimeHistoryEventHeaderV2,
    evidence: RuntimeCommandAuthorizationEvidenceV1,
    mutations: List<RuntimeHistoryRowVersionRowV2>,
): Boolean =
    enabled && coldStore != null && header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
        evidence.purposeTag == header.purpose.tag && evidence.actionApprovalId == null &&
        evidence.capturedChanges == header.changeCount && mutations.size == header.changeCount && mutations.all {
            RuntimeHistoryTableV2.fromTag(it.tableTag).let { table -> table in RuntimeBusinessHistoryJoin.TABLES && table.protectedTable == null }
        }
