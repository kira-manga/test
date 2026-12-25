package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun RuntimeBusinessHistoryJoin.requireIdentity(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    operation: OperationRow,
    journal: JournalRow,
) {
    val value = captured.producer; val header = captured.header
    val rejection = captured.rejection
    val outcomeMatches = when {
        captured.approvalRejected -> operation.outcome != "committed"
        rejection != null && rejection.family.checksIdentityOutcome ->
            rejection.acceptsOutcome(captured.header, checkNotNull(captured.employee), operation.outcome)
        else -> operation.outcome == "committed"
    }
    historyShapeV2(operation.scope == scope.storageKey() && journal.scope == operation.scope && operation.operationId == value.operationId.value &&
        journal.operationId == operation.operationId && operation.actorId == value.originalActorId.value &&
        operation.authenticationId == captured.authenticationId.value && operation.policyRevision == captured.policyRevision.value &&
        operation.command == value.command.name && operation.commandVersion == value.command.version && operation.digest == value.semanticDigest.value &&
        outcomeMatches && operation.epoch == epoch.value && journal.epoch == operation.epoch &&
        operation.sequence == header.commandSequence && journal.sequence == operation.sequence &&
        journal.assignmentId == coordinates.assignmentId.value && journal.hash == header.commandDigest.value)
}

/** The matched chronological mutation census already supplies these exact
 * bounded keys. Select prior locations together; the replay still joins each
 * descriptor, real BEFORE/AFTER image, projection and literal effect. */
internal suspend fun RuntimeBusinessHistoryJoin.withMutationBeforeKeys(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    use: suspend () -> Unit,
) {
    val store = coldStore ?: return use()
    val limit = minOf(512, SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT)
    val reserved = 256L + minOf(limit, captured.mutations.size) * (RuntimeHistoryProfileV2.MAX_KEY_BYTES + 256L)
    try { store.reserveOwnedBytes(reserved) }
    catch (failure: RuntimeHistoryFormatRejectedV2) {
        if (failure.failure != RuntimeHistoryFormatFailureV2.CAPACITY) throw failure
        return use()
    }
    try {
        val keys = ArrayList<ByteArray>()
        for (mutation in captured.mutations) {
            when (mutation.table) {
                RuntimeHistoryTableV2.BRANCH, RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM,
                RuntimeHistoryTableV2.STOCK_POSITION, RuntimeHistoryTableV2.STOCK_ALLOCATION,
                RuntimeHistoryTableV2.STOCK_RESERVATION, RuntimeHistoryTableV2.STOCK_VALUE -> {
                    val key = mutation.descriptor.key
                    if (keys.none { it.contentEquals(key) }) keys += key
                }
                else -> Unit
            }
            if (keys.size == limit) break
        }
        store.withBeforeKeyCut(captured.header.sequence, keys, use)
    } finally { store.releaseOwnedBytes(reserved) }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireNativeMutations(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedOriginalV2,
) {
    val outcome = if (captured.approvalRejected) {
        val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: runtimeHistoryMalformed()
        historyShapeV2(!retained.committed && retained.nativeOriginalProvenance == null)
        retained.code
    } else captured.rejection?.auditOutcome(captured.header, checkNotNull(captured.employee), original) ?: "committed"
    val closed = mutableSetOf<Int>()
    fun mark(value: RuntimeBusinessHistoryJoin.Mutation) { historyShapeV2(closed.add(value.descriptor.ordinal)) }
    fun inserted(value: RuntimeBusinessHistoryJoin.Mutation) {
        historyShapeV2(value.descriptor.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag && value.descriptor.version == 1L &&
            value.descriptor.beforeRowId == null && value.descriptor.beforeDigest == null && value.table.immutable &&
            value.descriptor.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag)
        mark(value)
    }
    captured.mutations.filter { it.table.protectedTable != null }.forEach { mutation ->
        val approval = captured.approvalHistory ?: runtimeHistoryMalformed()
        approval.requireProtectedVersion(mutation.descriptor)
        historyShapeV2(mutation.seen && mutation.image == null)
        mark(mutation)
    }
    inserted(captured.one(RuntimeHistoryTableV2.OPERATION)); inserted(captured.one(RuntimeHistoryTableV2.JOURNAL))
    val branch = captured.one(RuntimeHistoryTableV2.BRANCH); val beforeBranch = branchBefore(captured)
    val afterBranch = withImage(branch) { it.branch() }
    historyShapeV2(branch.descriptor.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag &&
        afterBranch == beforeBranch.copy(revision = Revision(beforeBranch.revision).next().value,
            sequence = captured.header.commandSequence, journalHash = captured.header.commandDigest.value) &&
        beforeBranch.epoch == epoch.value && beforeBranch.sequence + 1 == afterBranch.sequence)
    mark(branch)
    val audit = captured.one(RuntimeHistoryTableV2.AUDIT)
    withImage(audit) { row ->
        val value = row.audit()
        historyShapeV2(value.scope == scope.storageKey() && value.operationId == captured.producer.operationId.value &&
            value.kind == (if (captured.nativeOriginal == null) "command.$outcome" else "native-original.retained") &&
            value.actorId == captured.producer.originalActorId.value && value.originalActorId == captured.producer.originalActorId.value &&
            value.policyRevision == captured.policyRevision.value &&
            value.recordedAt == runtimeHistoryRecordedAt(original).toString() && value.digest == captured.producer.semanticDigest.value)
    }; inserted(audit)
    val upload = captured.ordinalMutation(RuntimeHistoryTableV2.OUTBOX, 0)
    val uploadBytes = runtimeHistoryFramedText(listOf("ukkera.journal-upload/v1", scope.branchId.value, epoch.value.toString(),
        captured.header.commandSequence.toString(), captured.header.commandDigest.value))
    try { requireOutbox(upload, captured, 0, SYNC_JOB, uploadBytes) } finally { uploadBytes.fill(0) }; inserted(upload)

    suspend fun write(value: RetainedAggregateWrite) {
        val key = runtimeHistoryAggregateToken(scope, value.key)
        val mutation = captured.mutations.singleOrNull { it.table == RuntimeHistoryTableV2.AGGREGATE && it.token == key } ?: runtimeHistoryMalformed()
        val beforeAggregate = aggregateBefore(captured, value.key); val after = storedAggregate(mutation)
        historyShapeV2(after.key == value.key && after.revision == value.storageGeneration && after.schema == value.schema &&
            after.payload == value.payload && after.digest == value.payloadDigest &&
            after.revision == (beforeAggregate?.revision?.next() ?: Revision(1)) &&
            mutation.descriptor.mutationKind == (if (beforeAggregate == null) RuntimeHistoryMutationKindV2.INSERT.tag else RuntimeHistoryMutationKindV2.UPDATE.tag))
        mark(mutation)
        val projected = projection.project(scope, after)
        if (projected != null) {
            val table = runtimeStockProjectionTable(value.key.kind) ?: runtimeHistoryMalformed()
            val indexToken = runtimeHistoryKeyToken(table, scope.storageKey(), value.key.kind, value.key.id.value)
            val index = captured.mutations.singleOrNull { it.table == table && it.token == indexToken } ?: runtimeHistoryMalformed()
            val previousProjection = beforeAggregate?.let { projection.project(scope, it) }
            withBefore(table, indexToken, captured.header.sequence) { previousIndex ->
                historyShapeV2((previousIndex == null) == (previousProjection == null) &&
                    index.descriptor.mutationKind == (if (previousIndex == null) RuntimeHistoryMutationKindV2.INSERT.tag else RuntimeHistoryMutationKindV2.UPDATE.tag) &&
                    projected.identity.producerOperationId == captured.producer.operationId && withImage(index) { it.runtimeStockIndex() } == projected)
                previousIndex?.let { historyShapeV2(withImage(it) { row -> row.runtimeStockIndex() } == previousProjection) }
            }
            mark(index)
        }
    }
    suspend fun claim(value: RetainedClaimChange) {
        val before = claimBefore(captured, value.key)
        val key = runtimeHistoryClaimToken(scope, value.key)
        val mutation = captured.mutations.singleOrNull { it.table == RuntimeHistoryTableV2.CLAIM && it.token == key }
        when (value.action) {
            RetainedClaimAction.ACQUIRE -> if (before == value.ownerId) historyShapeV2(mutation == null) else {
                historyShapeV2(before == null && mutation != null && mutation.descriptor.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                    withImage(checkNotNull(mutation)) { row -> row.claim() } == ClaimRow(scope.storageKey(), value.key.namespace, value.key.key, value.ownerId.value))
                mark(checkNotNull(mutation))
            }
            RetainedClaimAction.RELEASE -> {
                historyShapeV2(before == value.ownerId && mutation != null && mutation.descriptor.mutationKind == RuntimeHistoryMutationKindV2.DELETE.tag &&
                    mutation.descriptor.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
                mark(checkNotNull(mutation))
            }
        }
    }
    suspend fun job(ordinal: Int, value: RetainedJobIntent) {
        val mutation = captured.ordinalMutation(RuntimeHistoryTableV2.OUTBOX, ordinal.toLong())
        val raw = value.body.copyBytes()
        try { requireOutbox(mutation, captured, ordinal, value.kind, raw) } finally { raw.fill(0) }
        inserted(mutation)
    }
    when (original) {
        is RetainedOriginalV2.Legacy -> {
            val retained = original.evidence
            if (captured.approvalRejected) historyShapeV2(!retained.committed && retained.nativeOriginalProvenance == null &&
                retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty() &&
                captured.nativeOriginal == null && captured.mutations.size == RuntimeBusinessHistoryJoin.REJECTION_TABLES.size)
            else if (captured.rejection != null) {
                historyShapeV2(captured.nativeOriginal == null)
                captured.rejection.requireLegacyRejection(captured.header, checkNotNull(captured.employee), retained, captured.mutations.size)
            } else historyShapeV2(retained.committed && retained.nativeOriginalProvenance == captured.nativeOriginal?.provenance)
            if (captured.nativeOriginal != null) {
                historyShapeV2(retained.aggregateWrites.size == 2 && retained.aggregateWrites.all { it.storageGeneration == Revision(1) &&
                    aggregateBefore(captured, it.key) == null } && retained.claimChanges.isEmpty() && retained.jobs.isEmpty() &&
                    captured.mutations.size == RuntimeNativeOriginalImportEvidenceV1.CAPTURED_CHANGES)
                val domain = NativeOriginalRetainedCodecV1.requireDomain(retained.command,
                    captured.nativeOriginal.provenance.nativeOriginal.domainProfile)
                NativeOriginalRetainedCodecV1.requireChanges(domain, retained.operationId,
                    retained.aggregateWrites.map { AggregateChange(it.key, null, it.schema, it.payload) })
            }
            for (value in original.evidence.aggregateWrites) write(value)
            for (value in original.evidence.claimChanges) claim(value)
            original.evidence.jobs.forEachIndexed { ordinal, value -> job(ordinal + 1, value) }
        }
        is RetainedOriginalV2.Streamed -> {
            var jobs = 0
            original.evidence.frames { frame -> when (frame) {
                is RetainedCommandFrameV2.Write -> write(frame.value)
                is RetainedCommandFrameV2.Claim -> claim(frame.value)
                is RetainedCommandFrameV2.Job -> { historyShapeV2(frame.ordinal == (++jobs).toLong()); job(jobs, frame.value) }
                else -> Unit
            } }
            captured.mutations.filter { it.table == RuntimeHistoryTableV2.JOURNAL_FRAGMENT }.forEach(::inserted)
        }
    }
    historyShapeV2(closed.size == captured.mutations.size)
}

internal suspend fun RuntimeBusinessHistoryJoin.requireOutbox(
    mutation: RuntimeBusinessHistoryJoin.Mutation,
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    ordinal: Int,
    kind: String,
    bytes: ByteArray,
) = withImage(mutation) { row ->
    val outbox = row.outbox()
    try { historyShapeV2(outbox.scope == scope.storageKey() && outbox.operationId == captured.producer.operationId.value &&
        outbox.ordinal == ordinal && outbox.kind == kind && outbox.body.contentEquals(bytes) && outbox.bodyHash == sha256(bytes).value) }
    finally { outbox.body.fill(0) }
}

/** Compare the native witness to its own authenticated command before
 * considering its declaration as support for the producer's deadline. */
internal fun RuntimeBusinessHistoryJoin.retainedFinalDeadlineDecision(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
): NativeHistoryFinalDeadlineDecision? {
    val value = session.original.record.finalDeadlineDecisionAt(captured.header.sequence) ?: return null
    val header = captured.header
    val child = NativeHistoryRecordedHeadV2(header.sequence, captured.eventDigest, header.installationGenesisDigest,
        header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment)
    historyShapeV2(captured.nativeOriginal == null && header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
        value.scope == scope && value.originalAllocationDigest == header.originalAllocationDigest && value.child == child &&
        value.originalIntentDigest == captured.originalIntentDigest && value.declaration.originalRequestId.value == captured.producer.operationId.value &&
        value.declaration.originalOperationId.value == captured.producer.operationId.value &&
        value.declaration.originalRequestDigest == captured.producer.semanticDigest)
    return value
}

/** A continuation can observe the authentic gap for this exact approval.
 * A changed event, intent, scope or original still refuses as malformed. */
internal fun RuntimeBusinessHistoryJoin.finitePurchaseApprovalDecision(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    expected: UtcInstant,
): RuntimeFinitePurchaseApprovalDecision {
    historyShapeV2(captured.producer.command == CommandKey("local.purchasing.order.approve", 1) &&
        captured.header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && captured.nativeOriginal == null)
    val value = retainedFinalDeadlineDecision(captured) ?: return RuntimeFinitePurchaseApprovalDecision.ABSENT
    return when {
        value.finalWall >= expected -> RuntimeFinitePurchaseApprovalDecision.LATE
        value.declaration.mustCommitBefore != expected -> RuntimeFinitePurchaseApprovalDecision.DECLARATION_MISMATCH
        else -> RuntimeFinitePurchaseApprovalDecision.QUALIFIED
    }
}

internal fun RuntimeBusinessHistoryJoin.requireFinalDeadlineDecision(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    expected: UtcInstant?,
) {
    val value = retainedFinalDeadlineDecision(captured)
    if (expected == null) { historyShapeV2(value == null); return }
    historyShapeV2(value != null && value.declaration.mustCommitBefore == expected && value.finalWall < expected)
}

internal fun RuntimeBusinessHistoryJoin.requireFinalDeadlineDecisionOrAbsentPre549(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    recordedAt: UtcInstant,
    expected: UtcInstant,
): Boolean {
    val value = retainedFinalDeadlineDecision(captured)
    if (value == null) {
        historyShapeV2(recordedAt < expected)
        return false
    }
    historyShapeV2(value.declaration.mustCommitBefore == expected && value.finalWall < expected)
    return true
}

internal suspend fun RuntimeBusinessHistoryJoin.requireNativeOriginalAuthority(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedOriginalV2,
) {
    val evidence = checkNotNull(captured.nativeOriginal)
    val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: runtimeHistoryMalformed()
    val p = evidence.provenance; val h = p.historicalStart
    historyShapeV2(retained.nativeOriginalProvenance == p && retained.normalized.size in 1..49152 &&
        sha256(retained.normalized.bytes()) == p.nativeOriginal.originalBodyDigest &&
        semanticDigest(scope, retained.originalActorId, retained.command, retained.normalized) == p.nativeOriginal.originalSemanticDigest)
    val earlier = originalBefore(captured, h.intentOperationId) ?: runtimeHistoryMalformed()
    val start = (earlier as? RetainedOriginalV2.Legacy)?.evidence ?: runtimeHistoryMalformed()
    val startCapture = byOperation[h.intentOperationId] ?: runtimeHistoryMalformed()
    if (coldStore != null) {
        // This exact independent owner remains active until all native source,
        // result, resource and installed-producer checks have finished. A decoded
        // historical operation ID or a DATA joined marker cannot replace it.
        val loan = coldOriginalLoans[h.intentOperationId] ?: runtimeHistoryMalformed()
        historyShapeV2(captured.nativeEmployeeStart == null && loan.capture === startCapture && loan.original === earlier)
        requireEarlierLoan(captured, loan)
    }
    historyShapeV2(startCapture.approvalHistory == null) // Existing physical Start profile remains direct-only.
    if (h.originalActorId != coordinates.firstActorId) {
        historyShapeV2((coldStore != null || startCapture === captured.nativeEmployeeStart) &&
            startCapture.joined && startCapture.employeeHistory != null)
        checkNotNull(startCapture.employeeHistory).requireCaptured(session, startCapture.header, startCapture.eventDigest,
            checkNotNull(startCapture.employee))
    } else historyShapeV2(captured.nativeEmployeeStart == null && startCapture.employeeHistory == null)
    historyShapeV2(startCapture.employee != null && startCapture.nativeOriginal == null && start.nativeOriginalProvenance == null &&
        start.committed && start.scope == scope && start.originalActorId == h.originalActorId && start.operationId == h.intentOperationId &&
        start.command == h.command && start.semanticDigest == h.intentSemanticDigest && start.authenticationId == h.authenticationId &&
        start.policyRevision == h.policyRevision && start.assignmentId == h.assignmentId && start.authorityEpoch == h.epoch &&
        start.sequence == h.sequence && start.journalHash == h.journalHash && start.resultHash == h.resultDigest && start.recordedAt == h.recordedAt &&
        h.masterDeviceId == coordinates.deviceId &&
        (h.originalActorId != coordinates.firstActorId || startCapture.employee.authorization.deviceId == coordinates.deviceId))
    val certificate = PhysicalCommittedStartProjectionV1.parse(evidence.certificate)
    val sources = listOf(p.nativeOriginal.masterSource, p.nativeOriginal.clientSource)
    historyShapeV2(certificate.sourceStamps.map { it.key }.toSet() == sources.map {
        AggregateKey(PhysicalRecordingSourceProfileV1.KIND, it.allocationId) }.toSet())
    for (source in sources) {
        val key = AggregateKey(PhysicalRecordingSourceProfileV1.KIND, source.allocationId)
        val paired = aggregateSourceBefore(captured, key) ?: runtimeHistoryMalformed()
        val stamp = certificate.sourceStamps.singleOrNull { it.key == key } ?: runtimeHistoryMalformed()
        val row = paired.row
        historyShapeV2(paired.original === earlier && row.revision == Revision(1) && row.schema == PhysicalRecordingSourceProfileV1.SCHEMA &&
            row.digest == source.sourcePayloadDigest && sha256(row.payload.bytes()) == row.digest &&
            stamp.generation == row.revision && stamp.schema == row.schema && stamp.payloadDigest == row.digest)
    }
    val fence = aggregateSourceBefore(captured, ReservedOperations.key(retained.operationId)) ?: runtimeHistoryMalformed()
    val reserved = decodeReservation(fence.row.key, fence.row.schema, fence.row.payload)
    historyShapeV2(fence.original === earlier && fence.row.revision == Revision(1) && reserved.operationId == retained.operationId &&
        reserved.actorId == h.originalActorId && reserved.command == h.command)
    // Both fixed fences/claims, full domain source identities and the original body
    // subtype are additionally compared by the installed closed financial producer.
}

internal suspend fun RuntimeBusinessHistoryJoin.requireLegacyReadEvidence(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    observed: StockReadObservations,
) {
    historyShapeV2(observed.scope == scope && captured.nativeOriginal == null &&
        captured.configurationRejection == null && captured.employeeConfigurationRejection == null)
    val ranges = linkedMapOf<StockQueryV2, RangeClosure>()
    suspend fun range(query: StockQueryV2): RangeClosure {
        ranges[query]?.let { return it }
        if (coldStore != null) { historyCapacityV2(ranges.size < RuntimeBusinessHistoryJoin.MAX_VERSIONS); charge(512L) }
        return openRangeBefore(captured, query).also { ranges[query] = it }
    }
    suspend fun verify(source: StreamedSourceObservationV2) {
        when (source) {
            is StreamedSourceObservationV2.Current -> {
                val paired = aggregateSourceBefore(captured, source.key) ?: runtimeHistoryMalformed()
                val row = paired.row
                historyShapeV2(row.key == source.key && row.revision == source.generation && row.schema == source.schema &&
                    row.payload == source.payload && row.digest == source.payloadHash)
            }
            is StreamedSourceObservationV2.StockItemAbsent -> historyShapeV2(aggregateBefore(captured, source.key) == null)
            is StreamedSourceObservationV2.CurrentAbsent -> historyShapeV2(aggregateBefore(captured, source.key) == null)
            is StreamedSourceObservationV2.Claim -> historyShapeV2(claimBefore(captured, source.key) == source.ownerId)
            is StreamedSourceObservationV2.StockMember -> range(source.query).member(source)
            is StreamedSourceObservationV2.StockRange -> range(source.query).end(source)
            else -> runtimeHistoryMalformed()
        }
    }
    val sources = observed.sources
    val store = coldStore
    var failure: Throwable? = null
    try {
        if (store == null) {
            for (source in sources) verify(source)
        } else {
            val limit = RuntimeHistoryColdTranscript.PAGE_READ_BATCH
            var first = 0
            while (first < sources.size) {
                val batch = sources.subList(first, minOf(first + limit, sources.size))
                withSourceBeforeKeys(store, captured.header.sequence, batch) {
                    for (source in batch) verify(source)
                }
                first += batch.size
            }
        }
        for (range in ranges.values) range.finish()
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally { cleanupAfter(failure) { closeHistoryCursors(ranges.values, null) } }
}

/** Literal source records can name keys outside the command's general
 * dependency list. Group their native BEFORE floors; callers still check the
 * exact descriptor, image, producer and range for every source. */
internal suspend fun RuntimeBusinessHistoryJoin.withSourceBeforeKeys(
    store: RuntimeHistoryColdBusinessStore,
    sequence: Long,
    sources: List<StreamedSourceObservationV2>,
    use: suspend () -> Unit,
) {
    val reserved = 256L + sources.size * (RuntimeHistoryProfileV2.MAX_KEY_BYTES + 256L)
    try { store.reserveOwnedBytes(reserved) }
    catch (failure: RuntimeHistoryFormatRejectedV2) {
        if (failure.failure != RuntimeHistoryFormatFailureV2.CAPACITY) throw failure
        return use()
    }
    val keys = ArrayList<ByteArray>(sources.size)
    try {
        for (source in sources) {
            val key = when (source) {
                is StreamedSourceObservationV2.Aggregate -> runtimeHistoryTokenKey(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, source.key))
                is StreamedSourceObservationV2.Claim -> runtimeHistoryTokenKey(RuntimeHistoryTableV2.CLAIM, runtimeHistoryClaimToken(scope, source.key))
                is StreamedSourceObservationV2.Current -> runtimeHistoryTokenKey(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, source.key))
                is StreamedSourceObservationV2.CurrentAbsent -> runtimeHistoryTokenKey(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, source.key))
                is StreamedSourceObservationV2.StockItemAbsent -> runtimeHistoryTokenKey(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, source.key))
                else -> null
            }
            if (key != null) {
                if (keys.none { it.contentEquals(key) }) keys += key else key.fill(0)
            }
        }
        store.withBeforeKeyCut(sequence, keys, use)
    } finally {
        keys.forEach { it.fill(0) }
        store.releaseOwnedBytes(reserved)
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireStreamedSourcesAndResources(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedStreamedCommand,
) {
    requireCurrent(original)
    historyShapeV2(captured.configurationRejection == null && captured.employeeConfigurationRejection == null &&
        captured.returnCaseQualificationRejection == null && captured.employeeReturnCaseQualificationRejection == null &&
        captured.returnStockDispositionRejection == null && captured.employeeReturnStockDispositionRejection == null)
    val resources = mutableSetOf<RecoveryResourceKey>()
    val ranges = linkedMapOf<StockQueryV2, RangeClosure>()
    var estate: EstateClosure? = null
    suspend fun range(query: StockQueryV2): RangeClosure {
        ranges[query]?.let { return it }
        if (coldStore != null) { historyCapacityV2(ranges.size < RuntimeBusinessHistoryJoin.MAX_VERSIONS); charge(512L) }
        return openRangeBefore(captured, query).also { ranges[query] = it }
    }
    fun estateClosure(): EstateClosure = estate ?: EstateClosure(this, captured).also {
        if (coldStore != null) charge(512L)
        estate = it
    }
    suspend fun verify(source: StreamedSourceObservationV2) {
        when (source) {
            is StreamedSourceObservationV2.Aggregate -> {
                requireSourceRow(captured, source.key, source.generation, source.schema, source.payload, source.payloadHash) { mutation ->
                    requireCurrent(original)
                    requireStreamedSourceWriter(captured, source, mutation)
                }
            }
            is StreamedSourceObservationV2.Current -> requireSourceRow(captured, source.key, source.generation, source.schema, source.payload, source.payloadHash)
            // No streamed producer declares typed normalized-item absence.
            is StreamedSourceObservationV2.StockItemAbsent -> runtimeHistoryMalformed()
            is StreamedSourceObservationV2.CurrentAbsent -> historyShapeV2(aggregateBefore(captured, source.key) == null)
            is StreamedSourceObservationV2.Claim -> historyShapeV2(claimBefore(captured, source.key) == source.ownerId)
            is StreamedSourceObservationV2.StockMember -> range(source.query).member(source)
            is StreamedSourceObservationV2.StockRange -> range(source.query).end(source)
            is StreamedSourceObservationV2.EstateMember -> estateClosure().member(source)
            is StreamedSourceObservationV2.EstateEnd -> estateClosure().end(source)
        }
    }
    var failure: Throwable? = null
    try {
        visitStreamedSourceFrames(captured, original, ::verify) { resource -> historyShapeV2(resources.add(resource)) }
        historyShapeV2(resources == captured.resources)
        estate?.finish()
        for (range in ranges.values) range.finish()
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally { cleanupAfter(failure) { closeHistoryCursors(ranges.values, estate) } }
}

/** A bounded cold window borrows only literal observations, never a producer verdict.
 * Drain in stream order, even across non-source sections. If the existing memory
 * owner cannot retain another observation, check it immediately instead. */
internal suspend fun RuntimeBusinessHistoryJoin.visitStreamedSourceFrames(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedStreamedCommand,
    verify: suspend (StreamedSourceObservationV2) -> Unit,
    resource: (RecoveryResourceKey) -> Unit,
) {
    val store = coldStore
    if (store == null) {
        original.frames { frame -> when (frame) {
            is RetainedCommandFrameV2.Source -> verify(frame.value)
            is RetainedCommandFrameV2.Resource -> resource(frame.value)
            else -> Unit
        } }
        return
    }
    val window = ArrayList<StreamedSourceObservationV2>()
    var owned = 0L
    fun releaseWindow() {
        window.clear()
        store.releaseOwnedBytes(owned)
        owned = 0
    }
    suspend fun drain() {
        if (window.isEmpty()) return
        withSourceBeforeKeys(store, captured.header.sequence, window) {
            for (source in window) verify(source)
        }
        releaseWindow()
    }
    try {
        original.frames { frame ->
            val source = (frame as? RetainedCommandFrameV2.Source)?.value
            if (source == null) {
                drain()
                if (frame is RetainedCommandFrameV2.Resource) resource(frame.value)
            } else if (source is StreamedSourceObservationV2.StockItemAbsent) {
                drain()
                verify(source)
            } else {
                val bytes = 1_024L + when (source) {
                    is StreamedSourceObservationV2.Aggregate -> source.payload.size
                    is StreamedSourceObservationV2.Current -> source.payload.size
                    else -> 0
                }
                if (window.size == RuntimeHistoryColdTranscript.PAGE_READ_BATCH || owned + bytes > 262_144L) drain()
                try { store.reserveOwnedBytes(bytes) }
                catch (failure: RuntimeHistoryFormatRejectedV2) {
                    if (failure.failure != RuntimeHistoryFormatFailureV2.CAPACITY) throw failure
                    drain()
                    verify(source)
                    return@frames
                }
                owned += bytes
                window += source
            }
        }
        drain()
    } finally { releaseWindow() }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireStreamedSourceWriter(
    capture: RuntimeBusinessHistoryJoin.CommandCapture,
    source: StreamedSourceObservationV2.Aggregate,
    mutation: RuntimeBusinessHistoryJoin.Mutation,
) {
    suspend fun requireWrite(writer: RetainedOriginalV2?, prior: RuntimeBusinessHistoryJoin.CommandCapture?) {
        val original = writer ?: runtimeHistoryMalformed()
        historyShapeV2(runtimeHistoryProducerIdentity(original) == source.producer)
        if (original is RetainedOriginalV2.Streamed && prior != null) {
            requireJoinedColdWrite(prior, original.evidence, mutation)
            return
        }
        val write = when (original) {
            is RetainedOriginalV2.Legacy -> original.evidence.aggregateWrites.singleOrNull { it.key == source.key }?.let {
                StoredAggregate(it.key, it.storageGeneration, it.schema, it.payload, it.payloadDigest)
            }
            is RetainedOriginalV2.Streamed -> original.evidence.writeRow(source.key)
        } ?: runtimeHistoryMalformed()
        historyShapeV2(write.revision == source.generation && write.schema == source.schema &&
            write.payload == source.payload && write.digest == source.payloadHash)
    }
    // Keep the earlier owner through the source check, then release it
    // before reading the next source. The retained authorization is still checked.
    val operation = source.producer.operationId
    val store = coldStore
    if (store == null) requireWrite(originalBefore(capture, operation), null)
    else if (store.matchesJoinedStreamedWriter(capture.header, mutation, source.producer))
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.COLD_JOINED_STREAMED_SOURCE_REUSED)
    else withColdOriginalBefore(capture, operation) { loan -> requireWrite(loan?.original, loan?.capture) }
}

internal suspend fun RuntimeBusinessHistoryJoin.requireSourceRow(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    key: AggregateKey,
    generation: Revision,
    schema: String,
    payload: StoredBytes,
    digest: PayloadDigest,
    onMatch: suspend (RuntimeBusinessHistoryJoin.Mutation) -> Unit = {},
) {
    withBefore(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, key), captured.header.sequence) { mutation ->
        val actual = mutation ?: runtimeHistoryMalformed()
        withImage(actual) { row -> withAggregate(row) { aggregate ->
            historyShapeV2(aggregate.key == key && aggregate.revision == generation && aggregate.schema == schema &&
                aggregate.payload == payload && aggregate.digest == digest)
        } }
        onMatch(actual)
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.openRangeBefore(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    query: StockQueryV2,
): RangeClosure {
    val cursor = coldStore?.openStockRangeBefore(query, captured.header.sequence) ?: ListCursor(indexesBefore(captured, query))
    return RangeClosure(query, cursor)
}

internal suspend fun RuntimeBusinessHistoryJoin.forEachRetailStockBefore(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    query: StockQueryV2,
    consume: suspend (StockIndexRecordV2, RuntimeHistoricalAggregateSource) -> Unit,
) {
    historyShapeV2(active?.capture === captured && lineageClosed && captured.normalizedStockRejection != null &&
        (query is StockQueryV2.Positions || query is StockQueryV2.PositionMembers ||
            query is StockQueryV2.ReservingPositionMembers || query is StockQueryV2.ReservationMembers))
    val cursor = coldStore?.openStockRangeBefore(query, captured.header.sequence) ?: ListCursor(indexesBefore(captured, query))
    var failure: Throwable? = null
    try {
        while (true) {
            val index = cursor.next() ?: break
            val source = aggregateSourceBefore(captured, index.identity.key) ?: runtimeHistoryMalformed()
            historyShapeV2(projection.project(scope, source.row) == index)
            consume(index, source)
        }
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally { cleanupAfter(failure) { cursor.close() } }
}

internal suspend fun RuntimeBusinessHistoryJoin.indexesBefore(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    query: StockQueryV2,
): List<StockIndexRecordV2> {
    historyShapeV2(coldStore == null)
    val indexes = mutableListOf<StockIndexRecordV2>()
    for (table in RuntimeBusinessHistoryJoin.STOCK_TABLES) for (mutation in beforeRows(table, captured.header.sequence))
        indexes += withImage(mutation) { row ->
            historyShapeV2(row.text("scope") == scope.storageKey())
            row.runtimeStockIndex()
        }
    return runtimeStockSelect(query, indexes)
}

internal suspend fun closeHistoryCursors(ranges: Collection<RangeClosure>, estate: EstateClosure?) {
    var failure: Throwable? = null
    try { estate?.close() } catch (caught: Throwable) { failure = caught }
    for (range in ranges) try { range.close() } catch (caught: Throwable) {
        if (failure == null) failure = caught else if (failure !== caught) checkNotNull(failure).addSuppressed(caught)
    }
    failure?.let { throw it }
}

/** Close every dependency observation, not only the ones a favorable producer consumes.
 * Old/unsupported dependency domains do not acquire a default accepting meaning. */
internal suspend fun RuntimeBusinessHistoryJoin.requireDependencies(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedOriginalV2,
) {
    var command = false; var stock = false; var native = false; var businessPublication = false; var foodCheckRefusal = false
    val publicationSource = businessPublicationSourceBefore(captured)
    val joinedRejectionSources = captured.rejection?.family?.joinsRejectionSources == true || captured.approvalRejected
    val futureOperations = mutableSetOf<OperationId>()
    val observations = runtimeHistoryFields(captured.dependencies)
    try {
        for (encoded in observations) {
            val values = runtimeHistoryFields(encoded)
            try {
                val text = values.map { historyUtf8V2(it) }
                when (text.firstOrNull()) {
                    "aggregate" -> {
                        historyShapeV2(text.size == 6)
                        val key = AggregateKey(text[1], DomainId(text[2]))
                        if (coldStore != null && !joinedRejectionSources) {
                            withBefore(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, key), captured.header.sequence) { mutation ->
                                if (mutation == null) historyShapeV2(text[3] == "absent" && text[4].isEmpty() && text[5].isEmpty())
                                else withImage(mutation) { row ->
                                    historyShapeV2(text[3] == row.number("revision").toString() &&
                                        text[4] == row.text("schema") && text[5] == PayloadDigest(row.text("payloadHash")).value)
                                }
                            }
                        } else {
                            val row = if (joinedRejectionSources) aggregateSourceBefore(captured, key)?.row
                                else aggregateBefore(captured, key)
                            historyShapeV2(text[3] == (row?.revision?.value?.toString() ?: "absent") &&
                                text[4] == (row?.schema ?: "") && text[5] == (row?.digest?.value ?: ""))
                        }
                    }
                    "claim" -> {
                        historyShapeV2(text.size == 4)
                        val key = ClaimKey(text[1], text[2])
                        historyShapeV2(text[3] == (claimBefore(captured, key)?.value ?: "absent"))
                        if (joinedRejectionSources) withBefore(RuntimeHistoryTableV2.CLAIM, runtimeHistoryClaimToken(scope, key), captured.header.sequence) { mutation ->
                            mutation?.let {
                                val prior = if (coldStore == null) captures[it.descriptor.sequence] ?: runtimeHistoryMalformed()
                                    else pinnedEarlierOriginalAt(captured, it.descriptor.sequence).capture
                                historyShapeV2(originalBefore(captured, prior.producer.operationId) != null)
                            }
                        }
                    }
                    RuntimeHistoricalFoodCheckRejectionProfile.MARKER -> {
                        val profile = captured.foodCheckRejection ?: runtimeHistoryMalformed()
                        val value = captured.employee ?: runtimeHistoryMalformed()
                        historyShapeV2(!foodCheckRefusal && text == profile.markerFields(captured.header, value))
                        foodCheckRefusal = true
                    }
                    "future-operation-absence" -> historyShapeV2(futureOperations.add(
                        requireFutureOperationAbsence(captured, original, text)))
                    "native-business-publications/v1" -> {
                        historyShapeV2(!businessPublication && publicationSource != null &&
                            text == publicationSource.dependencyFields())
                        businessPublication = true
                    }
                    "command" -> {
                        val value = captured.employee ?: runtimeHistoryMalformed(); val authorization = value.authorization
                        historyShapeV2(!command && text == listOf("command", value.commandName, value.commandVersion.toString(), authorization.actorId.value,
                            authorization.sessionId.value, authorization.deviceId.value, authorization.sessionId.value, authorization.generation.value.toString(), value.semanticDigest.value))
                        command = true
                    }
                    "native-original" -> {
                        val value = captured.nativeOriginal ?: runtimeHistoryMalformed()
                        val p = value.provenance
                        historyShapeV2(!native && text == listOf("native-original", p.currentWriter.invocationId.value,
                            p.nativeOriginal.clientSource.allocationId.value, p.nativeOriginal.certificateDigest.value,
                            p.nativeOriginal.originalBodyDigest.value))
                        native = true
                    }
                    "stock.stream/v2" -> {
                        val evidence = (original as? RetainedOriginalV2.Streamed)?.evidence ?: runtimeHistoryMalformed()
                        val sources = evidence.sectionSummary(StreamedSectionV2.SOURCES); val effects = evidence.sectionSummary(StreamedSectionV2.EFFECTS)
                        historyShapeV2(!stock && text == listOf("stock.stream/v2", sources.count.toString(), sources.bytes.toString(), sources.commitment.value,
                            effects.count.toString(), effects.bytes.toString(), effects.commitment.value)); stock = true
                    }
                    else -> runtimeHistoryMalformed()
                }
            } finally { values.forEach { it.fill(0) } }
        }
    } finally { observations.forEach { it.fill(0) } }
    historyShapeV2(command == (captured.employee != null) && native == (captured.nativeOriginal != null) &&
        stock == (original is RetainedOriginalV2.Streamed) && businessPublication == (publicationSource != null) &&
        foodCheckRefusal == (captured.foodCheckRejection != null))
    val reservations = (original as? RetainedOriginalV2.Legacy)?.evidence?.aggregateWrites.orEmpty()
        .filter { it.key.kind == ReservedOperations.KIND }.map { OperationId(it.key.id.value) }.toSet()
    historyShapeV2(futureOperations == reservations)
}

/** Select exact BEFORE locators as a group. Decoded versions and their actual
 * native images remain subject to the ordinary individual evidence checks. */
internal suspend fun <T> RuntimeBusinessHistoryJoin.withLiteralPrefetchKeys(
    store: RuntimeHistoryColdBusinessStore,
    dependencies: ByteArray,
    use: suspend (List<ByteArray>) -> T,
): T {
    val limit = minOf(256, SelfOwnedNativeHistoryWorkspace.MAX_RECORD_BATCH_COUNT)
    val reserved = 256L + limit * (RuntimeHistoryProfileV2.MAX_KEY_BYTES + 256L) + 4L * dependencies.size
    try { store.reserveOwnedBytes(reserved) }
    catch (failure: RuntimeHistoryFormatRejectedV2) {
        if (failure.failure != RuntimeHistoryFormatFailureV2.CAPACITY) throw failure
        return use(emptyList())
    }
    val keys = ArrayList<ByteArray>(limit)
    var owned = reserved
    fun clear() {
        keys.forEach { it.fill(0) }
        keys.clear()
    }
    try {
        val observations = runtimeHistoryFields(dependencies)
        try {
            for (encoded in observations) {
                if (keys.size == limit) break
                val values = runtimeHistoryFields(encoded)
                try {
                    val key = when (values.firstOrNull()?.let(::historyUtf8V2)) {
                        "aggregate" -> if (values.size == 6) runtimeHistoryTokenKey(RuntimeHistoryTableV2.AGGREGATE,
                            runtimeHistoryAggregateToken(scope, AggregateKey(historyUtf8V2(values[1]), DomainId(historyUtf8V2(values[2]))))) else null
                        "claim" -> if (values.size == 4) runtimeHistoryTokenKey(RuntimeHistoryTableV2.CLAIM,
                            runtimeHistoryClaimToken(scope, ClaimKey(historyUtf8V2(values[1]), historyUtf8V2(values[2])))) else null
                        else -> null
                    }
                    if (key != null) {
                        // Multiple literal observations can name the same row at
                        // the same cut. Keep every observation for semantic replay.
                        if (keys.none { it.contentEquals(key) }) keys += key else key.fill(0)
                    }
                } finally { values.forEach { it.fill(0) } }
            }
        } finally { observations.forEach { it.fill(0) } }
        // Only keys and their bounded locations outlive parsing. Earlier
        // original loans may nest under this current command.
        val selectionBytes = 256L + keys.sumOf { it.size + 256L }
        historyShapeV2(selectionBytes <= owned)
        store.releaseOwnedBytes(owned - selectionBytes)
        owned = selectionBytes
        return use(keys)
    } finally {
        clear()
        store.releaseOwnedBytes(owned)
    }
}

/** The native verifier observed this SAME Start's parent cut before inserting the exact
 * immutable future fence. Inspect EVERY earlier version, including tombstones; current
 * absence and a later raw original cannot establish or disprove this earlier absence.
 * The installed producer separately closes the whole fence/target/effect/resource set. */
internal suspend fun RuntimeBusinessHistoryJoin.requireFutureOperationAbsence(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    original: RetainedOriginalV2,
    observation: List<String>,
): OperationId {
    val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: runtimeHistoryMalformed()
    val header = captured.header
    historyShapeV2(enabled && lineageClosed && observation.size == 5 && captured.employee != null &&
        captured.nativeOriginal == null && captured.rejection == null &&
        header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && retained.committed && retained.nativeOriginalProvenance == null &&
        observation[2] == captured.producer.originalActorId.value && observation[3] == header.parentSequence.toString() &&
        observation[4] == header.parentDigest.value)
    val operation = OperationId(observation[1])
    historyShapeV2(operation != captured.producer.operationId)
    val key = ReservedOperations.key(operation)
    val write = retained.aggregateWrites.singleOrNull { it.key == key } ?: runtimeHistoryMalformed()
    val reservation = decodeReservation(key, write.schema, write.payload)
    val mutation = captured.mutations.singleOrNull {
        it.table == RuntimeHistoryTableV2.AGGREGATE && it.token == runtimeHistoryAggregateToken(scope, key)
    } ?: runtimeHistoryMalformed()
    historyShapeV2(reservation.operationId == operation && reservation.actorId == captured.producer.originalActorId &&
        write.storageGeneration == Revision(1) && mutation.seen && mutation.descriptor.version == 1L &&
        mutation.descriptor.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
        mutation.descriptor.beforeRowId == null && mutation.descriptor.beforeDigest == null &&
        mutation.descriptor.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag)
    val operationToken = runtimeHistoryKeyToken(RuntimeHistoryTableV2.OPERATION, scope.storageKey(), operation.value)
    val store = coldStore
    if (store == null) {
        forEachEarlierVersion(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, key), header.sequence) { runtimeHistoryMalformed() }
        forEachEarlierVersion(RuntimeHistoryTableV2.OPERATION, operationToken, header.sequence) { runtimeHistoryMalformed() }
    } else {
        val keyCutBytes = 256L + 2L * (NativeHistoryPhysicalReadProfileV2.MAX_KEY_BYTES + 256L)
        store.reserveOwnedBytes(keyCutBytes)
        val keys = ArrayList<ByteArray>(2)
        try {
            keys += runtimeHistoryTokenKey(RuntimeHistoryTableV2.AGGREGATE, runtimeHistoryAggregateToken(scope, key))
            keys += runtimeHistoryTokenKey(RuntimeHistoryTableV2.OPERATION, operationToken)
            // The sealed VERSION census includes every mutation, including
            // tombstones. Its strict physical floor is present whenever
            // there is any earlier version of this exact canonical key.
            store.withBeforeKeyCut(header.sequence, keys) {
                store.withBefore(RuntimeHistoryTableV2.AGGREGATE, keys[0], header.sequence) {
                    historyShapeV2(it == null)
                }
                store.withBefore(RuntimeHistoryTableV2.OPERATION, keys[1], header.sequence) {
                    historyShapeV2(it == null)
                }
            }
        } finally {
            keys.forEach { it.fill(0) }
            store.releaseOwnedBytes(keyCutBytes)
        }
    }
    // JOURNAL's key is epoch/sequence. The original read can answer this
    // from all matched AFTER images, including superseded versions. Without
    // complete coverage retain the original full earlier-version check.
    val journalMatch = coldStore?.hasJournalOperationBefore(operation, header.sequence)
    if (journalMatch != null) historyShapeV2(!journalMatch)
    else {
        forEachEarlierVersion(RuntimeHistoryTableV2.JOURNAL, null, header.sequence) { prior ->
            if (coldStore == null) historyShapeV2(captures[prior.descriptor.sequence]?.integrityVerified() == true)
            if (prior.descriptor.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag) withImage(prior) { row ->
                historyShapeV2(row.text("operationId") != operation.value)
            }
        }
    }
    return operation
}

internal suspend fun RuntimeBusinessHistoryJoin.forEachEarlierVersion(
    table: RuntimeHistoryTableV2,
    selectedToken: String?,
    sequence: Long,
    use: suspend (RuntimeBusinessHistoryJoin.Mutation) -> Unit,
) {
    historyShapeV2(enabled && lineageClosed)
    val store = coldStore
    if (store == null) {
        for (values in histories.values) for (mutation in values) if (mutation.table == table &&
            mutation.descriptor.sequence < sequence && (selectedToken == null || mutation.token == selectedToken)) use(mutation)
        return
    }
    val key = selectedToken?.let { runtimeHistoryTokenKey(table, it) }
    var cursor: RuntimeHistoryColdCursor<RuntimeBusinessHistoryJoin.Mutation>? = null; var failure: Throwable? = null
    try {
        val selected = store.openEarlierVersions(table, key, sequence); cursor = selected
        while (true) {
            currentCoroutineContext().ensureActive()
            val mutation = selected.next() ?: break
            historyShapeV2(mutation.seen && mutation.table == table && mutation.descriptor.sequence < sequence &&
                (selectedToken == null || mutation.token == selectedToken))
            use(mutation)
        }
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally {
        try { cleanupAfter(failure) { cursor?.close() } } finally { key?.fill(0) }
    }
}

/** Shared exact active original ownership verification for closed rejection ports. */
private suspend fun RuntimeBusinessHistoryJoin.requireRejectionOriginal(
    command: RuntimeHistoricalCommand,
    expectedFamily: RuntimeHistoryRejectionFamily,
) {
    requireActive(command)
    val captured = command.capture
    val rejection = captured.rejection?.takeIf { it.family == expectedFamily } ?: runtimeHistoryMalformed()
    val evidence = captured.employee ?: runtimeHistoryMalformed()
    val deviceValid = when {
        expectedFamily.supportsFoundingAdditionalDevice ->
            rejection.hasEmployeeProof || rejection.hasFoundingAdditionalProof ||
                evidence.authorization.deviceId == coordinates.deviceId
        !expectedFamily.employeeRequiresCohostDevice ->
            evidence.authorization.deviceId == coordinates.deviceId || rejection.hasEmployeeProof
        else -> evidence.authorization.deviceId == coordinates.deviceId
    }
    val foundingAdditionalValid = !expectedFamily.supportsFoundingAdditionalDevice ||
        rejection.hasFoundingAdditionalProof ==
        (evidence.authorization.actorId == coordinates.firstActorId && evidence.authorization.deviceId != coordinates.deviceId)
    historyShapeV2(!captured.joined && captures[captured.header.sequence] === captured &&
        byOperation[captured.producer.operationId] === captured && originals[captured.producer.operationId] === command.original &&
        captured.scope == scope && captured.header.scope == scope.storageKey() && captured.header.commandEpoch == epoch.value &&
        captured.header.assignmentId == coordinates.assignmentId && captured.nativeOriginal == null &&
        deviceValid && foundingAdditionalValid &&
        rejection.matchesCapture(captured.header, evidence) &&
        rejection.matchesCaptureDependencies(captured.header, evidence, captured.dependencies) &&
        rejection.hasEmployeeProof == (evidence.authorization.actorId != coordinates.firstActorId))
    rejection.requireCapturedProof(session, captured.header, captured.eventDigest, evidence)
}

internal suspend fun RuntimeBusinessHistoryJoin.requireCapturedInvoiceMatchRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.CAPTURED_INVOICE_MATCH)

internal suspend fun RuntimeBusinessHistoryJoin.requireFloorConfigurationRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.FLOOR_CONFIGURATION)

internal suspend fun RuntimeBusinessHistoryJoin.requireSupervisorReviewOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW)

internal suspend fun RuntimeBusinessHistoryJoin.requireConfigurationRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.CONFIGURATION)

internal suspend fun RuntimeBusinessHistoryJoin.requireReturnRightsActivationRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.RETURN_RIGHTS_ACTIVATION)

internal suspend fun RuntimeBusinessHistoryJoin.requireRetailCustomerReceiptRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.RETAIL_CUSTOMER_RECEIPT)

internal suspend fun RuntimeBusinessHistoryJoin.requireFoodCheckRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.FOOD_CHECK)

internal suspend fun RuntimeBusinessHistoryJoin.requireFoodPaymentRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.FOOD_PAYMENT)

internal suspend fun RuntimeBusinessHistoryJoin.requireReturnCaseQualificationRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.RETURN_CASE_QUALIFICATION)

internal suspend fun RuntimeBusinessHistoryJoin.requireReturnStockDispositionRejectionOriginal(command: RuntimeHistoricalCommand) =
    requireRejectionOriginal(command, RuntimeHistoryRejectionFamily.RETURN_STOCK_DISPOSITION)

private const val COLD_FRAME_WORK_BYTES: Long = 8L * STOCK_FRAME_BYTES_V2 + 128L * RuntimeBusinessHistoryJoin.MAX_VERSIONS + 4096L
private const val COLD_SINGLE_FRAGMENT_COPY_BYTES: Long = 4L * STOCK_JOURNAL_FRAGMENT_BYTES_V2

internal suspend fun RuntimeBusinessHistoryJoin.decodeStreamedOriginal(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    operation: OperationRow,
    journal: JournalRow,
    nativeOperation: OperationRow,
    nativeJournal: JournalRow,
): RetainedOriginalV2.Streamed {
    historyShapeV2(captured.nativeOriginal == null && captured.rejection == null)
    val root = RetainedCommandFramesV2.decodeRoot(nativeJournal.envelope)
    var normalized: StoredBytes? = null; var result: StoredBytes? = null
    try {
        scanFrames(captured, root) { when (it) {
            is RetainedCommandFrameV2.Normalized -> {
                historyShapeV2(normalized == null)
                if (coldStore != null) charge(it.body.size.toLong() * 4L)
                normalized = it.body
            }
            is RetainedCommandFrameV2.Result -> {
                historyShapeV2(result == null)
                if (coldStore != null) charge(it.body.size.toLong() * 4L)
                result = it.body
            }
            else -> Unit
        } }
        historyShapeV2(root.identity.scope == scope && root.identity.producer == StreamedProducerIdentityV2(captured.producer.operationId,
            CommandKey(captured.producer.command.name, captured.producer.command.version), captured.producer.originalActorId,
            captured.producer.semanticDigest) && root.identity.assignmentId == coordinates.assignmentId &&
            root.identity.authorityEpoch == epoch && root.identity.sequence.value == operation.sequence &&
            root.identity.recordedAt.toString() == operation.committedAt && root.identity.authenticationId.value == operation.authenticationId &&
            root.identity.policyRevision.value == operation.policyRevision && root.identity.resultHash.value == operation.resultHash &&
            root.identity.previousJournalHash.value == journal.previousHash)
        val n = checkNotNull(normalized); val r = checkNotNull(result)
        if (coldStore == null) charge(n.size.toLong() + r.size)
        val resultCheckBytes = if (coldStore == null) 0L else nativeOperation.result.size.toLong() * 2L
        if (resultCheckBytes > 0L) reserveSharedBytes(resultCheckBytes)
        try {
            val raw = r.copyBytes()
            try { historyShapeV2(raw.contentEquals(nativeOperation.result)) } finally { raw.fill(0) }
        } finally {
            if (resultCheckBytes > 0L) releaseSharedBytes(resultCheckBytes)
        }
        historyShapeV2(semanticDigest(scope, captured.producer.originalActorId,
            root.identity.producer.command, n) == captured.producer.semanticDigest)
        return RetainedOriginalV2.Streamed(RetainedStreamedCommand(this, root, PayloadDigest(journal.hash), n, r))
    } catch (failure: Throwable) {
        if (coldStore != null) { normalized?.bytes()?.fill(0); result?.bytes()?.fill(0) }
        throw failure
    }
}

internal suspend fun RuntimeBusinessHistoryJoin.scanFrames(
    captured: RuntimeBusinessHistoryJoin.CommandCapture,
    root: JournalRootV2,
    consume: suspend (RetainedCommandFrameV2) -> Unit,
) {
    historyShapeV2(enabled && lineageClosed)
    val store = coldStore
    val frameWorkBytes = if (store == null) 0L else COLD_FRAME_WORK_BYTES
    store?.reserveOwnedBytes(frameWorkBytes)
    var failure: Throwable? = null; var pendingCopy: ColdFragmentCopy? = null
    try {
        val cached = captured.coldFragmentCopy
        historyShapeV2(cached == null || store != null && cached.root === root)
        if (cached == null && store != null && root.streamBytes <= COLD_SINGLE_FRAGMENT_COPY_BYTES) {
            val bytes = root.streamBytes + 256L + 128L * root.fragmentCount
            if (store.tryReserveFragmentCopy(bytes)) pendingCopy = ColdFragmentCopy(root, store, bytes)
        }
        val chain = StockFragmentChainV2(); val order = StockFrameOrderV2()
        val parser = StockFrameStreamDecoderV2 { bytes ->
            try {
                currentCoroutineContext().ensureActive()
                val frame = RetainedCommandFramesV2.decode(bytes)
                if (cached == null) {
                    val canonical = RetainedCommandFramesV2.encode(frame)
                    try { historyShapeV2(canonical.contentEquals(bytes)) } finally { canonical.fill(0) }
                }
                order.append(frame, bytes.size); consume(frame)
            } finally { bytes.fill(0) }
        }
        var ordinal = 0L; var previousSize: Int? = null
        suspend fun feed(bytes: ByteArray) {
            currentCoroutineContext().ensureActive()
            historyShapeV2(previousSize == null || previousSize == STOCK_JOURNAL_FRAGMENT_BYTES_V2)
            chain.append(ordinal, bytes); parser.append(bytes); previousSize = bytes.size; ordinal++
        }
        try {
            if (cached != null) cached.replay(::feed)
            else {
                val table = RuntimeHistoryTableV2.JOURNAL_FRAGMENT
                val mutations = captured.mutations.filter { it.table == table }
                val fragments = mutations.associateBy { it.token }
                historyShapeV2(fragments.size == mutations.size && fragments.size.toLong() == root.fragmentCount)
                while (ordinal < root.fragmentCount) {
                    currentCoroutineContext().ensureActive()
                    val fragment = fragments[runtimeHistoryOrdinalToken(scope, table, captured.producer.operationId, ordinal)]
                        ?: runtimeHistoryMalformed()
                    withImage(fragment) { row ->
                        historyShapeV2(row.text("scope") == scope.storageKey() &&
                            row.text("operationId") == captured.producer.operationId.value && row.number("ordinal") == ordinal)
                        val expectedByteCount = row.number("byteCount")
                        val stored = row.bytes("payload")
                        val bytes = try {
                            StorageBlobCompressionV1.decode(stored, STOCK_JOURNAL_FRAGMENT_BYTES_V2, expectedLength = expectedByteCount.toInt())
                        } catch (_: IllegalStateException) { stored.fill(0); historyShapeV2(false); error("unreachable") }
                        catch (_: IllegalArgumentException) { stored.fill(0); historyShapeV2(false); error("unreachable") }
                        if (bytes !== stored) stored.fill(0)
                        try {
                            historyShapeV2(bytes.size.toLong() == expectedByteCount && sha256(bytes).value == row.text("payloadHash"))
                            feed(bytes); pendingCopy?.append(bytes)
                        } finally { bytes.fill(0) }
                    }
                }
            }
            parser.finish(); order.finish(root.counts, root.sectionBytes)
            val result = chain.finish()
            historyShapeV2(ordinal == root.fragmentCount && result.count == root.fragmentCount && result.bytes == root.streamBytes &&
                result.commitment == root.commitment)
            if (pendingCopy != null && captured.coldFragmentCopy == null) {
                captured.coldFragmentCopy = pendingCopy; pendingCopy = null
            }
        } finally { parser.clear() }
    } catch (caught: Throwable) { failure = caught; throw caught }
    finally {
        if (store != null) {
            try { try { pendingCopy?.clear() } finally { store.releaseOwnedBytes(frameWorkBytes) } }
            catch (cleanup: Throwable) {
                val primary = failure
                if (primary == null) throw cleanup
                if (primary !== cleanup) primary.addSuppressed(cleanup)
            }
        }
    }
}
