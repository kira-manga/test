package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Called only AFTER the scanner has closed every event/lineage/current-tip, retained
 * command and complete producer/resource comparison. Fixed-kind current FOOD membership
 * and ALL entire FOOD claim namespaces come from those same native lineages, never SQL filters
 * or callback-supplied sources. Each native current row is again compared to its exact
 * immutable original AFTER write, reading each needed original to genuine EOF once. */
internal suspend fun RuntimeBusinessHistoryJoin.joinCurrentFood(): Boolean {
    historyShapeV2(enabled && historyComplete && lineageClosed && active == null && heldColdOriginal == null &&
        currentFood == null && coldCurrentFoodScope == null && context == null)
    if (coldStore != null) return joinColdCurrentFood()
    val sources = mutableListOf<RuntimeHistoricalAggregateSource>()
    val writers = linkedMapOf<AggregateKey, OperationId>()
    val claims = linkedMapOf<ClaimKey, DomainId>()
    val grouped = linkedMapOf<OperationId, MutableList<StoredAggregate>>()
    for (values in histories.values) {
        currentCoroutineContext().ensureActive()
        val mutation = values.last()
        if (mutation.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) continue
        val captured = captures[mutation.descriptor.sequence] ?: runtimeHistoryMalformed()
        historyShapeV2(mutation.seen && captured.integrityVerified() && captured.scope == scope &&
            captured.header.commandEpoch == epoch.value && captured.header.assignmentId == coordinates.assignmentId)
        when (mutation.table) {
            RuntimeHistoryTableV2.AGGREGATE -> {
                val selected = withImage(mutation) { it.text("kind") in RuntimeHistoricalFoodCurrentState.KINDS }
                if (selected) {
                    val row = storedAggregate(mutation)
                    historyCapacityV2(sources.size < RuntimeBusinessHistoryJoin.MAX_VERSIONS)
                    charge(row.payload.size.toLong())
                    val original = originals[captured.producer.operationId] ?: runtimeHistoryMalformed()
                    historyShapeV2(runtimeHistoryProducerIdentity(original) == captured.producer &&
                        writers.put(row.key, captured.producer.operationId) == null)
                    sources += RuntimeHistoricalAggregateSource(row, original)
                    grouped.getOrPut(captured.producer.operationId) { mutableListOf() } += row
                }
            }
            RuntimeHistoryTableV2.CLAIM -> withImage(mutation) { nativeRow ->
                val claim = nativeRow.claim()
                if (claim.namespace in RuntimeHistoricalFoodCurrentState.CLAIM_NAMESPACES) {
                    historyCapacityV2(claims.size < RuntimeBusinessHistoryJoin.MAX_VERSIONS)
                    historyShapeV2(claims.put(ClaimKey(claim.namespace, claim.key), DomainId(claim.ownerId)) == null)
                }
            }
            else -> Unit
        }
    }
    for ((operationId, rows) in grouped) {
        val original = originals[operationId] ?: runtimeHistoryMalformed()
        val remaining = rows.associateBy { it.key }.toMutableMap()
        fun write(value: RetainedAggregateWrite) {
            val row = remaining.remove(value.key) ?: return
            historyShapeV2(row.revision == value.storageGeneration && row.schema == value.schema &&
                row.payload == value.payload && row.digest == value.payloadDigest)
        }
        when (original) {
            is RetainedOriginalV2.Legacy -> original.evidence.aggregateWrites.forEach(::write)
            is RetainedOriginalV2.Streamed -> scanFrames(checkNotNull(byOperation[operationId]), original.evidence.root) { frame ->
                if (frame is RetainedCommandFrameV2.Write) write(frame.value)
            }
        }
        historyShapeV2(remaining.isEmpty())
    }
    val state = RuntimeHistoricalFoodCurrentState(this, scope, sources, writers, claims)
    context = currentCoroutineContext(); currentFood = state
    return try {
        val supported = producer.joinCurrentFood(state)
        requireCurrentFoodState(state)
        if (supported) state.requireClosed()
        supported
    } finally { state.clear(); currentFood = null; context = null }
}

/** Bounded selected current FOOD copies, not a retained branch history. The scope
 * opens before collection, but the typed state exists only after the complete native
 * census and literal original AFTER comparisons. Genuine owners remain pinned until
 * the typed FOOD/stock closure ends, including unsupported, failed and cancelled exits. */
internal suspend fun RuntimeBusinessHistoryJoin.joinColdCurrentFood(): Boolean {
    val store = coldStore ?: runtimeHistoryMalformed()
    historyShapeV2(captures.isEmpty() && byOperation.isEmpty() && originals.isEmpty() && coldOriginalLoans.isEmpty() &&
        coldOwnedCommandVersions == null && coldObservationTarget == null && coldOwnedAggregates.isEmpty() &&
        coldCurrentFoodCopies == 0)
    val retainedBefore = retainedBytes
    var census: ColdCurrentFoodCensus? = null
    var state: RuntimeHistoricalFoodCurrentState? = null
    var failure: Throwable? = null
    context = currentCoroutineContext(); coldCurrentFoodScope = Any()
    return try {
        charge(RuntimeBusinessHistoryJoin.COLD_CURRENT_FOOD_BASE_BYTES)
        val selected = ColdCurrentFoodCensus().also { census = it }
        val before = coldCurrentFoodBeforeSequence()
        store.prepareCurrentFoodJoinHeadroom()
        // Pre-pin distinct indexed current-food writers in ascending chronological sequence
        // order so sequential OWNER_INDEX / Draft->QuotedAdd->Send chains hit already-pinned
        // or idle originals instead of triggering repeated chronological warmup sweeps.
        val prePinSequences = mutableSetOf<Long>()
        for (table in listOf(RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM)) {
            val indexedKeys = if (table == RuntimeHistoryTableV2.AGGREGATE)
                RuntimeHistoricalFoodCurrentState.KINDS else RuntimeHistoricalFoodCurrentState.CLAIM_NAMESPACES
            for (indexKey in indexedKeys) {
                val cursor = if (table == RuntimeHistoryTableV2.AGGREGATE)
                    store.openAggregateKindBefore(indexKey, before)
                else store.openClaimNamespaceBefore(indexKey, before)
                if (cursor == null) {
                    historyShapeV2(indexKey == indexedKeys.first())
                    break
                }
                forEachBeforeRow(table, before, indexed = cursor) { mutation ->
                    if (prePinSequences.size < RuntimeBusinessHistoryJoin.MAX_COMMANDS) prePinSequences += mutation.descriptor.sequence
                }
            }
        }
        for (sequence in prePinSequences.sorted()) {
            pinnedCurrentFoodOriginalAt(sequence)
        }
        suspend fun consumeCurrentFood(table: RuntimeHistoryTableV2, mutation: RuntimeBusinessHistoryJoin.Mutation) {
            val loan = pinnedCurrentFoodOriginalAt(mutation.descriptor.sequence)
            requireCurrentFoodMutation(loan, mutation)
            val original = currentFoodOriginal(loan)
            val operationId = loan.capture.producer.operationId
            if (table == RuntimeHistoryTableV2.AGGREGATE) {
                retainColdCurrentFoodCopy()
                val row = storedAggregate(mutation)
                historyShapeV2(mutation.token == runtimeHistoryAggregateToken(scope, row.key) &&
                    selected.writers.put(row.key, operationId) == null)
                selected.sources += RuntimeHistoricalAggregateSource(row, original)
                historyShapeV2(selected.rowsByWriter.getOrPut(operationId) { linkedMapOf() }.put(row.key, row) == null)
            } else {
                withImage(mutation) { row ->
                    retainColdCurrentFoodCopy(row.encodedByteCount())
                    val claim = row.claim(); val key = ClaimKey(claim.namespace, claim.key); val owner = DomainId(claim.ownerId)
                    historyShapeV2(claim.scope == scope.storageKey() && mutation.token == runtimeHistoryClaimToken(scope, key) &&
                        selected.claims.put(key, owner) == null &&
                        selected.claimsByWriter.getOrPut(operationId) { linkedMapOf() }.put(key, owner) == null)
                }
            }
        }
        for (table in listOf(RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM)) {
            val indexedKeys = if (table == RuntimeHistoryTableV2.AGGREGATE)
                RuntimeHistoricalFoodCurrentState.KINDS else RuntimeHistoricalFoodCurrentState.CLAIM_NAMESPACES
            var usedIndex = indexedKeys.isNotEmpty()
            if (usedIndex) {
                for (indexKey in indexedKeys) {
                    val cursor = if (table == RuntimeHistoryTableV2.AGGREGATE)
                        store.openAggregateKindBefore(indexKey, before)
                    else store.openClaimNamespaceBefore(indexKey, before)
                    if (cursor == null) {
                        historyShapeV2(indexKey == indexedKeys.first())
                        usedIndex = false
                        break
                    }
                    forEachBeforeRow(table, before, indexed = cursor) { mutation ->
                        withImage(mutation) { row ->
                            val actual = if (table == RuntimeHistoryTableV2.AGGREGATE) row.text("kind") else row.text("namespace")
                            historyShapeV2(row.table == table && row.text("scope") == scope.storageKey() && actual == indexKey)
                        }
                        consumeCurrentFood(table, mutation)
                    }
                }
            }
            if (!usedIndex) {
                var count = 0L
                forEachBeforeRow(table, before) { mutation ->
                    val included = withImage(mutation) { row ->
                        historyShapeV2(row.table == table && row.text("scope") == scope.storageKey())
                        if (table == RuntimeHistoryTableV2.AGGREGATE)
                            row.text("kind") in RuntimeHistoricalFoodCurrentState.KINDS
                        else row.text("namespace") in RuntimeHistoricalFoodCurrentState.CLAIM_NAMESPACES
                    }
                    if (included) consumeCurrentFood(table, mutation)
                    count = historyAddV2(count, 1L, Long.MAX_VALUE)
                }
                // Never silently omit a current row at the numeric cursor boundary.
                historyShapeV2(count == store.currentCount(table))
            }
        }
        for ((operationId, loan) in coldOriginalLoans) {
            requireCurrentFoodLoan(loan)
            val original = currentFoodOriginal(loan)
            val rows = selected.rowsByWriter[operationId]
            val claims = selected.claimsByWriter[operationId]
            fun write(value: RetainedAggregateWrite) {
                rows?.remove(value.key)?.let { row ->
                    historyShapeV2(row.revision == value.storageGeneration && row.schema == value.schema &&
                        row.payload == value.payload && row.digest == value.payloadDigest)
                }
            }
            fun claim(value: RetainedClaimChange) {
                claims?.remove(value.key)?.let { owner ->
                    historyShapeV2(value.action == RetainedClaimAction.ACQUIRE && value.ownerId == owner)
                }
            }
            when (original) {
                is RetainedOriginalV2.Streamed -> original.evidence.frames { frame -> when (frame) {
                    is RetainedCommandFrameV2.Write -> write(frame.value)
                    is RetainedCommandFrameV2.Claim -> claim(frame.value)
                    else -> Unit
                } }
                is RetainedOriginalV2.Legacy -> {
                    original.evidence.aggregateWrites.forEach(::write)
                    original.evidence.claimChanges.forEach(::claim)
                }
            }
            historyShapeV2(rows.isNullOrEmpty() && claims.isNullOrEmpty())
        }
        val current = RuntimeHistoricalFoodCurrentState(this, scope, selected.sources, selected.writers, selected.claims)
            .also { state = it; currentFood = it }
        val supported = producer.joinCurrentFood(current)
        requireCurrentFoodState(current)
        if (supported) current.requireClosed()
        supported
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally {
        cleanupAfter(failure) {
            census?.clear()
            closeColdCurrentFood(state, retainedBefore)
        }
    }
}

/** Current documents retain the same genuine last-writer loan. Ordinary FOOD uses
 * streamed writes; existing CASH Start/Apply writers use their complete legacy bundle.
 * The installed FOOD owner still checks every document/chunk and typed relationship.
 * A native raw observation is not a financial document writer, and unrelated legacy
 * commands or FOOD refund writers do not become supported through this selection. */
internal fun currentFoodOriginal(loan: RuntimeHistoryColdOriginalLoan): RetainedOriginalV2 {
    val original = loan.original
    if (loan.capture.nativeOriginal != null) runtimeHistoryUnavailable()
    when (original) {
        is RetainedOriginalV2.Streamed ->
            if (original.evidence.identity.producer.command !in StockStreamingCommandsV2.foodWriters) runtimeHistoryUnavailable()
        is RetainedOriginalV2.Legacy -> if (!original.evidence.committed ||
            original.evidence.nativeOriginalProvenance != null ||
            original.evidence.command != NativeOriginalDomain.FOOD_PAYMENT_V1.command) runtimeHistoryUnavailable()
    }
    return original
}

/** Selected copies and their list/map/typed-decoder metadata share the same envelope
 * as every genuine original owner. Limits fail closed; no selected prefix is published. */
internal fun RuntimeBusinessHistoryJoin.retainColdCurrentFoodCopy(imageBytes: Long = 0L) {
    historyShapeV2(coldStore != null && coldCurrentFoodScope != null && imageBytes >= 0L)
    historyCapacityV2(coldCurrentFoodCopies < RuntimeBusinessHistoryJoin.MAX_VERSIONS)
    charge(historyAddV2(RuntimeBusinessHistoryJoin.COLD_CURRENT_FOOD_COPY_BYTES, imageBytes * 4L,
        RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES))
    coldCurrentFoodCopies++
}

internal suspend fun RuntimeBusinessHistoryJoin.closeColdCurrentFood(
    state: RuntimeHistoricalFoodCurrentState?,
    retainedBefore: Long,
): Unit = withContext(NonCancellable) {
    var failure: Throwable? = null
    fun failed(caught: Throwable) {
        if (failure == null) failure = caught else if (failure !== caught) checkNotNull(failure).addSuppressed(caught)
    }
    try { state?.clear() } catch (caught: Throwable) { failed(caught) }
    currentFood = null; coldCurrentFoodScope = null; context = null
    try { closeColdOriginalLoans() } catch (caught: Throwable) { failed(caught) }
    try { clearOwnedColdValues() } catch (caught: Throwable) { failed(caught) }
    coldCurrentFoodCopies = 0
    try {
        historyShapeV2(retainedBefore <= retainedBytes && coldOwnedCommandVersions == null)
        checkNotNull(coldStore).releaseOwnedBytes(retainedBytes - retainedBefore)
        retainedBytes = retainedBefore
    } catch (caught: Throwable) { failed(caught) }
    failure?.let { enabled = false; throw it }
    Unit
}

/** Reuse the SAME already joined native stock mutations and current indexes, rather than
 * build another stock snapshot. Cold sources retain their genuine original owners while
 * comparing literal AFTER writes; the typed adapter receives only inert current facts.
 * Ranges come from EVERY live native index lineage and close the FOOD/stock relationship. */
internal suspend fun RuntimeBusinessHistoryJoin.currentFoodIssueSources(
    state: RuntimeHistoricalFoodCurrentState,
    portionId: DomainId,
    reservationId: DomainId,
    issueId: DomainId,
): RuntimeHistoricalFoodCurrentIssueSources {
    requireCurrentFoodState(state)
    val reservation = currentFoodStockSource(state, AggregateKey(StockRelationalKindsV2.RESERVATION, reservationId))
    val issueKey = AggregateKey(StockRelationalKindsV2.ISSUE, issueId)
    val issue = currentFoodStockSource(state, issueKey)
    val firstIssue = if (coldStore != null) coldCurrentFoodFirstIssueSource(state, issueKey, issue) else {
        val first = histories[runtimeHistoryAggregateToken(scope, issueKey)]?.firstOrNull() ?: runtimeHistoryMalformed()
        historyShapeV2(first.table == RuntimeHistoryTableV2.AGGREGATE && first.descriptor.version == 1L &&
            first.descriptor.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
            first.descriptor.beforeRowId == null && first.descriptor.beforeDigest == null)
        if (first === histories[runtimeHistoryAggregateToken(scope, issueKey)]?.last()) issue else currentFoodStockSource(state, first)
    }
    val reservationMembers = currentFoodStockMembers(state, StockQueryV2.ReservationMembers(reservationId))
    val issueMembers = currentFoodStockMembers(state, StockQueryV2.IssueValues(issueId))
    val claims = linkedMapOf<ClaimKey, DomainId?>()
    suspend fun claim(namespace: String, id: DomainId) {
        val key = ClaimKey(namespace, id.value)
        if (key !in claims) claims[key] = currentFoodStockClaim(key)
    }
    claim(RuntimeHistoricalFoodCurrentIssueSources.RESERVATION_CLAIM, reservationId)
    claim(RuntimeHistoricalFoodCurrentIssueSources.SOURCE_CLAIM, issueId)
    for ((index, _) in reservationMembers) {
        val member = index as? StockIndexRecordV2.Allocation ?: runtimeHistoryMalformed()
        member.allocationId?.let { claim(RuntimeHistoricalFoodCurrentIssueSources.ALLOCATION_CLAIM, it) }
    }
    for ((index, _) in issueMembers) {
        val member = index as? StockIndexRecordV2.Value ?: runtimeHistoryMalformed()
        claim(RuntimeHistoricalFoodCurrentIssueSources.SOURCE_CLAIM, member.sourceId)
    }
    val sources = listOf(reservation, issue) + reservationMembers.map { it.second } + issueMembers.map { it.second }
    historyCapacityV2(sources.size <= RuntimeBusinessHistoryJoin.MAX_VERSIONS)
    historyShapeV2(sources.map { it.row.key }.distinct().size == sources.size)
    requireCurrentFoodState(state)
    return RuntimeHistoricalFoodCurrentIssueSources(state, scope, portionId, reservationId, issueId, sources, firstIssue, claims)
}

/** The same already joined native reservation/index lineage, including held or released
 * members. This makes no stock read view and does not turn held ingredients into available
 * stock. A missing issue is proved from its actual native key and permanent claim. */
internal suspend fun RuntimeBusinessHistoryJoin.currentFoodReservationSources(
    state: RuntimeHistoricalFoodCurrentState,
    portionId: DomainId,
    reservationId: DomainId,
    unusedIssueId: DomainId,
): RuntimeHistoricalFoodCurrentReservationSources {
    requireCurrentFoodState(state)
    val issueToken = runtimeHistoryAggregateToken(scope, AggregateKey(StockRelationalKindsV2.ISSUE, unusedIssueId))
    val issueAbsent = if (coldStore != null) withBefore(RuntimeHistoryTableV2.AGGREGATE, issueToken,
        coldCurrentFoodBeforeSequence()) { it == null } else {
        val issue = histories[issueToken]?.lastOrNull()
        issue == null || issue.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag
    }
    historyShapeV2(issueAbsent &&
        currentFoodStockClaim(ClaimKey(RuntimeHistoricalFoodCurrentIssueSources.SOURCE_CLAIM, unusedIssueId.value)) == null)
    val reservation = currentFoodStockSource(state, AggregateKey(StockRelationalKindsV2.RESERVATION, reservationId))
    val members = currentFoodStockMembers(state, StockQueryV2.ReservationMembers(reservationId))
    val claims = linkedMapOf<ClaimKey, DomainId?>()
    val reservationClaim = ClaimKey(RuntimeHistoricalFoodCurrentIssueSources.RESERVATION_CLAIM, reservationId.value)
    claims[reservationClaim] = currentFoodStockClaim(reservationClaim)
    for ((index, _) in members) {
        val member = index as? StockIndexRecordV2.Allocation ?: runtimeHistoryMalformed()
        member.allocationId?.let { id ->
            val key = ClaimKey(RuntimeHistoricalFoodCurrentIssueSources.ALLOCATION_CLAIM, id.value)
            historyShapeV2(key !in claims)
            claims[key] = currentFoodStockClaim(key)
        }
    }
    val sources = listOf(reservation) + members.map { it.second }
    historyCapacityV2(sources.size <= RuntimeBusinessHistoryJoin.MAX_VERSIONS)
    historyShapeV2(sources.map { it.row.key }.distinct().size == sources.size)
    requireCurrentFoodState(state)
    return RuntimeHistoricalFoodCurrentReservationSources(state, scope, portionId, reservationId, unusedIssueId, sources, claims)
}

/** Literal attempt identities decoded from every current FOOD money document. These
 * claims are independently selected from the SAME complete native lineages; no current
 * SQL, caller approval Boolean, session restoration or accounting replay participates. */
internal suspend fun RuntimeBusinessHistoryJoin.requireCurrentFoodTenderClaims(
    state: RuntimeHistoricalFoodCurrentState,
    tenders: List<RuntimeHistoricalFoodCurrentTenderIdentity>,
) {
    requireCurrentFoodState(state)
    for (tender in tenders) {
        currentCoroutineContext().ensureActive()
        val role = when (tender.document.kind) {
            RuntimeHistoricalFoodCurrentState.COLLECTION -> "payment"
            RuntimeHistoricalFoodCurrentState.REFUND -> "refund"
            else -> runtimeHistoryMalformed()
        }
        historyShapeV2(currentFoodStockClaim(ClaimKey("sales.unique", "${role}_attempt/${tender.attemptId.value}")) == tender.document.id &&
            currentFoodStockClaim(ClaimKey("sales.unique", "${role}_record/${tender.attemptId.value}")) ==
                (if (tender.recorded) tender.document.id else null))
        if (tender.recorded && tender.cash)
            historyShapeV2(currentFoodStockClaim(ClaimKey("sales.cash.source", tender.attemptId.value)) == tender.originalCashSessionId)
    }
    requireCurrentFoodState(state)
}

internal suspend fun RuntimeBusinessHistoryJoin.currentFoodStockSource(
    state: RuntimeHistoricalFoodCurrentState,
    key: AggregateKey,
): RuntimeHistoricalAggregateSource {
    if (coldStore != null) return withBefore(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, key),
        coldCurrentFoodBeforeSequence()) { mutation ->
        val value = currentFoodStockSource(state, mutation ?: runtimeHistoryMalformed())
        historyShapeV2(value.row.key == key)
        value
    }
    val mutation = histories[runtimeHistoryAggregateToken(scope, key)]?.lastOrNull() ?: runtimeHistoryMalformed()
    val value = currentFoodStockSource(state, mutation)
    historyShapeV2(value.row.key == key)
    return value
}

internal suspend fun RuntimeBusinessHistoryJoin.currentFoodStockSource(
    state: RuntimeHistoricalFoodCurrentState,
    mutation: RuntimeBusinessHistoryJoin.Mutation,
): RuntimeHistoricalAggregateSource {
    requireCurrentFoodState(state)
    if (coldStore != null) {
        val loan = pinnedCurrentFoodOriginalAt(mutation.descriptor.sequence)
        requireCurrentFoodMutation(loan, mutation)
        historyShapeV2(mutation.table == RuntimeHistoryTableV2.AGGREGATE &&
            mutation.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
        val original = loan.original as? RetainedOriginalV2.Streamed ?: runtimeHistoryUnavailable()
        retainColdCurrentFoodCopy()
        val row = storedAggregate(mutation)
        historyShapeV2(row.key.kind in StockRelationalKindsV2.all && mutation.token == runtimeHistoryAggregateToken(scope, row.key))
        var found = false
        original.evidence.frames { frame ->
            val write = (frame as? RetainedCommandFrameV2.Write)?.value
            if (write?.key == row.key) {
                historyShapeV2(!found && row.revision == write.storageGeneration && row.schema == write.schema &&
                    row.payload == write.payload && row.digest == write.payloadDigest)
                found = true
            }
        }
        historyShapeV2(found)
        requireCurrentFoodState(state)
        return RuntimeHistoricalAggregateSource(row, original)
    }
    val captured = captures[mutation.descriptor.sequence] ?: runtimeHistoryMalformed()
    historyShapeV2(mutation.table == RuntimeHistoryTableV2.AGGREGATE && mutation.seen &&
        mutation.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag && captured.integrityVerified() &&
        captured.scope == scope && captured.header.commandEpoch == epoch.value &&
        captured.header.assignmentId == coordinates.assignmentId)
    val row = storedAggregate(mutation)
    historyShapeV2(row.key.kind in StockRelationalKindsV2.all)
    charge(row.payload.size.toLong())
    val original = originals[captured.producer.operationId] ?: runtimeHistoryMalformed()
    historyShapeV2(runtimeHistoryProducerIdentity(original) == captured.producer)
    // requireNativeMutations already matched EVERY original AFTER field to this same
    // native mutation; full producer/resource and current-tip/index joins also completed.
    return RuntimeHistoricalAggregateSource(row, original)
}

internal suspend fun RuntimeBusinessHistoryJoin.coldCurrentFoodFirstIssueSource(
    state: RuntimeHistoricalFoodCurrentState,
    key: AggregateKey,
    current: RuntimeHistoricalAggregateSource,
): RuntimeHistoricalAggregateSource {
    requireCurrentFoodState(state)
    val store = coldStore ?: runtimeHistoryMalformed()
    val token = runtimeHistoryAggregateToken(scope, key)
    val canonicalKey = runtimeHistoryTokenKey(RuntimeHistoryTableV2.AGGREGATE, token)
    var cursor: RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>? = null; var failure: Throwable? = null
    return try {
        val versions = store.openEarlierVersions(RuntimeHistoryTableV2.AGGREGATE, canonicalKey,
            coldCurrentFoodBeforeSequence()).also { cursor = it }
        val first = versions.next() ?: runtimeHistoryMalformed()
        val descriptor = first.descriptor
        historyShapeV2(first.seen && first.table == RuntimeHistoryTableV2.AGGREGATE && first.token == token &&
            descriptor.version == 1L && descriptor.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
            descriptor.previousSequence == null && descriptor.previousOrdinal == null && descriptor.previousVersion == null &&
            descriptor.beforeRowId == null && descriptor.beforeDigest == null &&
            descriptor.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag)
        val loan = pinnedCurrentFoodOriginalAt(descriptor.sequence)
        requireCurrentFoodMutation(loan, first)
        val currentWriter = byOperation[runtimeHistoryProducerIdentity(current.original).operationId] ?: runtimeHistoryMalformed()
        val source = if (descriptor.sequence == currentWriter.header.sequence) {
            historyShapeV2(current.original === loan.original && current.row.revision == Revision(1))
            current
        } else currentFoodStockSource(state, first)
        historyShapeV2(source.row.key == key && source.row.revision == Revision(1))
        requireCurrentFoodState(state)
        source
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally { try { cleanupAfter(failure) { cursor?.close() } } finally { canonicalKey.fill(0) } }
}

internal suspend fun RuntimeBusinessHistoryJoin.currentFoodStockMembers(
    state: RuntimeHistoricalFoodCurrentState,
    query: StockQueryV2,
): List<Pair<StockIndexRecordV2, RuntimeHistoricalAggregateSource>> {
    requireCurrentFoodState(state)
    historyShapeV2(query is StockQueryV2.ReservationMembers || query is StockQueryV2.IssueValues)
    val table = if (query is StockQueryV2.ReservationMembers) RuntimeHistoryTableV2.STOCK_ALLOCATION else RuntimeHistoryTableV2.STOCK_VALUE
    val selected = mutableListOf<StockIndexRecordV2>()
    val store = coldStore
    if (store != null) {
        var count = 0L
        forEachBeforeRow(table, coldCurrentFoodBeforeSequence()) { mutation ->
            val index = withImage(mutation) { row ->
                historyShapeV2(row.text("scope") == scope.storageKey())
                val value = row.runtimeStockIndex()
                if (runtimeStockSelect(query, listOf(value)).isEmpty()) null else {
                    historyCapacityV2(selected.size < RuntimeBusinessHistoryJoin.MAX_VERSIONS)
                    // Retain scalar index/order metadata before the native cursor advances.
                    charge(historyAddV2(RuntimeBusinessHistoryJoin.COLD_CURRENT_FOOD_COPY_BYTES,
                        row.encodedByteCount() * 4L, RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES))
                    value
                }
            }
            if (index != null) {
                val loan = pinnedCurrentFoodOriginalAt(mutation.descriptor.sequence)
                requireCurrentFoodMutation(loan, mutation)
                historyShapeV2(index.identity.producerOperationId == loan.capture.producer.operationId)
                selected += index
            }
            count = historyAddV2(count, 1L, Long.MAX_VALUE)
        }
        historyShapeV2(count == store.currentCount(table))
    } else {
        for (values in histories.values) {
            currentCoroutineContext().ensureActive()
            val mutation = values.last()
            if (mutation.table != table || mutation.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) continue
            val captured = captures[mutation.descriptor.sequence] ?: runtimeHistoryMalformed()
            historyShapeV2(mutation.seen && captured.integrityVerified())
            val index = withImage(mutation) { it.runtimeStockIndex() }
            if (runtimeStockSelect(query, listOf(index)).isNotEmpty()) selected += index
        }
    }
    // SAME fixed SQL ordering/selection as the completed historical stock-range joins;
    // no callback-supplied members, pagination cutoff, amount-only or count-only proof.
    return runtimeStockSelect(query, selected).map { index ->
        val source = currentFoodStockSource(state, index.identity.key)
        historyShapeV2(source.row.revision == index.identity.generation && source.row.digest == index.identity.payloadHash &&
            runtimeHistoryProducerIdentity(source.original).operationId == index.identity.producerOperationId &&
            projection.project(scope, source.row) == index)
        index to source
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.currentFoodStockClaim(key: ClaimKey): DomainId? {
    if (coldStore != null) return withBefore(RuntimeHistoryTableV2.CLAIM, runtimeHistoryClaimToken(scope, key),
        coldCurrentFoodBeforeSequence()) { mutation ->
        if (mutation == null) return@withBefore null
        val loan = pinnedCurrentFoodOriginalAt(mutation.descriptor.sequence)
        requireCurrentFoodMutation(loan, mutation)
        val owner = withImage(mutation) { row ->
            retainColdCurrentFoodCopy(row.encodedByteCount())
            val claim = row.claim()
            historyShapeV2(claim.scope == scope.storageKey() && ClaimKey(claim.namespace, claim.key) == key &&
                mutation.token == runtimeHistoryClaimToken(scope, key))
            DomainId(claim.ownerId)
        }
        var found = false
        fun claim(value: RetainedClaimChange) {
            if (value.key == key) {
                historyShapeV2(!found && value.action == RetainedClaimAction.ACQUIRE && value.ownerId == owner)
                found = true
            }
        }
        when (val original = loan.original) {
            is RetainedOriginalV2.Legacy -> original.evidence.claimChanges.forEach(::claim)
            is RetainedOriginalV2.Streamed -> original.evidence.frames { frame ->
                if (frame is RetainedCommandFrameV2.Claim) claim(frame.value)
            }
        }
        historyShapeV2(found)
        owner
    }
    val mutation = histories[runtimeHistoryClaimToken(scope, key)]?.lastOrNull() ?: return null
    if (mutation.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) return null
    val captured = captures[mutation.descriptor.sequence] ?: runtimeHistoryMalformed()
    historyShapeV2(mutation.table == RuntimeHistoryTableV2.CLAIM && mutation.seen && captured.integrityVerified() && captured.scope == scope &&
        captured.header.commandEpoch == epoch.value && captured.header.assignmentId == coordinates.assignmentId)
    return withImage(mutation) { row ->
        val claim = row.claim()
        historyShapeV2(claim.scope == scope.storageKey() && ClaimKey(claim.namespace, claim.key) == key)
        DomainId(claim.ownerId)
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireCurrentFoodState(state: RuntimeHistoricalFoodCurrentState) {
    val actual = currentCoroutineContext(); actual.ensureActive()
    historyShapeV2(enabled && historyComplete && lineageClosed && active == null && heldColdOriginal == null &&
        actual == context && currentFood === state && (coldStore == null ||
            coldCurrentFoodScope != null && coldOwnedCommandVersions == null && coldStore.session === session))
}

internal suspend fun RuntimeBusinessHistoryJoin.coldCurrentFoodBeforeSequence(): Long {
    val head = requireColdCurrentFoodRejoin(checkNotNull(coldOriginalRejoin), session)
    // This is only an exclusive DATA cursor bound for the actual current parent.
    // Overflow cannot become a truncated current census or a fabricated command.
    historyCapacityV2(head.historySequence < Long.MAX_VALUE)
    return head.historySequence + 1L
}

internal suspend fun RuntimeBusinessHistoryJoin.pinnedCurrentFoodOriginalAt(sequence: Long): RuntimeHistoryColdOriginalLoan {
    requireColdCurrentFoodRejoin(checkNotNull(coldOriginalRejoin), session)
    captures[sequence]?.let { captured ->
        val loan = coldOriginalLoans[captured.producer.operationId] ?: runtimeHistoryMalformed()
        historyShapeV2(loan.capture === captured)
        requireCurrentFoodLoan(loan)
        return loan
    }
    historyCapacityV2(captures.size < RuntimeBusinessHistoryJoin.MAX_COMMANDS)
    charge(256L)
    val loan = checkNotNull(coldOriginalRejoin).byCurrentFoodSequence(this, sequence) ?: runtimeHistoryMalformed()
    var retained = false; var failure: Throwable? = null
    return try {
        requireCurrentFoodLoan(loan)
        val captured = loan.capture; val operationId = captured.producer.operationId
        historyShapeV2(captured.header.sequence == sequence && sequence !in captures && operationId !in byOperation &&
            operationId !in originals && operationId !in coldOriginalLoans)
        coldOriginalLoans[operationId] = loan
        captures[sequence] = captured; byOperation[operationId] = captured; originals[operationId] = loan.original
        retained = true
        loan
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally { if (!retained) { detachColdLoan(loan); cleanupAfter(failure) { loan.close() } } }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireCurrentFoodLoan(loan: RuntimeHistoryColdOriginalLoan) {
    val head = requireColdCurrentFoodRejoin(checkNotNull(coldOriginalRejoin), session)
    val captured = loan.capture; val header = captured.header
    historyShapeV2(loan.session === session && captured.joined && runtimeHistoryProducerIdentity(loan.original) == captured.producer &&
        captured.scope == scope && header.scope == scope.storageKey() && header.assignmentId == coordinates.assignmentId &&
        header.commandEpoch == epoch.value && header.commandEpoch == head.commandEpoch &&
        header.installationGenesisDigest == head.installationGenesisDigest && header.sequence > 1L &&
        header.sequence <= head.historySequence && header.commandSequence <= head.commandSequence &&
        header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && captured.employee?.actionApprovalId == null &&
        captured.approvalHistory == null)
    if (header.sequence == head.historySequence) historyShapeV2(
        NativeHistoryRecordedHeadV2(header.sequence, captured.eventDigest, header.installationGenesisDigest,
            header.commandEpoch, header.commandSequence, header.commandDigest,
            header.roleCommitment, header.recoveryCommitment) == head)
    captured.employeeHistory?.requireCaptured(session, header, captured.eventDigest, checkNotNull(captured.employee))
    when (val original = loan.original) {
        is RetainedOriginalV2.Legacy -> historyShapeV2(original.evidence.scope == scope &&
            original.evidence.assignmentId == coordinates.assignmentId && original.evidence.authorityEpoch == epoch &&
            original.evidence.sequence.value == header.commandSequence)
        is RetainedOriginalV2.Streamed -> historyShapeV2(original.evidence.identity.scope == scope &&
            original.evidence.identity.assignmentId == coordinates.assignmentId && original.evidence.identity.authorityEpoch == epoch &&
            original.evidence.identity.sequence.value == header.commandSequence)
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireCurrentFoodMutation(
    loan: RuntimeHistoryColdOriginalLoan,
    mutation: RuntimeBusinessHistoryJoin.Mutation,
) {
    requireCurrentFoodLoan(loan)
    val captured = loan.capture
    val expected = captured.mutations.getOrNull(mutation.descriptor.ordinal) ?: runtimeHistoryMalformed()
    historyShapeV2(captures[captured.header.sequence] === captured &&
        coldOriginalLoans[captured.producer.operationId] === loan && mutation.seen && expected.seen &&
        mutation.descriptor.sequence == captured.header.sequence && mutation.table == expected.table &&
        mutation.wire.contentEquals(expected.wire))
}
