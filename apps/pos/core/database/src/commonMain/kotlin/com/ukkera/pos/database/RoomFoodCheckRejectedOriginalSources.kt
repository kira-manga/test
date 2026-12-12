package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class RoomFoodCheckNativeCensus(val heads: Long, val events: Long, val versions: Long,
    val chunks: Long, val tips: Long, val applicationRows: Map<RuntimeHistoryTableV2, Long>)
internal data class RoomHistoricalSourcePrefixCensus(val events: Long, val versions: Long, val chunks: Long)

/** One bounded, source-only traversal on the actual unmutated writer. Existing native
 * event/capsule/physical codecs authenticate the complete selected prefix to an actual
 * native head witnessed by the same owner. A current lookup uses the full live census.
 * No native read session, security replay, historical view or business qualification is
 * constructed. Literal sources remain explicitly unqualified until the installed producer
 * independently verifies their whole originals on this same loan. */
internal class RoomClosedRejectedOriginalSources(
    private val frame: RoomRuntimeHistoryFrame,
    private val caller: TransactionView,
    private val requestedOperationId: OperationId?,
    private val borrowedLegacyReader: RoomClosedRejectedOriginalSources? = null,
    private val sharedRecordedPaymentCache: SharedRecordedPaymentCache? = null,
) {
    /** Bounded, read-only cache of authenticated immutable earlier-writer events and originals
     * shared across recordedPaymentStock checks within ONE unmutated RoomRuntimeHistoryFrame.
     * Cleared and wiped before any write and on frame close. */
    internal class SharedRecordedPaymentCache {
        private class CachedOriginal(val sequence: Long, val digest: PayloadDigest, val original: RetainedOriginalV2)
        private data class RowVersionKey(val tableTag: Int, val sequence: Long, val ordinal: Int, val afterDigest: String)
        private class CachedBeforeAggregate(val key: AggregateKey, val row: StoredAggregate, val bytes: Long)
        private class CachedBeforeClaim(val key: ClaimKey, val owner: DomainId)
        private val events = linkedMapOf<Long, Event>()
        private val originals = linkedMapOf<OperationId, CachedOriginal>()
        private val beforeAggregates = linkedMapOf<RowVersionKey, CachedBeforeAggregate>()
        private var beforeAggregateBytes = 0L
        private val beforeClaims = linkedMapOf<RowVersionKey, CachedBeforeClaim>()

        internal fun beforeAggregate(version: RuntimeHistoryRowVersionRowV2, key: AggregateKey): StoredAggregate? {
            val digest = version.afterDigest ?: return null
            val k = RowVersionKey(version.tableTag, version.sequence, version.ordinal, digest)
            val cached = beforeAggregates.remove(k) ?: return null
            if (cached.key == key) {
                beforeAggregates[k] = cached
                return cached.row
            }
            beforeAggregateBytes -= cached.bytes
            return null
        }

        internal fun rememberBeforeAggregate(version: RuntimeHistoryRowVersionRowV2, row: StoredAggregate) {
            val digest = version.afterDigest ?: return
            val size = row.payload.size.toLong() + 256L
            if (size > MAX_BEFORE_AGGREGATE_BYTES) return
            val k = RowVersionKey(version.tableTag, version.sequence, version.ordinal, digest)
            beforeAggregates.remove(k)?.let { beforeAggregateBytes -= it.bytes }
            while (beforeAggregates.isNotEmpty() &&
                (beforeAggregates.size >= MAX_BEFORE_AGGREGATES || size > MAX_BEFORE_AGGREGATE_BYTES - beforeAggregateBytes)
            ) {
                val oldestKey = beforeAggregates.keys.first()
                beforeAggregates.remove(oldestKey)?.let { beforeAggregateBytes -= it.bytes }
            }
            beforeAggregates[k] = CachedBeforeAggregate(row.key, row, size)
            beforeAggregateBytes += size
        }

        internal fun beforeClaim(version: RuntimeHistoryRowVersionRowV2, key: ClaimKey): DomainId? {
            val digest = version.afterDigest ?: return null
            val k = RowVersionKey(version.tableTag, version.sequence, version.ordinal, digest)
            val cached = beforeClaims.remove(k) ?: return null
            if (cached.key == key) {
                beforeClaims[k] = cached
                return cached.owner
            }
            return null
        }

        internal fun rememberBeforeClaim(version: RuntimeHistoryRowVersionRowV2, key: ClaimKey, owner: DomainId) {
            val digest = version.afterDigest ?: return
            val k = RowVersionKey(version.tableTag, version.sequence, version.ordinal, digest)
            beforeClaims.remove(k)
            while (beforeClaims.size >= MAX_BEFORE_CLAIMS) {
                beforeClaims.remove(beforeClaims.keys.first())
            }
            beforeClaims[k] = CachedBeforeClaim(key, owner)
        }

        internal fun event(witness: RuntimeHistorySelectedEventV2): Event? {
            val cached = events.remove(witness.header.sequence) ?: return null
            if (cached.digest == witness.digest && cached.header.sequence == witness.header.sequence &&
                cached.encodedBytes == witness.encodedBytes && cached.dependencies == null) {
                events[witness.header.sequence] = cached
                return cached.copyWithClonedKeys()
            }
            cached.mutations.forEach { it.key.fill(0) }
            return null
        }

        internal fun rememberEvent(event: Event): Boolean {
            if (event.dependencies != null || event.header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY) return false
            val seq = event.header.sequence
            val ownedCopy = event.copyWithClonedKeys()
            events.remove(seq)?.mutations?.forEach { it.key.fill(0) }
            while (events.size >= MAX_SHARED_EVENTS) {
                val oldestKey = events.keys.first()
                events.remove(oldestKey)?.mutations?.forEach { it.key.fill(0) }
            }
            events[seq] = ownedCopy
            return true
        }

        internal fun original(event: Event): RetainedOriginalV2? {
            val id = event.operationId ?: return null
            val cached = originals.remove(id) ?: return null
            if (cached.sequence == event.header.sequence && cached.digest == event.digest) {
                originals[id] = cached
                return cached.original
            }
            return null
        }

        internal fun rememberOriginal(event: Event, original: RetainedOriginalV2) {
            val id = event.operationId ?: return
            originals.remove(id)
            while (originals.size >= MAX_SHARED_ORIGINALS) {
                originals.remove(originals.keys.first())
            }
            originals[id] = CachedOriginal(event.header.sequence, event.digest, original)
        }

        internal fun clear() {
            events.values.forEach { event -> event.mutations.forEach { it.key.fill(0) } }
            events.clear()
            originals.clear()
            beforeAggregates.clear()
            beforeAggregateBytes = 0L
            beforeClaims.clear()
        }

        private companion object {
            const val MAX_SHARED_EVENTS = 128
            const val MAX_SHARED_ORIGINALS = 128
            const val MAX_BEFORE_AGGREGATES = 256
            const val MAX_BEFORE_AGGREGATE_BYTES = 4L * 1_024 * 1_024
            const val MAX_BEFORE_CLAIMS = 256
        }
    }
    private val operationId: OperationId get() = checkNotNull(requestedOperationId)
    private val native = frame.native.original.record
    private val coordinates = native.allocation.coordinates
    private val scope = coordinates.scope
    private val scopeKey = scope.storageKey()
    private val parent = frame.originalParent
    private val localEvents = linkedMapOf<Long, Event>()
    private val localByOperation = linkedMapOf<OperationId, Event>()
    private val localHistories = linkedMapOf<String, MutableList<RuntimeHistoryRowVersionRowV2>>()
    private var selectedLegacyReader: RoomClosedRejectedOriginalSources? = null
    private val events get() = selectedLegacyReader?.localEvents ?: localEvents
    private val byOperation get() = selectedLegacyReader?.localByOperation ?: localByOperation
    private val histories get() = selectedLegacyReader?.localHistories ?: localHistories
    private val originals = linkedMapOf<OperationId, RetainedOriginalV2>()
    private var retainedBytes = 0L
    private var traversedBytes = 0L
    private var versions = 0L
    private var chunks = 0L
    private var branch: BranchRow? = null
    private var legacyGraphCommandCut: Long? = null
    private var authenticatedLegacyCut: NativeHistoryRecordedHeadV2? = null
    // Bounded checkpoint selection. The settled native root selects only the requested
    // event, its parent header and the actual earlier versions and writers it depends on.
    private var checkpointSelection = false
    private val checkpointEvents = linkedMapOf<Long, Event>()
    private val checkpointVersions = mutableListOf<RuntimeHistoryRowVersionRowV2>()
    private var checkpointHeaderReads = 0L
    private var checkpointBodyReads = 0L
    private var checkpointVersionReads = 0L
    private var checkpointJournalReads = 0L
    private val checkpointRetired = mutableListOf<Event>()
    // A page outside the bounded as-of domain (its kind or namespace had a delete after
    // the cut) runs the existing complete traversal; a failed point proof never does.
    private var unsupportedPrefixPending = false
    private var unsupportedPrefixRequested: RetainedCommandEvidence? = null
    private var unsupportedPrefixRuns = 0L
    // Bounded as-of pages: kind/namespace spans plus the ordered parent-cut range.
    private var checkpointPages = 0L
    private var checkpointPageCandidates = 0L
    private var checkpointPagesOutOfDomain = 0L

    internal class Event(val header: RuntimeHistoryEventHeaderV2, val digest: PayloadDigest,
        val intent: NativeHistoryOriginalIntentV2, val command: RuntimeCommandAuthorizationEvidenceV1?,
        val approved: Boolean, val imported: RuntimeNativeOriginalImportEvidenceV1?,
        val mutations: List<RuntimeHistoryRowVersionRowV2>, val dependencies: List<List<String>>?,
        val versionsThrough: Long, val chunksThrough: Long, val encodedBytes: Long) {
        val operationId: OperationId? = intent.originalOperationId?.let { OperationId(it.value) }

        fun recordedHead(): NativeHistoryRecordedHeadV2 = NativeHistoryRecordedHeadV2(
            header.sequence, digest, header.installationGenesisDigest, header.commandEpoch, header.commandSequence,
            header.commandDigest, header.roleCommitment, header.recoveryCommitment)

        fun withDependencies(values: List<List<String>>) = Event(header, digest, intent, command, approved,
            imported, mutations, values, versionsThrough, chunksThrough, encodedBytes)

        fun copyWithClonedKeys(): Event = Event(header, digest, intent, command, approved,
            imported, mutations.map { it.copy(key = it.key.copyOf()) }, dependencies,
            versionsThrough, chunksThrough, encodedBytes)
    }

    /** Internal fixed selection only; neither requests nor captured DATA choose a profile. */
    private enum class Profile {
        FOOD_CHECK, FOOD_TABLE_ASSIGNMENT, FOOD_PAYMENT_ALREADY_APPLIED, FOOD_PAYMENT_VALUE_MISMATCH;

        val command: CommandKey get() = when (this) {
            FOOD_CHECK -> RuntimeHistoricalFoodCheckRejectionProfile.FOOD.command
            FOOD_TABLE_ASSIGNMENT -> RuntimeHistoricalConfigurationRejectionProfile.FOOD_TABLE_ASSIGNMENT.command
            FOOD_PAYMENT_ALREADY_APPLIED -> RuntimeHistoricalFoodPaymentRejectionProfile.ALREADY_APPLIED.command
            FOOD_PAYMENT_VALUE_MISMATCH -> RuntimeHistoricalFoodPaymentRejectionProfile.VALUE_OR_TENDER_MISMATCH.command
        }
        val rejectionCodes: Set<String> get() = when (this) {
            FOOD_CHECK -> RuntimeHistoricalFoodCheckRejectionProfile.FOOD.rejectionCodes
            FOOD_TABLE_ASSIGNMENT -> RuntimeHistoricalConfigurationRejectionProfile.FOOD_TABLE_ASSIGNMENT.rejectionCodes
            FOOD_PAYMENT_ALREADY_APPLIED -> setOf(RuntimeHistoricalFoodPaymentRejectionProfile.ALREADY_APPLIED.rejectionCode)
            FOOD_PAYMENT_VALUE_MISMATCH -> setOf(RuntimeHistoricalFoodPaymentRejectionProfile.VALUE_OR_TENDER_MISMATCH.rejectionCode)
        }
        fun matches(header: RuntimeHistoryEventHeaderV2, capture: RuntimeCommandAuthorizationEvidenceV1): Boolean = when (this) {
            FOOD_CHECK -> RuntimeHistoricalFoodCheckRejectionProfile.FOOD.matches(header, capture)
            FOOD_TABLE_ASSIGNMENT -> RuntimeHistoricalConfigurationRejectionProfile.FOOD_TABLE_ASSIGNMENT.matches(header, capture)
            FOOD_PAYMENT_ALREADY_APPLIED -> RuntimeHistoricalFoodPaymentRejectionProfile.ALREADY_APPLIED.matches(header, capture)
            FOOD_PAYMENT_VALUE_MISMATCH -> RuntimeHistoricalFoodPaymentRejectionProfile.VALUE_OR_TENDER_MISMATCH.matches(header, capture)
        }
        fun acceptsRejection(capture: RuntimeCommandAuthorizationEvidenceV1, code: String): Boolean = when (this) {
            FOOD_CHECK -> code in RuntimeHistoricalFoodCheckRejectionProfile.FOOD.rejectionCodes
            FOOD_TABLE_ASSIGNMENT -> RuntimeHistoricalConfigurationRejectionProfile.FOOD_TABLE_ASSIGNMENT.acceptsRejection(capture, code)
            FOOD_PAYMENT_ALREADY_APPLIED -> RuntimeHistoricalFoodPaymentRejectionProfile.ALREADY_APPLIED.acceptsRejection(code)
            FOOD_PAYMENT_VALUE_MISMATCH -> RuntimeHistoricalFoodPaymentRejectionProfile.VALUE_OR_TENDER_MISMATCH.acceptsRejection(code)
        }
        fun markerFields(header: RuntimeHistoryEventHeaderV2, capture: RuntimeCommandAuthorizationEvidenceV1): List<String>? = when (this) {
            FOOD_CHECK -> RuntimeHistoricalFoodCheckRejectionProfile.FOOD.markerFields(header, capture)
            FOOD_TABLE_ASSIGNMENT -> null // Table originals have no FOOD marker or new persisted marker.
            FOOD_PAYMENT_ALREADY_APPLIED, FOOD_PAYMENT_VALUE_MISMATCH -> null // No FOOD-check marker.
        }
    }

    private class Cut(val evidence: RetainedCommandEvidence, val requirement: AuthorizationRequirement,
        val orderKey: AggregateKey, val beforeOrder: RuntimeNativeLiteralAggregateSource?,
        val beforeOrderClaimOwnerId: DomainId?, val orderPresent: Boolean,
        val aggregateSources: List<RuntimeNativeLiteralAggregateSource>, val claimSources: List<RuntimeNativeLiteralClaimSource>,
        val absentAggregates: Set<AggregateKey>, val absentClaims: Set<ClaimKey>)

    private class ObservationCut(val evidence: RetainedCommandEvidence, val requirement: AuthorizationRequirement,
        val resources: List<NativeHistoryOriginalResourceV2>,
        val aggregateSources: List<RuntimeNativeLiteralAggregateSource>, val claimSources: List<RuntimeNativeLiteralClaimSource>,
        val absentAggregates: Set<AggregateKey>, val absentClaims: Set<ClaimKey>)

    suspend fun readFoodCheck(): RuntimeHistoricalFoodCheckRejectedSources? = readSelected(Profile.FOOD_CHECK)?.let { cut ->
        RuntimeHistoricalFoodCheckRejectedSources(cut.evidence, cut.requirement, cut.orderKey, cut.beforeOrder,
            cut.beforeOrderClaimOwnerId, if (cut.orderPresent) RuntimeHistoricalFoodCheckBeforeOrderState.PRESENT
                else RuntimeHistoricalFoodCheckBeforeOrderState.ABSENT,
            cut.aggregateSources, cut.claimSources, cut.absentAggregates, cut.absentClaims)
    }

    suspend fun readFoodTableAssignment(): RuntimeHistoricalFoodTableAssignmentRejectedSources? = readSelected(Profile.FOOD_TABLE_ASSIGNMENT)?.let { cut ->
        RuntimeHistoricalFoodTableAssignmentRejectedSources(cut.evidence, cut.requirement, cut.orderKey, cut.beforeOrder,
            cut.beforeOrderClaimOwnerId, if (cut.orderPresent) RuntimeHistoricalFoodTableAssignmentBeforeOrderState.PRESENT
                else RuntimeHistoricalFoodTableAssignmentBeforeOrderState.ABSENT,
            cut.aggregateSources, cut.claimSources, cut.absentAggregates, cut.absentClaims)
    }

    suspend fun readFoodPaymentAlreadyApplied(): RuntimeHistoricalFoodPaymentAlreadyAppliedSources? {
        val cut = readObserved(Profile.FOOD_PAYMENT_ALREADY_APPLIED) ?: return null
        val target = checkNotNull(cut.requirement.binding).documentId
        val key = AggregateKey(RuntimeHistoricalFoodPaymentAlreadyAppliedSources.APPLICATION_KIND, target)
        // The recording target selects only its observed application, never an ORDER.
        // Missing or contradictory observations do not manufacture an application cut.
        val before = cut.aggregateSources.singleOrNull { it.row.key == key } ?: return null
        historyShapeV2(before.row.schema == RuntimeHistoricalFoodPaymentAlreadyAppliedSources.APPLICATION_SCHEMA &&
            before.row.revision == Revision(2))
        val applied = (before.original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        historyShapeV2(applied.committed && applied.nativeOriginalProvenance == null &&
            applied.command in RuntimeHistoricalFoodPaymentAlreadyAppliedSources.APPLICATION_WRITER_COMMANDS &&
            applied.sequence.value < cut.evidence.sequence.value)
        return RuntimeHistoricalFoodPaymentAlreadyAppliedSources(cut.evidence, cut.requirement, cut.resources,
            before, cut.aggregateSources, cut.claimSources, cut.absentAggregates, cut.absentClaims)
    }

    suspend fun readFoodPaymentValueMismatch(): RuntimeHistoricalFoodPaymentValueMismatchSources? {
        val cut = readObserved(Profile.FOOD_PAYMENT_VALUE_MISMATCH) ?: return null
        val key = AggregateKey(RuntimeHistoricalFoodPaymentValueMismatchSources.APPLICATION_KIND,
            checkNotNull(cut.requirement.binding).documentId)
        val before = cut.aggregateSources.singleOrNull { it.row.key == key } ?: return null
        historyShapeV2(before.row.schema == RuntimeHistoricalFoodPaymentValueMismatchSources.APPLICATION_SCHEMA &&
            before.row.revision == Revision(1))
        val raw = (before.original as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        historyShapeV2(raw.committed && raw.nativeOriginalProvenance != null &&
            raw.command == RuntimeHistoricalFoodPaymentRejectionProfile.VALUE_OR_TENDER_MISMATCH.command &&
            raw.sequence.value < cut.evidence.sequence.value)
        return RuntimeHistoricalFoodPaymentValueMismatchSources(cut.evidence, cut.requirement, cut.resources,
            before, cut.aggregateSources, cut.claimSources, cut.absentAggregates, cut.absentClaims)
    }

    private suspend fun readSelected(profile: Profile): Cut? {
        val cut = readObserved(profile) ?: return null
        val orderKey = AggregateKey(ORDER_KIND, checkNotNull(cut.requirement.binding).documentId)
        val orderClaim = ClaimKey(FOOD_IDENTITY, "$ORDER_KIND/${orderKey.id.value}")
        // These two fixed ORDER profiles require genuine actual observations. Requested
        // revision never selects their native cut; payment uses its separate application cut.
        val beforeOrder = cut.aggregateSources.singleOrNull { it.row.key == orderKey }
        val beforeClaim = cut.claimSources.singleOrNull { it.key == orderClaim }
        val orderPresent = if (beforeOrder == null) {
            historyShapeV2(orderKey in cut.absentAggregates && orderClaim in cut.absentClaims && beforeClaim == null)
            false
        } else {
            historyShapeV2(beforeClaim?.ownerId == orderKey.id)
            true
        }
        return Cut(cut.evidence, cut.requirement, orderKey, beforeOrder, beforeClaim?.ownerId, orderPresent,
            cut.aggregateSources, cut.claimSources, cut.absentAggregates, cut.absentClaims)
    }

    private suspend fun readObserved(profile: Profile): ObservationCut? {
        frame.requireClosedRejectedSourceRead(caller)
        // Fixed metadata/chunk reads and their defensive framing copies are bounded
        // independently of the retained literal sources. Charge before any such read.
        reserve(4L * RuntimeHistoryProfileV2.MAX_HEADER_BYTES +
            4L * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES + 8_192L)
        val requested = (caller.originalForKernel(operationId) as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (requested.command != profile.command || requested.committed ||
            requested.nativeOriginalProvenance != null || requested.scope != scope ||
            requested.assignmentId != coordinates.assignmentId || requested.authorityEpoch.value != parent.commandEpoch ||
            requested.code !in profile.rejectionCodes) return null
        reserve(requested.normalized.size.toLong() + requested.result.size)
        authenticateHistory(requested)
        val selected = byOperation[operationId] ?: return null
        val capture = selected.command ?: return null
        if (selected.approved || selected.imported != null || !profile.matches(selected.header, capture) ||
            !profile.acceptsRejection(capture, requested.code) || selected.dependencies == null) return null
        val marker = profile.markerFields(selected.header, capture)
        if (marker != null) {
            if (selected.dependencies.none { it.firstOrNull() == RuntimeHistoricalFoodCheckRejectionProfile.MARKER }) return null
            historyShapeV2(selected.dependencies.count { it.firstOrNull() == RuntimeHistoricalFoodCheckRejectionProfile.MARKER } == 1 &&
                selected.dependencies.single { it.firstOrNull() == RuntimeHistoricalFoodCheckRejectionProfile.MARKER } == marker)
        }
        val retained = (readOriginal(selected) as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        historyShapeV2(retained.operationId == requested.operationId && retained.journalHash == requested.journalHash &&
            retained.result == requested.result && retained.normalized == requested.normalized &&
            retained.resultHash == requested.resultHash && retained.sequence == requested.sequence &&
            retained.semanticDigest == requested.semanticDigest && retained.originalActorId == requested.originalActorId &&
            retained.authenticationId == capture.authorization.sessionId && retained.policyRevision == capture.authorization.policyRevision &&
            capture.authorization.deviceId == coordinates.deviceId && !retained.committed &&
            retained.command == profile.command && retained.code in profile.rejectionCodes && profile.acceptsRejection(capture, retained.code) &&
            retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() && retained.jobs.isEmpty() &&
            retained.nativeOriginalProvenance == null && native.finalDeadlineDecisionAt(selected.header.sequence) == null &&
            native.protectedFinalDecisionAt(selected.header.sequence) == null &&
            native.businessPublicationObservationAt(selected.header.sequence) == null)
        requireRefusalMutations(selected, retained)

        return observedSources(selected, capture, retained, marker)
    }

    /** A separate finite financial selection. Success and rejection have their own actual
     * capture purpose/count; no five-mutation refusal shape is reused for a successful Apply.
     * This authenticates source DATA, never business validity or current employee authority. */
    suspend fun readFinancial(): RuntimeHistoricalFinancialSources? {
        frame.requireClosedRejectedSourceRead(caller)
        val requested = financialRequest() ?: return sourceSelectionUnavailable()
        // No history prefix: the settled checkpoint selects this exact original event.
        val selected = checkpointSelectedOriginal(requested) ?: return sourceSelectionUnavailable()
        return financialSources(requested, selected)
    }

    private suspend fun financialRequest(): RetainedCommandEvidence? {
        reserve(4L * RuntimeHistoryProfileV2.MAX_HEADER_BYTES +
            4L * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES + 8_192L)
        val requested = (caller.originalForKernel(operationId) as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (requested.command !in RuntimeHistoricalFinancialSources.commands || requested.nativeOriginalProvenance != null ||
            requested.scope != scope || requested.assignmentId != coordinates.assignmentId ||
            requested.authorityEpoch.value != parent.commandEpoch) return null
        reserve(requested.normalized.size.toLong() + requested.result.size)
        return requested
    }

    private class AuthenticatedFinancialOriginal(
        val capture: RuntimeCommandAuthorizationEvidenceV1,
        val retained: RetainedCommandEvidence,
        val deadline: UtcInstant?,
    )

    private sealed interface RecordedBeforeAggregate {
        object Absent : RecordedBeforeAggregate
        class CrossEpochOrAssignment(val row: StoredAggregate) : RecordedBeforeAggregate
        class SameLineage(val source: RuntimeNativeLiteralAggregateSource) : RecordedBeforeAggregate
    }

    private sealed interface RecordedBeforeClaim {
        object Absent : RecordedBeforeClaim
        class CrossEpochOrAssignment(val ownerId: DomainId) : RecordedBeforeClaim
        class SameLineage(val source: RuntimeNativeLiteralClaimSource) : RecordedBeforeClaim
    }

    private suspend fun authenticateFinancialOriginal(requested: RetainedCommandEvidence,
        selected: Event): AuthenticatedFinancialOriginal? {
        val capture = selected.command ?: return null
        val retained = (readOriginal(selected) as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (selected.approved || selected.imported != null || selected.dependencies == null) return null
        historyShapeV2(retained.operationId == requested.operationId && retained.scope == requested.scope &&
            retained.command == requested.command && retained.originalActorId == requested.originalActorId &&
            retained.semanticDigest == requested.semanticDigest && retained.normalized == requested.normalized &&
            retained.result == requested.result && retained.resultHash == requested.resultHash &&
            retained.journalHash == requested.journalHash && retained.sequence == requested.sequence &&
            retained.authorityEpoch == requested.authorityEpoch && retained.assignmentId == requested.assignmentId &&
            retained.committed == requested.committed && retained.code == requested.code && retained.nativeOriginalProvenance == null &&
            capture.commandName == retained.command.name && capture.commandVersion == retained.command.version &&
            capture.operationId.value == retained.operationId.value && capture.semanticDigest == retained.semanticDigest &&
            capture.authorization.scope == scope && capture.authorization.actorId == retained.originalActorId &&
            capture.authorization.sessionId == retained.authenticationId && capture.authorization.policyRevision == retained.policyRevision &&
            capture.capturedChanges == selected.header.changeCount && capture.purposeTag == selected.header.purpose.tag &&
            selected.header.purpose == (if (retained.committed) RuntimeWritePurposeV2.COMMAND_APPLY else RuntimeWritePurposeV2.COMMAND_REJECT) &&
            capture.requirement.value().binding?.operationId == retained.operationId &&
            capture.requirement.value().binding?.payloadDigest == retained.semanticDigest)
        requireFinancialMutations(selected, retained)
        val deadline = native.finalDeadlineDecisionAt(selected.header.sequence)?.let { value ->
            val header = selected.header
            val bytes = SelfOwnedNativeHistoryWireV2.encodeIntent(selected.intent)
            val intentDigest = try { sha256(bytes) } finally { bytes.fill(0) }
            historyShapeV2(retained.committed && value.scope == scope && value.originalAllocationDigest == header.originalAllocationDigest &&
                value.child == NativeHistoryRecordedHeadV2(header.sequence, selected.digest, header.installationGenesisDigest,
                    header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment) &&
                value.originalIntentDigest == intentDigest && value.declaration.originalRequestId.value == retained.operationId.value &&
                value.declaration.originalOperationId.value == retained.operationId.value &&
                value.declaration.originalRequestDigest == retained.semanticDigest && value.finalWall < value.declaration.mustCommitBefore)
            value.declaration.mustCommitBefore
        }
        return AuthenticatedFinancialOriginal(capture, retained, deadline)
    }

    private suspend fun financialSources(requested: RetainedCommandEvidence,
        selected: Event): RuntimeHistoricalFinancialSources? {
        val authenticated = authenticateFinancialOriginal(requested, selected) ?: return sourceSelectionUnavailable()
        val cut = observedSources(selected, authenticated.capture, authenticated.retained, null)
        return RuntimeHistoricalFinancialSources(cut.evidence, cut.requirement, cut.aggregateSources,
            cut.claimSources, cut.absentAggregates, cut.absentClaims, authenticated.deadline,
            checkpointAuthenticated = checkpointSelection && frame.rootedBusinessReads)
    }

    suspend fun readRecordedPaymentStock(expected: RetainedCommandEvidence,
        stockProducers: Map<AggregateKey, StreamedProducerIdentityV2>,
        interactiveStart: RecordedStartStockWritersV1? = null): RetainedCommandEvidence? {
        frame.requireClosedRejectedSourceRead(caller)
        historyShapeV2(expected.operationId == operationId && expected.scope == scope &&
            expected.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command && expected.committed &&
            expected.nativeOriginalProvenance == null)
        if (expected.assignmentId != coordinates.assignmentId ||
            expected.authorityEpoch.value != parent.commandEpoch) return null
        val requested = financialRequest() ?: unavailable()
        historyShapeV2(requested.command == expected.command && requested.journalHash == expected.journalHash)
        val selected = checkpointSelectedOriginal(requested) ?: unavailable()
        // Approved originals have a different authenticated capsule. Their established
        // qualification remains live. Failure on the ordinary capsule is always a failure.
        if (selected.approved) return null
        val authenticated = authenticateFinancialOriginal(requested, selected) ?: unavailable()
        val retained = authenticated.retained
        if (!verifyRecordedPaymentStockCut(selected, authenticated.capture, retained, stockProducers, interactiveStart)) return null
        frame.requireClosedRejectedSourceRead(caller)
        return retained
    }

    /** Single-pass verification of both the payment Start's native dependency cut and its
     * literal StockReadEvidenceV1 point observations against the settled BEFORE cut.
     * Every point proof and same-lineage streamed write fails closed on mismatch or damage;
     * returns false (fallback to existing stock qualification) only when every checked proof
     * succeeds and at least one verified earlier COMMAND_APPLY writer belongs to a prior
     * command epoch or different assignment. */
    private suspend fun verifyRecordedPaymentStockCut(
        selected: Event,
        capture: RuntimeCommandAuthorizationEvidenceV1,
        retained: RetainedCommandEvidence,
        stockProducers: Map<AggregateKey, StreamedProducerIdentityV2>,
        interactiveStart: RecordedStartStockWritersV1?,
    ): Boolean {
        historyShapeV2(retained.command == NativeOriginalDomain.RETAIL_PAYMENT_V3.command && retained.committed)
        val captured = StockReadEvidenceV1.read(retained) ?: unavailable()
        historyShapeV2(captured.scope == scope)
        val aggregateCache = linkedMapOf<AggregateKey, RecordedBeforeAggregate>()
        val claimCache = linkedMapOf<ClaimKey, RecordedBeforeClaim>()
        val futureOperations = linkedSetOf<OperationId>()
        var commandSeen = false
        var unsupportedEarlierWriter = false

        suspend fun aggregateAtCut(key: AggregateKey): RecordedBeforeAggregate {
            val resolved = aggregateCache[key] ?: recordedPaymentAggregateBefore(selected, key).also {
                aggregateCache[key] = it
            }
            if (resolved is RecordedBeforeAggregate.CrossEpochOrAssignment) unsupportedEarlierWriter = true
            return resolved
        }

        suspend fun claimAtCut(key: ClaimKey): RecordedBeforeClaim {
            val resolved = claimCache[key] ?: recordedPaymentClaimBefore(selected, key).also {
                claimCache[key] = it
            }
            if (resolved is RecordedBeforeClaim.CrossEpochOrAssignment) unsupportedEarlierWriter = true
            return resolved
        }

        for (observation in checkNotNull(selected.dependencies)) {
            currentCoroutineContext().ensureActive()
            when (observation.firstOrNull()) {
                "aggregate" -> {
                    historyShapeV2(observation.size == 6)
                    val key = AggregateKey(observation[1], DomainId(observation[2]))
                    val row = when (val resolved = aggregateAtCut(key)) {
                        RecordedBeforeAggregate.Absent -> null
                        is RecordedBeforeAggregate.CrossEpochOrAssignment -> resolved.row
                        is RecordedBeforeAggregate.SameLineage -> resolved.source.row
                    }
                    historyShapeV2(observation[3] == (row?.revision?.value?.toString() ?: "absent") &&
                        observation[4] == (row?.schema ?: "") && observation[5] == (row?.digest?.value ?: ""))
                }
                "claim" -> {
                    historyShapeV2(observation.size == 4)
                    val key = ClaimKey(observation[1], observation[2])
                    val owner = when (val resolved = claimAtCut(key)) {
                        RecordedBeforeClaim.Absent -> null
                        is RecordedBeforeClaim.CrossEpochOrAssignment -> resolved.ownerId
                        is RecordedBeforeClaim.SameLineage -> resolved.source.ownerId
                    }
                    historyShapeV2(observation[3] == (owner?.value ?: "absent"))
                }
                "command" -> {
                    val auth = capture.authorization
                    historyShapeV2(!commandSeen && observation == listOf("command", capture.commandName,
                        capture.commandVersion.toString(), auth.actorId.value, auth.sessionId.value, auth.deviceId.value,
                        auth.sessionId.value, auth.generation.value.toString(), capture.semanticDigest.value))
                    commandSeen = true
                }
                "future-operation-absence" -> historyShapeV2(futureOperations.add(
                    requireFutureOperationAbsence(selected, capture, retained, observation)))
                else -> unavailable()
            }
        }
        val reservations = retained.aggregateWrites.filter { it.key.kind == ReservedOperations.KIND }
            .map { OperationId(it.key.id.value) }.toSet()
        historyShapeV2(commandSeen && futureOperations == reservations)

        val stockKeys = mutableSetOf<AggregateKey>()
        for (observation in captured.sources) {
            currentCoroutineContext().ensureActive()
            when (observation) {
                is StreamedSourceObservationV2.Current -> {
                    val resolved = aggregateAtCut(observation.key)
                    val row = when (resolved) {
                        RecordedBeforeAggregate.Absent -> unavailable()
                        is RecordedBeforeAggregate.CrossEpochOrAssignment -> resolved.row
                        is RecordedBeforeAggregate.SameLineage -> resolved.source.row
                    }
                    historyShapeV2(row.revision == observation.generation && row.schema == observation.schema &&
                        row.digest == observation.payloadHash && row.payload == observation.payload)
                    if (row.key.kind in StockRelationalKindsV2.all) {
                        historyShapeV2(stockKeys.add(row.key))
                        when (resolved) {
                            is RecordedBeforeAggregate.SameLineage -> {
                                val producer = (resolved.source.original as? RetainedOriginalV2.Streamed)?.evidence
                                    ?.identity?.producer ?: unavailable()
                                historyShapeV2(stockProducers[row.key] == producer)
                            }
                            is RecordedBeforeAggregate.CrossEpochOrAssignment ->
                                historyShapeV2(row.key in stockProducers)
                            RecordedBeforeAggregate.Absent -> unavailable()
                        }
                    }
                }
                is StreamedSourceObservationV2.Claim -> {
                    val owner = when (val resolved = claimAtCut(observation.key)) {
                        RecordedBeforeClaim.Absent -> null
                        is RecordedBeforeClaim.CrossEpochOrAssignment -> resolved.ownerId
                        is RecordedBeforeClaim.SameLineage -> resolved.source.ownerId
                    }
                    historyShapeV2(owner == observation.ownerId)
                }
                is StreamedSourceObservationV2.CurrentAbsent -> {
                    val cached = aggregateCache[observation.key]
                    if (cached != null) historyShapeV2(cached === RecordedBeforeAggregate.Absent)
                    else {
                        val packedKey = physicalKey(RuntimeHistoryTableV2.AGGREGATE, scopeKey,
                            observation.key.kind, observation.key.id.value)
                        val version = try { beforeVersion(RuntimeHistoryTableV2.AGGREGATE, packedKey, selected.header.sequence) }
                            finally { packedKey.fill(0) }
                        historyShapeV2(version == null)
                        aggregateCache[observation.key] = RecordedBeforeAggregate.Absent
                    }
                }
                is StreamedSourceObservationV2.StockMember, is StreamedSourceObservationV2.StockRange -> Unit
                else -> unavailable()
            }
        }
        historyShapeV2(stockKeys.isNotEmpty() && stockKeys == stockProducers.keys)

        val sameLineageAggregates = aggregateCache.values.filterIsInstance<RecordedBeforeAggregate.SameLineage>().map { it.source }
        val sameLineageClaims = claimCache.values.filterIsInstance<RecordedBeforeClaim.SameLineage>().map { it.source }
        requireSelectedStreamedObservations(sameLineageAggregates, sameLineageClaims)
        if (unsupportedEarlierWriter) return false
        if (interactiveStart == null) return true
        return recordedInteractiveStockWriters(aggregateCache, stockKeys, interactiveStart)
    }

    /** The traced Start uses the selected current stock writers. A direct receiving or RETURN
     * writer also proves its consumed point observations at its own committed boundary.
     * Unsupported writer shapes keep the full typed walk. */
    private suspend fun recordedInteractiveStockWriters(aggregateCache: Map<AggregateKey, RecordedBeforeAggregate>,
        stockKeys: Set<AggregateKey>, stockWriters: RecordedStartStockWritersV1): Boolean {
        val counts = if (retainedOriginalReadProfileEnabled()) linkedMapOf<String, Int>() else null
        val describedWriters = mutableMapOf<Long, CommandKey>()
        var eligible = true
        for (key in stockKeys) {
            currentCoroutineContext().ensureActive()
            val source = (aggregateCache[key] as? RecordedBeforeAggregate.SameLineage)?.source
            val writer = (source?.original as? RetainedOriginalV2.Streamed)?.evidence
            val command = writer?.identity?.producer?.command
            val stockShape = if (command == StockStreamingCommandsV2.STOCK && writer != null)
                stockWriters.classify(writer) else null
            val decision = when {
                source == null || writer == null -> "unsupported_writer"
                command == StockStreamingCommandsV2.COLLECTION || stockShape == RecordedStartStockWriterV1.OPENING -> "recorded"
                stockShape == RecordedStartStockWriterV1.UNSUPPORTED -> "stock_shape_fallback"
                command == StockStreamingCommandsV2.RETURN || stockShape == RecordedStartStockWriterV1.DIRECT_RECEIVING -> {
                    val writerCommand = checkNotNull(command)
                    val sequence = source.writerHistorySequence
                    val receiving = stockShape == RecordedStartStockWriterV1.DIRECT_RECEIVING
                    when {
                        sequence in describedWriters -> if (receiving) "receiving_descriptor_reused" else "descriptor_reused"
                        verifyRecordedStockWriterSources(writer, sequence, writerCommand) -> {
                            describedWriters[sequence] = writerCommand
                            if (receiving) "receiving_descriptor" else "descriptor"
                        }
                        else -> "descriptor_fallback"
                    }
                }
                else -> "unsupported_command"
            }
            if (counts != null) {
                val label = "kind=${key.kind} command=${command?.let { "${it.name}/${it.version}" } ?: "none"} decision=$decision"
                counts[label] = (counts[label] ?: 0) + 1
            }
            if (decision == "unsupported_writer" || decision == "unsupported_command" || decision == "descriptor_fallback" ||
                decision == "stock_shape_fallback") {
                eligible = false
                break
            }
        }
        if (counts != null) try {
            for ((label, count) in counts) reportRetainedOriginalReadProfile("POS_INTERACTIVE_START_GATE $label count=$count")
            val returns = describedWriters.values.count { it == StockStreamingCommandsV2.RETURN }
            reportRetainedOriginalReadProfile("POS_INTERACTIVE_START_GATE_RESULT eligible=$eligible rows=${stockKeys.size} " +
                "return_writers=$returns receiving_writers=${describedWriters.size - returns}")
        } catch (_: Throwable) { /* Profiling cannot select which proof authorizes. */ }
        return eligible
    }

    /** Compare the writer's retained point observations to its authenticated BEFORE cut.
     * Range members belong to the writer's committed stock plan. Coverage of that plan and
     * the historical typed re-evaluation of its sources remain in the full audit. A damaged
     * supported point proof fails closed. Authenticated cross-lineage and other unsupported
     * inputs keep the original walk. */
    private suspend fun verifyRecordedStockWriterSources(writer: RetainedStreamedCommand,
        writerHistorySequence: Long, expectedCommand: CommandKey): Boolean {
        val event = checkpointEvents[writerHistorySequence] ?: unavailable()
        historyShapeV2(event.header.sequence == writerHistorySequence &&
            event.header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
            event.operationId == writer.identity.producer.operationId &&
            writer.identity.producer.command == expectedCommand && writer.identity.scope == scope)
        if (expectedCommand == StockStreamingCommandsV2.STOCK) {
            val authorization = event.command ?: return false
            if (event.approved || authorization.actionApprovalId != null) return false
            historyShapeV2(authorization.requirement.action == SecurityAction.INVENTORY_ADJUST &&
                authorization.requirement.verb == PermissionVerb.PERFORM)
        }
        val observations = mutableListOf<StreamedSourceObservationV2>()
        var reserved = 0L
        try {
            var outside = false
            writer.frames { frame ->
                if (frame !is RetainedCommandFrameV2.Source) return@frames
                when (val observation = frame.value) {
                    is StreamedSourceObservationV2.Aggregate -> {
                        val bytes = observation.payload.size.toLong() * 2L + 512L
                        reserve(bytes); reserved += bytes
                        observations += observation
                    }
                    is StreamedSourceObservationV2.Current -> {
                        val bytes = observation.payload.size.toLong() * 2L + 512L
                        reserve(bytes); reserved += bytes
                        observations += observation
                    }
                    is StreamedSourceObservationV2.CurrentAbsent, is StreamedSourceObservationV2.Claim -> {
                        reserve(256L); reserved += 256L
                        observations += observation
                    }
                    is StreamedSourceObservationV2.StockRange, is StreamedSourceObservationV2.StockMember -> Unit
                    else -> outside = true
                }
            }
            if (outside) return false
            val aggregates = linkedMapOf<AggregateKey, RecordedBeforeAggregate>()
            val claims = linkedMapOf<ClaimKey, RecordedBeforeClaim>()
            val seenAggregates = mutableMapOf<AggregateKey, StreamedSourceObservationV2>()
            val seenClaims = mutableMapOf<ClaimKey, StreamedSourceObservationV2>()
            for (observation in observations) {
                currentCoroutineContext().ensureActive()
                // An identical repeated observation is checked once; a different observation
                // of the same key is outside this descriptor and keeps the original walk.
                val previous = when (observation) {
                    is StreamedSourceObservationV2.Claim -> seenClaims.put(observation.key, observation)
                    is StreamedSourceObservationV2.Aggregate -> seenAggregates.put(observation.key, observation)
                    is StreamedSourceObservationV2.Current -> seenAggregates.put(observation.key, observation)
                    is StreamedSourceObservationV2.CurrentAbsent -> seenAggregates.put(observation.key, observation)
                    else -> unavailable()
                }
                if (previous != null) {
                    if (previous == observation) continue
                    return false
                }
                when (observation) {
                    is StreamedSourceObservationV2.Aggregate -> {
                        val resolved = recordedPaymentAggregateBefore(event, observation.key)
                        aggregates[observation.key] = resolved
                        val source = when (resolved) {
                            RecordedBeforeAggregate.Absent -> unavailable()
                            is RecordedBeforeAggregate.CrossEpochOrAssignment -> return false
                            is RecordedBeforeAggregate.SameLineage -> resolved.source
                        }
                        val row = source.row
                        historyShapeV2(row.revision == observation.generation && row.schema == observation.schema &&
                            row.digest == observation.payloadHash && row.payload == observation.payload)
                        val producer = when (val original = source.original) {
                            is RetainedOriginalV2.Streamed -> original.evidence.identity.producer
                            is RetainedOriginalV2.Legacy -> original.evidence.let {
                                historyShapeV2(it.committed && it.scope == scope)
                                StreamedProducerIdentityV2(it.operationId, it.command, it.originalActorId, it.semanticDigest)
                            }
                        }
                        historyShapeV2(producer == observation.producer)
                    }
                    is StreamedSourceObservationV2.Current -> {
                        val resolved = recordedPaymentAggregateBefore(event, observation.key)
                        aggregates[observation.key] = resolved
                        val row = when (resolved) {
                            RecordedBeforeAggregate.Absent -> unavailable()
                            is RecordedBeforeAggregate.CrossEpochOrAssignment -> return false
                            is RecordedBeforeAggregate.SameLineage -> resolved.source.row
                        }
                        historyShapeV2(row.revision == observation.generation && row.schema == observation.schema &&
                            row.digest == observation.payloadHash && row.payload == observation.payload)
                    }
                    is StreamedSourceObservationV2.CurrentAbsent -> {
                        val packedKey = physicalKey(RuntimeHistoryTableV2.AGGREGATE, scopeKey,
                            observation.key.kind, observation.key.id.value)
                        val version = try { beforeVersion(RuntimeHistoryTableV2.AGGREGATE, packedKey, event.header.sequence) }
                            finally { packedKey.fill(0) }
                        historyShapeV2(version == null)
                        aggregates[observation.key] = RecordedBeforeAggregate.Absent
                    }
                    is StreamedSourceObservationV2.Claim -> {
                        val resolved = recordedPaymentClaimBefore(event, observation.key)
                        claims[observation.key] = resolved
                        val owner = when (resolved) {
                            RecordedBeforeClaim.Absent -> null
                            is RecordedBeforeClaim.CrossEpochOrAssignment -> return false
                            is RecordedBeforeClaim.SameLineage -> resolved.source.ownerId
                        }
                        historyShapeV2(owner == observation.ownerId)
                    }
                    else -> unavailable()
                }
            }
            requireSelectedStreamedObservations(
                aggregates.values.filterIsInstance<RecordedBeforeAggregate.SameLineage>().map { it.source },
                claims.values.filterIsInstance<RecordedBeforeClaim.SameLineage>().map { it.source })
            return true
        } finally { release(reserved) }
    }

    private suspend fun recordedPaymentAggregateBefore(event: Event, key: AggregateKey): RecordedBeforeAggregate {
        val packedKey = physicalKey(RuntimeHistoryTableV2.AGGREGATE, scopeKey, key.kind, key.id.value)
        val version = try { beforeVersion(RuntimeHistoryTableV2.AGGREGATE, packedKey, event.header.sequence) } finally { packedKey.fill(0) }
            ?: return RecordedBeforeAggregate.Absent
        val row = sharedRecordedPaymentCache?.beforeAggregate(version, key)?.also { cached ->
            reserve(cached.payload.size.toLong() * 2L + 512L)
        } ?: withAfter(version) { value ->
            val aggregate = value.aggregate()
            try { historyShapeV2(aggregate.scope == scopeKey && aggregate.kind == key.kind && aggregate.id == key.id.value &&
                aggregate.payloadHash == sha256(aggregate.payload).value)
                reserve(aggregate.payload.size.toLong() * 2L + 512L)
                StoredAggregate(key, Revision(aggregate.revision), aggregate.schema, StoredBytes(aggregate.payload), PayloadDigest(aggregate.payloadHash))
            } finally { aggregate.payload.fill(0) }
        }.also { loaded ->
            sharedRecordedPaymentCache?.rememberBeforeAggregate(version, loaded)
        }
        val writer = recordedPaymentEarlierWriter(event, version)
            ?: return RecordedBeforeAggregate.CrossEpochOrAssignment(row)
        val original = readOriginal(writer)
        if (original is RetainedOriginalV2.Streamed)
            return RecordedBeforeAggregate.SameLineage(RuntimeNativeLiteralAggregateSource(row, original, writer.header.sequence))
        var matched = 0
        val legacy = (original as RetainedOriginalV2.Legacy).evidence
        historyShapeV2(legacy.committed)
        for (write in legacy.aggregateWrites) {
            if (write.key != key) continue
            historyShapeV2(write.storageGeneration == row.revision && write.schema == row.schema &&
                write.payload == row.payload && write.payloadDigest == row.digest)
            matched++
        }
        historyShapeV2(matched == 1)
        return RecordedBeforeAggregate.SameLineage(RuntimeNativeLiteralAggregateSource(row, original, writer.header.sequence))
    }

    private suspend fun recordedPaymentClaimBefore(event: Event, key: ClaimKey): RecordedBeforeClaim {
        val packedKey = physicalKey(RuntimeHistoryTableV2.CLAIM, scopeKey, key.namespace, key.key)
        val version = try { beforeVersion(RuntimeHistoryTableV2.CLAIM, packedKey, event.header.sequence) } finally { packedKey.fill(0) }
            ?: return RecordedBeforeClaim.Absent
        val owner = sharedRecordedPaymentCache?.beforeClaim(version, key) ?: withAfter(version) { value ->
            val claim = value.claim()
            historyShapeV2(claim.scope == scopeKey && claim.namespace == key.namespace && claim.key == key.key)
            DomainId(claim.ownerId)
        }.also { loaded ->
            sharedRecordedPaymentCache?.rememberBeforeClaim(version, key, loaded)
        }
        val writer = recordedPaymentEarlierWriter(event, version)
            ?: return RecordedBeforeClaim.CrossEpochOrAssignment(owner)
        val original = readOriginal(writer)
        if (original is RetainedOriginalV2.Streamed)
            return RecordedBeforeClaim.SameLineage(RuntimeNativeLiteralClaimSource(key, owner, original, writer.header.sequence))
        var matched = 0
        val legacy = (original as RetainedOriginalV2.Legacy).evidence
        historyShapeV2(legacy.committed)
        for (change in legacy.claimChanges) {
            if (change.key != key) continue
            historyShapeV2(change.action == RetainedClaimAction.ACQUIRE && change.ownerId == owner)
            matched++
        }
        historyShapeV2(matched == 1)
        return RecordedBeforeClaim.SameLineage(RuntimeNativeLiteralClaimSource(key, owner, original, writer.header.sequence))
    }

    /** Checkpoint writer lookup scoped to recorded-payment stock cuts only.
     * Existing financialSources/earlierWriter callers remain strictly unchanged. */
    private suspend fun recordedPaymentEarlierWriter(event: Event,
        version: RuntimeHistoryRowVersionRowV2): Event? {
        historyShapeV2(checkpointSelection)
        checkpointHeaderReads++
        val witness = frame.checkpointEvent(caller, version.sequence)
        val header = witness.header
        historyShapeV2(header.sequence == version.sequence && header.sequence > 1L &&
            header.sequence < event.header.sequence && header.changeCount > 0 &&
            header.parentKind == 2 && header.parentSequence == header.sequence - 1 &&
            header.installationGenesisDigest == event.header.installationGenesisDigest &&
            header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
            header.commandEpoch <= event.header.commandEpoch)
        if (header.commandEpoch < event.header.commandEpoch || header.assignmentId != event.header.assignmentId) {
            requireCrossLineageCheckpointWriterMutation(witness, event, version)
            return null
        }
        val writer = checkpointLoadedEvent(witness, dependencies = false)
        val own = writer.mutations.getOrNull(version.ordinal) ?: unavailable()
        historyShapeV2(sameMutation(own, version) && writer.operationId != event.operationId)
        return writer
    }

    /** Authenticate a cross-epoch or cross-assignment COMMAND_APPLY writer's mutation and
     * branch binding against the settled checkpoint before allowing fallback, without
     * polluting checkpointEvents or weakening unrelated same-lineage readers. */
    private suspend fun requireCrossLineageCheckpointWriterMutation(
        witness: RuntimeHistorySelectedEventV2,
        event: Event,
        version: RuntimeHistoryRowVersionRowV2,
    ) {
        val header = witness.header
        val capsuleBudget = 4L * (header.intentBytes.toLong() + header.dependencyBytes + header.factBytes)
        reserve(capsuleBudget)
        checkpointBodyReads++
        val branchMutation = try {
            frame.withSelectedHistoryBody(witness) { loaded, intent, capsule ->
                historyShapeV2(loaded.size == header.changeCount)
                loaded.forEachIndexed { ordinal, mutation ->
                    historyShapeV2(mutation.sequence == header.sequence && mutation.ordinal == ordinal)
                }
                historyShapeV2(header.imageBytes == loaded.filter { it.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag }
                    .sumOf { checkNotNull(it.imageBytes).toLong() })
                val own = loaded.getOrNull(version.ordinal) ?: unavailable()
                historyShapeV2(sameMutation(own, version))
                val approved = RuntimeActionApprovalEvidenceCodec.hasCommandProfile(capsule.facts)
                val imported = if (RuntimeNativeOriginalImportEvidenceCodec.hasProfile(capsule.facts))
                    RuntimeNativeOriginalImportEvidenceCodec.decode(capsule.facts) else null
                val command = when {
                    RuntimeCommandAuthorizationEvidenceCodec.hasProfile(capsule.facts) ->
                        RuntimeCommandAuthorizationEvidenceCodec.decode(capsule.facts)
                    approved -> RuntimeActionApprovalEvidenceCodec.decodeCommand(capsule.facts).command()
                    else -> null
                }
                val writerOperationId = intent.originalOperationId?.let { OperationId(it.value) }
                historyShapeV2((command == null) != (imported == null) && writerOperationId != null &&
                    writerOperationId != event.operationId && intent.originalRequestId == intent.originalOperationId)
                command?.let { historyShapeV2(it.authorization.scope == scope && it.purposeTag == header.purpose.tag &&
                    it.capturedChanges == header.changeCount && it.operationId.value == intent.originalOperationId?.value &&
                    it.authorization.actorId == intent.originalActorId && it.semanticDigest == intent.originalRequestDigest) }
                imported?.let { historyShapeV2(header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && it.scope == scope &&
                    it.capturedChanges == header.changeCount && it.producer.operationId.value == intent.originalOperationId?.value &&
                    it.producer.originalActorId == intent.originalActorId && it.producer.semanticDigest == intent.originalRequestDigest) }
                historyShapeV2(loaded.count { it.tableTag == RuntimeHistoryTableV2.OPERATION.tag } == 1 &&
                    loaded.count { it.tableTag == RuntimeHistoryTableV2.JOURNAL.tag } == 1)
                loaded.lastOrNull { it.tableTag == RuntimeHistoryTableV2.BRANCH.tag }?.let { it.copy(key = it.key.copyOf()) }
            }
        } finally { release(capsuleBudget) }
        try {
            val branchKey = physicalKey(RuntimeHistoryTableV2.BRANCH, scopeKey)
            checkpointVersionReads++
            val branchVersion = try { frame.checkpointVersionThrough(caller, RuntimeHistoryTableV2.BRANCH, branchKey, header.sequence) }
                finally { branchKey.fill(0) } ?: unavailable()
            try {
                historyShapeV2(branchVersion.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
                if (branchMutation != null) historyShapeV2(sameMutation(branchMutation, branchVersion))
                else historyShapeV2(branchVersion.sequence < header.sequence)
                val after = withAfter(branchVersion) { it.branch() }
                historyShapeV2(after.scope == scopeKey && after.assignmentId == header.assignmentId.value &&
                    after.epoch == header.commandEpoch && after.sequence == header.commandSequence &&
                    after.journalHash == header.commandDigest.value &&
                    RuntimeHistoryCodecV2.roleCommitment(after) == header.roleCommitment &&
                    RuntimeHistoryCodecV2.recoveryCommitment(after) == header.recoveryCommitment)
            } finally { branchVersion.key.fill(0) }
        } finally { branchMutation?.key?.fill(0) }
    }

    /** Additive ordinary ancestor selection. It accepts only actual positive ordinary
     * cash subtypes or ConfigureSupplier; no financial key/refusal profile is extended. */
    suspend fun readCashConfigurationAncestor(): RuntimeHistoricalCashConfigurationSources? {
        frame.requireClosedRejectedSourceRead(caller)
        reserve(4L * RuntimeHistoryProfileV2.MAX_HEADER_BYTES +
            4L * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES + 8_192L)
        val requested = (caller.originalForKernel(operationId) as? RetainedOriginalV2.Legacy)?.evidence ?: return sourceSelectionUnavailable()
        val kind = RuntimeCashConfigurationSourceKind.select(requested) ?: return sourceSelectionUnavailable()
        if (requested.scope != scope || requested.assignmentId != coordinates.assignmentId ||
            requested.authorityEpoch.value != parent.commandEpoch) return sourceSelectionUnavailable()
        reserve(requested.normalized.size.toLong() + requested.result.size)
        val selected = checkpointSelectedOriginal(requested) ?: return sourceSelectionUnavailable()
        val capture = selected.command ?: return sourceSelectionUnavailable()
        val original = readOriginal(selected) as? RetainedOriginalV2.Legacy ?: return sourceSelectionUnavailable()
        val retained = original.evidence
        if (selected.approved || selected.imported != null || selected.dependencies == null) return sourceSelectionUnavailable()
        historyShapeV2(retained.operationId == requested.operationId && retained.scope == requested.scope &&
            retained.command == requested.command && RuntimeCashConfigurationSourceKind.select(retained) == kind &&
            retained.originalActorId == requested.originalActorId && retained.semanticDigest == requested.semanticDigest &&
            retained.normalized == requested.normalized && retained.result == requested.result &&
            retained.resultHash == requested.resultHash && retained.journalHash == requested.journalHash &&
            retained.sequence == requested.sequence && retained.authorityEpoch == requested.authorityEpoch &&
            retained.assignmentId == requested.assignmentId && retained.committed && retained.code == "committed" &&
            retained.nativeOriginalProvenance == null && retained.jobs.isEmpty() &&
            capture.commandName == retained.command.name && capture.commandVersion == retained.command.version &&
            capture.operationId.value == retained.operationId.value && capture.semanticDigest == retained.semanticDigest &&
            capture.authorization.scope == scope && capture.authorization.actorId == retained.originalActorId &&
            capture.authorization.sessionId == retained.authenticationId && capture.authorization.policyRevision == retained.policyRevision &&
            capture.capturedChanges == selected.header.changeCount && capture.purposeTag == selected.header.purpose.tag &&
            selected.header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
            capture.requirement.value().binding?.operationId == retained.operationId &&
            capture.requirement.value().binding?.payloadDigest == retained.semanticDigest &&
            native.finalDeadlineDecisionAt(selected.header.sequence) == null &&
            native.protectedFinalDecisionAt(selected.header.sequence) == null &&
            native.businessPublicationObservationAt(selected.header.sequence) == null)
        requireFinancialMutations(selected, retained)
        val cut = observedSources(selected, capture, retained, null)
        return RuntimeHistoricalCashConfigurationSources(kind, original, cut.requirement, cut.resources,
            cut.aggregateSources, cut.claimSources, cut.absentAggregates, cut.absentClaims)
    }

    /** One complete native DATA traversal for an original-source graph. The graph itself
     * never qualifies a writer; its installed consumer must prove every typed ancestor. */
    suspend fun legacyBusinessGraph(loan: RuntimeLegacySourceLoan): RuntimeLegacyBusinessSourceGraph? {
        frame.requireClosedRejectedSourceRead(caller)
        reserve(4L * RuntimeHistoryProfileV2.MAX_HEADER_BYTES + 4L * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES + 8_192L)
        val requested = (caller.originalForKernel(operationId) as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (requested.scope != scope || requested.assignmentId != coordinates.assignmentId ||
            requested.authorityEpoch.value != parent.commandEpoch || requested.nativeOriginalProvenance != null) return null
        legacyGraphCommandCut = requested.sequence.value
        checkpointSelection = true
        unsupportedPrefixRequested = requested
        unsupportedPrefixPending = true
        return legacyGraphFor(requested, loan)
    }

    /** No dummy operation: authenticate the complete actual parent, then select the last
     * live native version and match its literal AFTER and writer to actual current SQL. */
    suspend fun currentLegacyBusinessGraph(loan: RuntimeLegacySourceLoan,
        key: AggregateKey): RuntimeCurrentLegacyBusinessSources? {
        check(requestedOperationId == null)
        frame.requireClosedRejectedSourceRead(caller)
        reserve(4L * RuntimeHistoryProfileV2.MAX_HEADER_BYTES + 4L * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES + 8_192L)
        legacyGraphCommandCut = parent.commandSequence
        checkpointSelection = true
        unsupportedPrefixRequested = null
        unsupportedPrefixPending = true
        requireActualParentHead()
        // The settled version floor selects the last actual version through the parent;
        // only its writer is opened. The current SQL row must equal its literal AFTER.
        val packed = physicalKey(RuntimeHistoryTableV2.AGGREGATE, scopeKey, key.kind, key.id.value)
        reserve(RuntimeHistoryProfileV2.MAX_KEY_BYTES * 2L + 512L)
        checkpointVersionReads++
        val version = try { frame.checkpointVersionThrough(caller, RuntimeHistoryTableV2.AGGREGATE, packed, parent.historySequence) }
            finally { packed.fill(0) } ?: return null
        checkpointVersions += version
        if (version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) return null
        if (version.sequence <= 1L) return null
        val event = checkpointWriter(version)
        val id = event.operationId ?: return null
        if (event.header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY || event.approved || event.imported != null ||
            event.command == null || event.header.assignmentId != coordinates.assignmentId ||
            event.header.commandEpoch != parent.commandEpoch) return null
        val requested = (caller.originalForKernel(id) as? RetainedOriginalV2.Legacy)?.evidence ?: return null
        if (!requested.committed || requested.code != "committed" || requested.nativeOriginalProvenance != null ||
            requested.scope != scope || requested.assignmentId != coordinates.assignmentId ||
            requested.authorityEpoch.value != parent.commandEpoch ||
            requested.command !in RuntimeHistoricalLegacySources.currentWriterCommands) return null
        val row = withAfter(version) { value ->
            val aggregate = value.aggregate()
            try {
                historyShapeV2(aggregate.scope == scopeKey && aggregate.kind == key.kind && aggregate.id == key.id.value &&
                    aggregate.payloadHash == sha256(aggregate.payload).value)
                reserve(aggregate.payload.size.toLong() * 2L + 512L)
                StoredAggregate(key, Revision(aggregate.revision), aggregate.schema, StoredBytes(aggregate.payload), PayloadDigest(aggregate.payloadHash))
            } finally { aggregate.payload.fill(0) }
        }
        val current = caller.aggregate(key) ?: return null
        historyShapeV2(current.key == row.key && current.revision == row.revision && current.schema == row.schema &&
            current.payload == row.payload && current.digest == row.digest)
        val declared = requested.aggregateWrites.single { it.key == key }
        historyShapeV2(declared.storageGeneration == row.revision && declared.schema == row.schema &&
            declared.payload == row.payload && declared.payloadDigest == row.digest)
        val graph = legacyGraphFor(requested, loan) ?: return null
        return RuntimeCurrentLegacyBusinessSources(row, graph)
    }

    private suspend fun legacyGraphFor(requested: RetainedCommandEvidence,
        loan: RuntimeLegacySourceLoan): RuntimeLegacyBusinessSourceGraph? {
        val event = (if (checkpointSelection) checkpointSelectedOriginal(requested) else byOperation[requested.operationId]) ?: return null
        val root = readOriginal(event) as? RetainedOriginalV2.Legacy ?: return null
        val actual = root.evidence
        historyShapeV2(actual.scope == requested.scope && actual.assignmentId == requested.assignmentId &&
            actual.operationId == requested.operationId && actual.authorityEpoch == requested.authorityEpoch &&
            actual.sequence == requested.sequence && actual.journalHash == requested.journalHash &&
            actual.command == requested.command && actual.originalActorId == requested.originalActorId &&
            actual.authenticationId == requested.authenticationId && actual.policyRevision == requested.policyRevision &&
            actual.normalized == requested.normalized && actual.semanticDigest == requested.semanticDigest &&
            actual.result == requested.result && actual.resultHash == requested.resultHash && actual.committed == requested.committed &&
            actual.code == requested.code && actual.nativeOriginalProvenance == null)
        return RuntimeLegacyBusinessSourceGraph(root, loan) { id -> legacyBusinessSource(id, event, loan) }
    }

    private suspend fun legacyBusinessSource(id: OperationId, root: Event,
        loan: RuntimeLegacySourceLoan): RuntimeHistoricalLegacySources? {
        val selected = (if (checkpointSelection) checkpointOriginalById(id, root) else byOperation[id]) ?: return null
        val capture = selected.command ?: return null
        if (selected.header.sequence > root.header.sequence || selected.header.commandEpoch != root.header.commandEpoch ||
            selected.header.assignmentId != root.header.assignmentId || selected.approved || selected.imported != null ||
            selected.dependencies == null || selected.header.purpose != RuntimeWritePurposeV2.COMMAND_APPLY) return null
        val original = readOriginal(selected) as? RetainedOriginalV2.Legacy ?: return null
        val retained = original.evidence
        if (retained.command !in RuntimeHistoricalLegacySources.commands || !retained.committed || retained.code != "committed" ||
            retained.nativeOriginalProvenance != null || retained.jobs.isNotEmpty()) return null
        historyShapeV2(capture.commandName == retained.command.name && capture.commandVersion == retained.command.version &&
            capture.operationId.value == retained.operationId.value && capture.semanticDigest == retained.semanticDigest &&
            capture.authorization.scope == scope && capture.authorization.actorId == retained.originalActorId &&
            capture.authorization.sessionId == retained.authenticationId && capture.authorization.policyRevision == retained.policyRevision &&
            capture.capturedChanges == selected.header.changeCount && capture.purposeTag == selected.header.purpose.tag &&
            capture.requirement.value().binding?.operationId == retained.operationId &&
            capture.requirement.value().binding?.payloadDigest == retained.semanticDigest &&
            native.protectedFinalDecisionAt(selected.header.sequence) == null)
        requireFinancialMutations(selected, retained)
        val deadline = legacyDeadline(selected, retained)
        val publication = legacyPublication(selected, capture, retained)
        // Recheck ALL actual original dependencies, not only subsequent requested points.
        observedSources(selected, capture, retained, null, publication)
        reserve(2_048L + selected.intent.resources.size * 256L)
        return RuntimeHistoricalLegacySources(original, capture.requirement.value(), selected.intent.resources,
            deadline, capture.authorization.generation, publication, loan,
            { key -> aggregateBefore(selected, key) }, { key -> claimBefore(selected, key) },
            { earlierId -> earlierOriginal(selected, earlierId) },
            { kind, after, limit -> legacyAggregatePage(selected, kind, after, limit) },
            { namespace, prefix, after, limit -> legacyClaimPage(selected, namespace, prefix, after, limit) },
            { saleId -> legacyReceiptEvents(selected, saleId) })
    }

    private fun legacyDeadline(event: Event, retained: RetainedCommandEvidence): com.ukkera.pos.types.UtcInstant? {
        return native.finalDeadlineDecisionAt(event.header.sequence)?.let { value ->
            val header = event.header
            val bytes = SelfOwnedNativeHistoryWireV2.encodeIntent(event.intent)
            val digest = try { sha256(bytes) } finally { bytes.fill(0) }
            historyShapeV2(value.scope == scope && value.originalAllocationDigest == header.originalAllocationDigest &&
                value.child == NativeHistoryRecordedHeadV2(header.sequence, event.digest, header.installationGenesisDigest,
                    header.commandEpoch, header.commandSequence, header.commandDigest, header.roleCommitment, header.recoveryCommitment) &&
                value.originalIntentDigest == digest && value.declaration.originalRequestId.value == retained.operationId.value &&
                value.declaration.originalOperationId.value == retained.operationId.value &&
                value.declaration.originalRequestDigest == retained.semanticDigest && value.finalWall < value.declaration.mustCommitBefore)
            value.declaration.mustCommitBefore
        }
    }

    private fun legacyPublication(event: Event, capture: RuntimeCommandAuthorizationEvidenceV1,
        retained: RetainedCommandEvidence): NativeHistoryBusinessPublicationObservationProof? {
        return native.businessPublicationObservationAt(event.header.sequence)?.also { proof ->
            val header = event.header
            historyShapeV2(((retained.command == CommandKey("local.configuration.write", 1) ||
                retained.command == CommandKey("local.configuration.batch.write", 1)) &&
                capture.requirement.action == SecurityAction.CATALOG_ACTIVATE ||
                RuntimeHistoricalConfigurationRejectionProfile.PRICING.matchesPricingReceiptRequirement(capture) &&
                    proof.originalAnchorDigest == capture.nativeRecordDigest) &&
                proof.scope == scope && proof.originalAllocationDigest == native.allocation.digest &&
                proof.originalAllocationDigest == header.originalAllocationDigest &&
                proof.frameId == header.transactionId && proof.child == NativeHistoryRecordedHeadV2(header.sequence, event.digest,
                    header.installationGenesisDigest, header.commandEpoch, header.commandSequence, header.commandDigest,
                    header.roleCommitment, header.recoveryCommitment) &&
                proof.preparationParent.historySequence == header.parentSequence && proof.preparationParent.historyDigest == header.parentDigest &&
                proof.preparationParent.installationGenesisDigest == header.installationGenesisDigest &&
                proof.originalRequestId.value == retained.operationId.value && proof.originalOperationId == proof.originalRequestId &&
                proof.originalActorId == retained.originalActorId && proof.semanticDigest == retained.semanticDigest &&
                proof.purposeTag == header.purpose.tag && proof.originalIntentDigest == header.intentDigest &&
                proof.dependenciesDigest == header.dependencyDigest && proof.originalFactsDigest == header.factDigest)
        }
    }

    private suspend fun legacyReceiptEvents(event: Event, saleId: DomainId): List<RuntimeNativeLiteralAggregateSource>? {
        if (!checkpointSelection) return null
        val events = frame.checkpointReceiptEvents(caller, saleId) ?: return null
        reserve(256L * events.size)
        return events.mapNotNull { locator ->
            // The parent membership contains later events as well. Exact historical
            // absence and the original writer come from the immutable event's version.
            aggregateBefore(event, locator.key)?.also { source ->
                val row = source.row
                historyShapeV2(row.key == locator.key && row.revision == locator.revision &&
                    row.schema == locator.schema && row.digest == locator.digest)
            }
        }
    }

    private suspend fun legacyAggregatePage(event: Event, kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
        requireProtocolName(kind); require(limit in 1..100)
        if (checkpointSelection) checkpointAggregatePage(event, kind, after, limit)?.let { return it }
        reportPage("aggregate", kind, limit, "unsupported")
        requireUnsupportedPrefix()
        // A legacy-stock exclusion cannot infer empty normalized stock from AGGREGATE
        // alone: normalized physical rows have their own native tables. Any prior such
        // estate is unavailable here, never an invented empty legacy profile.
        if (kind in StockRelationalKindsV2.all) {
            val physical = setOf(RuntimeHistoryTableV2.STOCK_POSITION.tag, RuntimeHistoryTableV2.STOCK_ALLOCATION.tag,
                RuntimeHistoryTableV2.STOCK_RESERVATION.tag, RuntimeHistoryTableV2.STOCK_VALUE.tag)
            historyShapeV2(histories.values.none { versions -> versions.any { it.tableTag in physical && it.sequence < event.header.sequence } })
        }
        val selected = mutableListOf<AggregateKey>()
        for (history in histories.values) {
            currentCoroutineContext().ensureActive()
            if (history.first().tableTag != RuntimeHistoryTableV2.AGGREGATE.tag) continue
            val version = history.lastOrNull { it.sequence < event.header.sequence } ?: continue
            if (version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) continue
            val key = withAfter(version) { row ->
                if (row.text("kind") != kind) null else AggregateKey(kind, DomainId(row.text("id")))
            } ?: continue
            if (after != null && key.id.value <= after.value) continue
            historyShapeV2(key !in selected)
            selected += key; selected.sortBy { it.id.value }
            if (selected.size > limit + 1) selected.removeAt(selected.lastIndex)
        }
        val more = selected.size > limit; val keys = selected.take(limit)
        reserve(256L * keys.size)
        return AggregateKeyPage(keys, if (more) keys.last().id else null)
    }

    private suspend fun legacyClaimPage(event: Event, namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage {
        requireProtocolName(namespace); require(limit in 1..100 && prefix.length in 1..255 && prefix.all { it.code in 0x21..0x7e })
        if (checkpointSelection) checkpointClaimPage(event, namespace, prefix, after, limit)?.let { return it }
        reportPage("claim", namespace, limit, "unsupported")
        requireUnsupportedPrefix()
        val selected = mutableListOf<ClaimKeyEntry>()
        for (history in histories.values) {
            currentCoroutineContext().ensureActive()
            if (history.first().tableTag != RuntimeHistoryTableV2.CLAIM.tag) continue
            val version = history.lastOrNull { it.sequence < event.header.sequence } ?: continue
            if (version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) continue
            val entry = withAfter(version) { row ->
                val key = row.text("key")
                if (row.text("namespace") != namespace || !key.startsWith(prefix) || after != null && key <= after) null
                else ClaimKeyEntry(ClaimKey(namespace, key), DomainId(row.text("ownerId")))
            } ?: continue
            historyShapeV2(selected.none { it.key == entry.key })
            selected += entry; selected.sortBy { it.key.key }
            if (selected.size > limit + 1) selected.removeAt(selected.lastIndex)
        }
        val more = selected.size > limit; val entries = selected.take(limit)
        reserve(256L * entries.size)
        return ClaimKeyPage(entries, if (more) entries.last().key.key else null)
    }

    /** Exact AGGREGATE kind page as of the cut just before [event].
     *
     * A key live at S = event-1 is live at the settled cut P unless some row of the kind
     * was deleted after S; the authenticated span excludes that. The ordered parent-cut
     * range is therefore a superset, and each candidate's own authenticated version at S
     * decides membership. Null means only that the kind had a delete after S: outside
     * this domain, selected before any proof. Every failed proof throws. */
    private suspend fun checkpointAggregatePage(event: Event, kind: String, after: DomainId?, limit: Int): AggregateKeyPage? {
        val through = event.header.sequence - 1
        historyShapeV2(checkpointSelection && through >= 1L)
        checkpointPages++
        if (kind in StockRelationalKindsV2.all) {
            // Same refusal as the complete traversal: any earlier normalized physical stock row.
            for (table in listOf(RuntimeHistoryTableV2.STOCK_POSITION, RuntimeHistoryTableV2.STOCK_ALLOCATION,
                RuntimeHistoryTableV2.STOCK_RESERVATION, RuntimeHistoryTableV2.STOCK_VALUE)) {
                val span = frame.checkpointSpan(caller, RuntimeHistoryStateValues.tableSpanKey(table))
                historyShapeV2(span == null || span.firstInsert > through)
            }
        }
        val span = frame.checkpointSpan(caller, RuntimeHistoryStateValues.aggregateKindSpanKey(kind))
        if (span == null || span.firstInsert > through) {
            reportPage("aggregate", kind, limit, "empty")
            return AggregateKeyPage(emptyList(), null)
        }
        if (span.lastDelete > through) {
            checkpointPagesOutOfDomain++
            return null
        }
        val selected = ArrayList<AggregateKey>(limit + 1)
        var cursor = after
        while (selected.size <= limit) {
            currentCoroutineContext().ensureActive()
            val (ids, more) = frame.checkpointAggregateIdsAfter(caller, kind, cursor, PAGE_BATCH)
            for (id in ids) {
                checkpointPageCandidates++
                val packed = physicalKey(RuntimeHistoryTableV2.AGGREGATE, scopeKey, kind, id.value)
                val live = try { liveThrough(RuntimeHistoryTableV2.AGGREGATE, packed, through) } finally { packed.fill(0) }
                if (live) { selected += AggregateKey(kind, id); if (selected.size > limit) break }
            }
            if (!more || ids.isEmpty()) break
            cursor = ids.last()
        }
        val more = selected.size > limit; val keys = selected.take(limit)
        reserve(256L * keys.size)
        reportPage("aggregate", kind, limit, "bounded")
        return AggregateKeyPage(keys, if (more) keys.last().id else null)
    }

    /** Exact CLAIM page as of the cut just before [event]; same domain rule as aggregates.
     * The owner is the candidate's own authenticated after-image at S, not the current row. */
    private suspend fun checkpointClaimPage(event: Event, namespace: String, prefix: String, after: String?,
        limit: Int): ClaimKeyPage? {
        val through = event.header.sequence - 1
        historyShapeV2(checkpointSelection && through >= 1L)
        checkpointPages++
        val span = frame.checkpointSpan(caller, RuntimeHistoryStateValues.claimNamespaceSpanKey(namespace))
        // A cursor sorting at or after every prefixed key leaves nothing; one before them all is no cursor.
        val past = after != null && !after.startsWith(prefix) && after > prefix
        if (span == null || span.firstInsert > through || past) {
            reportPage("claim", namespace, limit, "empty")
            return ClaimKeyPage(emptyList(), null)
        }
        if (span.lastDelete > through) {
            checkpointPagesOutOfDomain++
            return null
        }
        val selected = ArrayList<ClaimKeyEntry>(limit + 1)
        var cursor = after?.takeIf { it.startsWith(prefix) }
        while (selected.size <= limit) {
            currentCoroutineContext().ensureActive()
            val (keys, more) = frame.checkpointClaimKeysAfter(caller, namespace, prefix, cursor, PAGE_BATCH)
            for (key in keys) {
                checkpointPageCandidates++
                val packed = physicalKey(RuntimeHistoryTableV2.CLAIM, scopeKey, namespace, key)
                val version = try {
                    checkpointVersionReads++
                    frame.checkpointVersionThrough(caller, RuntimeHistoryTableV2.CLAIM, packed, through)
                } finally { packed.fill(0) }
                if (version == null) continue
                try {
                    if (version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) continue
                    val owner = withAfter(version) { row ->
                        historyShapeV2(row.text("namespace") == namespace && row.text("key") == key)
                        DomainId(row.text("ownerId"))
                    }
                    selected += ClaimKeyEntry(ClaimKey(namespace, key), owner)
                } finally { version.key.fill(0) }
                if (selected.size > limit) break
            }
            if (!more || keys.isEmpty()) break
            cursor = keys.last()
        }
        val more = selected.size > limit; val entries = selected.take(limit)
        reserve(256L * entries.size)
        reportPage("claim", namespace, limit, "bounded")
        return ClaimKeyPage(entries, if (more) entries.last().key.key else null)
    }

    /** Whether this physical key's authenticated version at [through] is a live row. */
    private suspend fun liveThrough(table: RuntimeHistoryTableV2, key: ByteArray, through: Long): Boolean {
        checkpointVersionReads++
        val version = frame.checkpointVersionThrough(caller, table, key, through) ?: return false
        return try { version.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag } finally { version.key.fill(0) }
    }

    /** Protocol kind/namespace constants only; no id, prefix or cursor is reported. */
    private fun reportPage(table: String, name: String, limit: Int, path: String) {
        try {
            if (retainedOriginalReadProfileEnabled()) reportRetainedOriginalReadProfile(
                "POS_HISTORICAL_PAGE table=$table name=$name limit=$limit path=$path")
        } catch (_: Throwable) { /* Profiling cannot change source selection. */ }
    }

    /** Fixed first-origin source locations only; exact null/control flow is unchanged. */
    private fun <T> sourceSelectionUnavailable(): T? {
        try { if (runtimeHistoryCaptureDiagnosticsEnabled()) reportRuntimeHistoryLoanFailure(IllegalStateException()) }
        catch (_: Throwable) { }
        return null
    }

    private suspend fun observedSources(selected: Event, capture: RuntimeCommandAuthorizationEvidenceV1,
        retained: RetainedCommandEvidence, marker: List<String>?,
        publication: NativeHistoryBusinessPublicationObservationProof? = null): ObservationCut {
        val aggregateSources = linkedMapOf<AggregateKey, RuntimeNativeLiteralAggregateSource>()
        val claimSources = linkedMapOf<ClaimKey, RuntimeNativeLiteralClaimSource>()
        val absentAggregates = linkedSetOf<AggregateKey>()
        val absentClaims = linkedSetOf<ClaimKey>()
        val futureOperations = linkedSetOf<OperationId>()
        var commandSeen = false; var markerSeen = false; var publicationSeen = false
        for (observation in checkNotNull(selected.dependencies)) {
            when (observation.firstOrNull()) {
                "aggregate" -> {
                    historyShapeV2(observation.size == 6)
                    val key = AggregateKey(observation[1], DomainId(observation[2]))
                    val source = if (key in absentAggregates) null else aggregateSources[key] ?: aggregateBefore(selected, key, verifyStreamed = false)
                    historyShapeV2(observation[3] == (source?.row?.revision?.value?.toString() ?: "absent") &&
                        observation[4] == (source?.row?.schema ?: "") && observation[5] == (source?.row?.digest?.value ?: ""))
                    if (source == null) absentAggregates += key else aggregateSources[key] = source
                }
                "claim" -> {
                    historyShapeV2(observation.size == 4)
                    val key = ClaimKey(observation[1], observation[2])
                    val source = if (key in absentClaims) null else claimSources[key] ?: claimBefore(selected, key, verifyStreamed = false)
                    historyShapeV2(observation[3] == (source?.ownerId?.value ?: "absent"))
                    if (source == null) absentClaims += key else claimSources[key] = source
                }
                "command" -> {
                    val auth = capture.authorization
                    historyShapeV2(!commandSeen && observation == listOf("command", capture.commandName,
                        capture.commandVersion.toString(), auth.actorId.value, auth.sessionId.value, auth.deviceId.value,
                        auth.sessionId.value, auth.generation.value.toString(), capture.semanticDigest.value))
                    commandSeen = true
                }
                RuntimeHistoricalFoodCheckRejectionProfile.MARKER -> {
                    historyShapeV2(marker != null && !markerSeen && observation == marker); markerSeen = true
                }
                "native-business-publications/v1" -> {
                    historyShapeV2(publication != null && !publicationSeen && observation == listOf(
                        "native-business-publications/v1", publication.frameId.value, publication.observationDigest.value))
                    publicationSeen = true
                }
                "future-operation-absence" -> historyShapeV2(futureOperations.add(
                    requireFutureOperationAbsence(selected, capture, retained, observation)))
                else -> unavailable()
            }
        }
        val reservations = retained.aggregateWrites.filter { it.key.kind == ReservedOperations.KIND }
            .map { OperationId(it.key.id.value) }.toSet()
        historyShapeV2(commandSeen && markerSeen == (marker != null) && publicationSeen == (publication != null) && futureOperations == reservations)
        requireSelectedStreamedObservations(aggregateSources.values, claimSources.values)
        val resources = selected.intent.resources
        // Escaping source DATA copies list/set metadata and the captured resource values.
        // The rows and complete originals themselves were charged before hydration.
        reserve(2_048L + resources.size * 256L +
            (aggregateSources.size.toLong() + claimSources.size + absentAggregates.size + absentClaims.size) * 64L)
        frame.requireClosedRejectedSourceRead(caller)
        return ObservationCut(retained, capture.requirement.value(), resources,
            aggregateSources.values.toList(), claimSources.values.toList(), absentAggregates, absentClaims)
    }

    /** Same original-parent absence proof as the whole business scanner. A later raw
     * original or present-day SQL absence says nothing about this earlier reservation.
     * Inspect every authenticated earlier version, including tombstones, before exposing
     * this unqualified source DATA; the typed producer still proves the full Start. */
    private suspend fun requireFutureOperationAbsence(event: Event, capture: RuntimeCommandAuthorizationEvidenceV1,
        retained: RetainedCommandEvidence, observation: List<String>): OperationId {
        val header = event.header
        historyShapeV2(observation.size == 5 && !event.approved && event.imported == null &&
            header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && retained.committed &&
            retained.nativeOriginalProvenance == null && capture.authorization.actorId == retained.originalActorId &&
            observation[2] == retained.originalActorId.value && observation[3] == header.parentSequence.toString() &&
            observation[4] == header.parentDigest.value)
        val operation = OperationId(observation[1])
        historyShapeV2(operation != retained.operationId)
        val key = ReservedOperations.key(operation)
        val write = retained.aggregateWrites.singleOrNull { it.key == key } ?: unavailable()
        val reservation = decodeReservation(key, write.schema, write.payload)
        val packedKey = physicalKey(RuntimeHistoryTableV2.AGGREGATE, scopeKey, key.kind, key.id.value)
        try {
            val mutation = event.mutations.singleOrNull {
                it.tableTag == RuntimeHistoryTableV2.AGGREGATE.tag && it.key.contentEquals(packedKey)
            } ?: unavailable()
            historyShapeV2(reservation.operationId == operation && reservation.actorId == retained.originalActorId &&
                write.storageGeneration == Revision(1) && mutation.version == 1L &&
                mutation.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                mutation.beforeRowId == null && mutation.beforeDigest == null &&
                mutation.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag)
            historyShapeV2(noVersionBefore(RuntimeHistoryTableV2.AGGREGATE, packedKey, header.sequence))
        } finally { packedKey.fill(0) }
        val operationKey = physicalKey(RuntimeHistoryTableV2.OPERATION, scopeKey, operation.value)
        try { historyShapeV2(noVersionBefore(RuntimeHistoryTableV2.OPERATION, operationKey, header.sequence)) }
        finally { operationKey.fill(0) }
        if (checkpointSelection) {
            // Immutable JOURNAL rows are insert-only and indexed once by operation at
            // their actual native position; no earlier row means no earlier journal.
            checkpointJournalReads++
            historyShapeV2(!frame.checkpointJournalExistedThrough(caller, operation, header.sequence - 1))
            return operation
        }
        for (history in histories.values) for (prior in history) {
            currentCoroutineContext().ensureActive()
            if (prior.tableTag == RuntimeHistoryTableV2.JOURNAL.tag && prior.sequence < header.sequence &&
                prior.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag) {
                withAfter(prior) { historyShapeV2(it.text("operationId") != operation.value) }
            }
        }
        return operation
    }

    private suspend fun borrowEarlierPrefix(earlier: NativeHistoryRecordedHeadV2?,
        requested: RetainedCommandEvidence?): Boolean {
        val prior = borrowedLegacyReader ?: return false
        val authenticated = prior.authenticatedLegacyCut ?: return false
        if (earlier == null || requested == null || earlier.historySequence > authenticated.historySequence ||
            prior.frame !== frame || prior.caller !== caller) return false
        val event = prior.localByOperation[requested.operationId] ?: return false
        // An unchanged complete parent traversal already covered every actual
        // row up to this exact earlier native command, including C1 and all links.
        // A different native cutoff still selects the independent original scan.
        historyShapeV2(event.recordedHead() == earlier && earlier.commandDigest == requested.journalHash)
        val census = RoomHistoricalSourcePrefixCensus(earlier.historySequence, event.versionsThrough, event.chunksThrough)
        val before = frame.historicalSourcePrefixCensus(earlier.historySequence)
        historyShapeV2(before == census)
        requireActualParentHead()
        historyShapeV2(frame.historicalSourcePrefixCensus(earlier.historySequence) == before)
        frame.requireClosedRejectedSourceRead(caller)
        selectedLegacyReader = prior
        return true
    }

    private suspend fun authenticateHistory(requested: RetainedCommandEvidence? = null) {
        val earlier = requested?.let(frame::earlierSourceHead)
        if (borrowEarlierPrefix(earlier, requested)) return
        val cut = earlier ?: parent
        val prefix = earlier?.let { frame.historicalSourcePrefixCensus(it.historySequence) }
        val census = if (prefix == null) frame.foodCheckHistoryCensus() else null
        if (census != null) {
            historyShapeV2(census.heads == 1L && census.events == parent.historySequence)
            historyCapacityV2(census.versions <= RuntimeBusinessHistoryJoin.MAX_VERSIONS &&
                census.applicationRows.getValue(RuntimeHistoryTableV2.OPERATION) <= RuntimeBusinessHistoryJoin.MAX_COMMANDS)
        } else {
            val counts = checkNotNull(prefix)
            historyShapeV2(counts.events == cut.historySequence)
            historyCapacityV2(counts.versions <= RuntimeBusinessHistoryJoin.MAX_VERSIONS)
        }
        requireActualParentHead()
        var previous: Event? = null
        val transactionIds = mutableSetOf<DomainId>()
        for (sequence in 1L..cut.historySequence) {
            currentCoroutineContext().ensureActive()
            historyCapacityV2(events.size < RuntimeBusinessHistoryJoin.MAX_VERSIONS)
            val row = frame.foodCheckHistoryEvent(sequence)
            val header = try { RuntimeHistoryCodecV2.decodeHeader(row.header) } finally { row.header.fill(0) }
            val definition = checkNotNull(native.definition); val attempt = checkNotNull(native.attempt)
            historyShapeV2(header.sequence == sequence && header.scope == scopeKey &&
                header.storageId == coordinates.storageInstanceId && header.bindingDigest == native.allocation.originalNativeBindingDigest &&
                header.originalAllocationDigest == native.allocation.digest && header.definitionDigest == definition.definitionDigest &&
                header.installationAttemptId == attempt.facts.issuedAttemptId && header.installationAttemptSequence == attempt.facts.attemptSequence &&
                header.assignmentId == coordinates.assignmentId && header.installationGenesisDigest == parent.installationGenesisDigest &&
                header.changeCount > 0 && transactionIds.add(header.transactionId))
            if (previous == null) historyShapeV2(sequence == 1L && header.parentKind == 1 && header.parentSequence == 0L &&
                header.parentDigest == native.allocation.digest && header.purpose == RuntimeWritePurposeV2.ORIGINAL_INSTALLATION)
            else historyShapeV2(header.parentKind == 2 && header.parentSequence == previous.header.sequence &&
                header.parentDigest == previous.digest && header.purpose != RuntimeWritePurposeV2.ORIGINAL_INSTALLATION &&
                header.commandEpoch >= previous.header.commandEpoch &&
                (header.commandEpoch != previous.header.commandEpoch || header.commandSequence >= previous.header.commandSequence))
            reserve(header.intentBytes.toLong() * 2L + header.factBytes.toLong() * 2L + 2048L)
            // Capsule arrays, strict decoder/canonical copies and dependency framing are
            // transient but not free. These stay charged until the whole event finishes.
            val capsuleBudget = 4L * (header.intentBytes.toLong() + header.dependencyBytes + header.factBytes)
            reserve(capsuleBudget)
            val stream = RuntimeHistoryEventStreamV2(header)
            val capsule = RuntimeHistoryCapsule(header)
            val mutations = mutableListOf<RuntimeHistoryRowVersionRowV2>()
            val imageCursor = ImageCursor(header)
            try {
                for (ordinal in 0 until header.changeCount) {
                    historyCapacityV2(versions < RuntimeBusinessHistoryJoin.MAX_VERSIONS)
                    val version = frame.foodCheckHistoryVersion(sequence, ordinal)
                    val encoded = RuntimeHistoryCodecV2.encodeMutation(version)
                    try { reserve(encoded.size.toLong() + version.key.size * 5L + 256L) } finally { encoded.fill(0) }
                    requirePredecessor(version)
                    mutations += version; stream.appendMutation(version); versions++
                    if (version.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag) imageCursor.add(version)
                    else if (version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag)
                        withAfter(version) { Unit }
                }
                for (ordinal in 0 until header.chunkCount) {
                    val chunk = frame.foodCheckHistoryChunk(sequence, ordinal)
                    try {
                        stream.appendChunk(chunk); capsule.append(chunk); imageCursor.append(chunk)
                        traversedBytes = historyAddV2(traversedBytes, chunk.bytes.size.toLong(), RuntimeHistoryProfileV2.MAX_DATASET_BYTES)
                        chunks++
                    } finally { chunk.bytes.fill(0) }
                }
                imageCursor.finish()
                val commitment = stream.finish(); val intent = capsule.finish()
                historyShapeV2(commitment.digest.value == row.eventDigest && commitment.encodedBytes == row.encodedBytes)
                val approved = RuntimeActionApprovalEvidenceCodec.hasCommandProfile(capsule.facts)
                val imported = if (RuntimeNativeOriginalImportEvidenceCodec.hasProfile(capsule.facts))
                    RuntimeNativeOriginalImportEvidenceCodec.decode(capsule.facts) else null
                val command = when {
                    RuntimeCommandAuthorizationEvidenceCodec.hasProfile(capsule.facts) -> RuntimeCommandAuthorizationEvidenceCodec.decode(capsule.facts)
                    approved -> RuntimeActionApprovalEvidenceCodec.decodeCommand(capsule.facts).command()
                    else -> null
                }
                if (header.purpose in setOf(RuntimeWritePurposeV2.COMMAND_APPLY, RuntimeWritePurposeV2.COMMAND_REJECT)) {
                    historyShapeV2((command == null) != (imported == null) && intent.originalOperationId != null &&
                        intent.originalRequestId == intent.originalOperationId)
                    command?.let { historyShapeV2(it.authorization.scope == scope && it.purposeTag == header.purpose.tag &&
                        it.capturedChanges == header.changeCount && it.operationId.value == intent.originalOperationId?.value &&
                        it.authorization.actorId == intent.originalActorId && it.semanticDigest == intent.originalRequestDigest) }
                    imported?.let { historyShapeV2(header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && it.scope == scope &&
                        it.capturedChanges == header.changeCount && it.producer.operationId.value == intent.originalOperationId?.value &&
                        it.producer.originalActorId == intent.originalActorId && it.producer.semanticDigest == intent.originalRequestDigest) }
                } else historyShapeV2(command == null && imported == null && intent.originalOperationId == null)
                val graphAncestor = legacyGraphCommandCut?.let { cut ->
                    command != null && !approved && imported == null && header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
                        header.commandSequence <= cut && CommandKey(command.commandName, command.commandVersion) in RuntimeHistoricalLegacySources.commands
                } == true
                val dependencies = if ((requestedOperationId != null && intent.originalOperationId?.value == requestedOperationId.value) || graphAncestor) {
                    // Includes bounded slice/UTF-8/list metadata, even many short fields.
                    // Reserve before the unchanged strict dependency decoder allocates.
                    reserve(header.dependencyBytes.toLong() * 16L + 8_192L)
                    runtimeFoodCheckDependencyFields(capsule.dependencies)
                } else null
                val event = Event(header, commitment.digest, intent, command, approved, imported, mutations.toList(),
                    dependencies, versions, chunks, commitment.encodedBytes)
                events[sequence] = event
                event.operationId?.let {
                    historyCapacityV2(byOperation.size < RuntimeBusinessHistoryJoin.MAX_COMMANDS)
                    historyShapeV2(byOperation.put(it, event) == null && mutations.count { v -> v.tableTag == RuntimeHistoryTableV2.OPERATION.tag } == 1 &&
                        mutations.count { v -> v.tableTag == RuntimeHistoryTableV2.JOURNAL.tag } == 1)
                }
                val afterBranch = branch ?: unavailable()
                historyShapeV2(afterBranch.scope == scopeKey && afterBranch.assignmentId == coordinates.assignmentId.value &&
                    afterBranch.deviceId == coordinates.deviceId.value && afterBranch.epoch == header.commandEpoch &&
                    afterBranch.sequence == header.commandSequence && afterBranch.journalHash == header.commandDigest.value &&
                    RuntimeHistoryCodecV2.roleCommitment(afterBranch) == header.roleCommitment &&
                    RuntimeHistoryCodecV2.recoveryCommitment(afterBranch) == header.recoveryCommitment)
                if (sequence == 1L) {
                    // C1 completion facts and a recorded-head reference are distinct
                    // types. Compare the genuine completed child to ALL actual C1
                    // definition/attempt/receipt/history fields, as the original scanner
                    // does, rather than comparing unrelated DTOs or trusting a row shape.
                    val definitionBytes = definition.copyWireBytes()
                    try { historyShapeV2(definitionBytes.contentEquals(capsule.dependencies)) }
                    finally { definitionBytes.fill(0) }
                    val receipt = LocalBranchInstallationCodecV2.decodeReceipt(capsule.facts)
                    val expectedReceipt = checkNotNull(native.receipt).copyWireBytes()
                    try { historyShapeV2(expectedReceipt.contentEquals(capsule.facts)) }
                    finally { expectedReceipt.fill(0) }
                    historyShapeV2(checkNotNull(native.firstChild) == LocalInstallationCompletedChildFactsV2(
                        native.allocation.digest, definition.definitionDigest, definition.definition.originalRequestId,
                        attempt.facts.issuedAttemptId, attempt.facts.attemptSequence, header.installationGenesisDigest,
                        receipt.digest, event.digest, Revision(header.commandEpoch)) && header.changeCount == 8 &&
                        header.commandEpoch == definition.definition.authorityEpoch.value && header.commandSequence == 0L &&
                        header.commandDigest == receipt.genesis && header.installationGenesisDigest == receipt.genesis &&
                        intent.originalActorId == null && intent.originalOperationId == null && intent.resources.isEmpty() &&
                        intent.originalRequestId == definition.definition.originalRequestId && intent.originalRequestDigest == definition.definitionDigest)
                }
                previous = event
            } finally { imageCursor.clear(); stream.clear(); capsule.clear(); release(capsuleBudget) }
        }
        val last = previous ?: unavailable()
        historyShapeV2(NativeHistoryRecordedHeadV2(last.header.sequence, last.digest, last.header.installationGenesisDigest,
            last.header.commandEpoch, last.header.commandSequence, last.header.commandDigest,
            last.header.roleCommitment, last.header.recoveryCommitment) == cut)
        if (census != null) {
            historyShapeV2(versions == census.versions && chunks == census.chunks &&
                byOperation.size.toLong() == census.applicationRows.getValue(RuntimeHistoryTableV2.OPERATION))
            requireTipCensus(census)
            val after = frame.foodCheckHistoryCensus()
            historyShapeV2(after.heads == census.heads && after.events == census.events && after.versions == census.versions &&
                after.chunks == census.chunks && after.tips == census.tips && after.applicationRows == census.applicationRows)
        } else {
            val counts = checkNotNull(prefix)
            val original = checkNotNull(requested)
            historyShapeV2(versions == counts.versions && chunks == counts.chunks &&
                byOperation[original.operationId] === last &&
                frame.historicalSourcePrefixCensus(cut.historySequence) == counts)
            reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.HISTORICAL_SOURCE_PREFIX_AUTHENTICATED)
        }
        if (legacyGraphCommandCut != null) authenticatedLegacyCut = cut
    }

    private suspend fun requireActualParentHead() {
        val head = frame.foodCheckHistoryHead()
        historyShapeV2(head.scope == scopeKey && head.storageId == coordinates.storageInstanceId.value &&
            head.bindingDigest == native.allocation.originalNativeBindingDigest.value &&
            head.installationGenesisDigest == parent.installationGenesisDigest.value && head.sequence == parent.historySequence &&
            head.eventDigest == parent.historyDigest.value && head.commandEpoch == parent.commandEpoch &&
            head.commandSequence == parent.commandSequence && head.commandDigest == parent.commandDigest.value &&
            head.roleCommitment == parent.roleCommitment.value && head.recoveryCommitment == parent.recoveryCommitment.value)
    }

    private fun requirePredecessor(version: RuntimeHistoryRowVersionRowV2) {
        val token = token(RuntimeHistoryTableV2.fromTag(version.tableTag), version.key)
        val history = histories.getOrPut(token) { mutableListOf() }
        val prior = history.lastOrNull()
        if (prior == null) historyShapeV2(version.version == 1L && version.previousSequence == null)
        else {
            historyShapeV2(version.version == prior.version + 1 && version.previousSequence == prior.sequence &&
                version.previousOrdinal == prior.ordinal && version.previousVersion == prior.version)
            if (version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag)
                historyShapeV2(prior.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
            else historyShapeV2(prior.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag &&
                version.beforeRowId == prior.afterRowId && version.beforeDigest == prior.afterDigest)
        }
        history += version
    }

    private suspend fun requireTipCensus(census: RoomFoodCheckNativeCensus) {
        historyShapeV2(histories.size.toLong() == census.tips)
        val liveCounts = mutableMapOf<RuntimeHistoryTableV2, Long>()
        val rowIds = mutableSetOf<Pair<RuntimeHistoryTableV2, Long>>()
        for (history in histories.values) {
            val version = history.last(); val table = RuntimeHistoryTableV2.fromTag(version.tableTag)
            val tip = frame.foodCheckHistoryTip(table, version.key)
            try {
                historyShapeV2(tip.tableTag == version.tableTag && tip.key.contentEquals(version.key) && tip.version == version.version &&
                    tip.sequence == version.sequence && tip.ordinal == version.ordinal &&
                    tip.tombstone == (if (version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag) 1 else 0))
                historyShapeV2(tip.targetRowId == version.afterRowId && tip.rowDigest == version.afterDigest)
                if (tip.tombstone == 0) {
                    val rowId = checkNotNull(tip.targetRowId)
                    historyShapeV2(rowIds.add(table to rowId))
                    val budget = 4L * RuntimeHistoryProfileV2.MAX_ROW_BYTES
                    reserve(budget)
                    try {
                        val current = RuntimeHistoryRowViewV2(frame.foodCheckHistoryCurrentRow(table, rowId))
                        try { requireHistoryAfterRow(version, current, scopeKey) } finally { current.clear() }
                    } finally { release(budget) }
                    liveCounts[table] = (liveCounts[table] ?: 0L) + 1L
                }
            } finally { tip.key.fill(0) }
        }
        historyShapeV2(census.applicationRows.all { (table, count) -> count == (liveCounts[table] ?: 0L) })
    }

    private suspend fun requireRefusalMutations(event: Event, retained: RetainedCommandEvidence) =
        requireCommandMutations(event, retained, financial = false)

    private suspend fun requireFinancialMutations(event: Event, retained: RetainedCommandEvidence) {
        historyShapeV2(retained.jobs.isEmpty() && (retained.committed ||
            retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty()))
        val aggregateMutations = event.mutations.filter { it.tableTag == RuntimeHistoryTableV2.AGGREGATE.tag }
        val claimMutations = event.mutations.filter { it.tableTag == RuntimeHistoryTableV2.CLAIM.tag }
        historyShapeV2(aggregateMutations.size == retained.aggregateWrites.size && claimMutations.size == retained.claimChanges.size)
        for (write in retained.aggregateWrites) {
            val key = physicalKey(RuntimeHistoryTableV2.AGGREGATE, scopeKey, write.key.kind, write.key.id.value)
            val version = try { aggregateMutations.single { it.key.contentEquals(key) } } finally { key.fill(0) }
            historyShapeV2(version.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
            withAfter(version) { row ->
                val value = row.aggregate()
                try { historyShapeV2(value.scope == scopeKey && value.kind == write.key.kind && value.id == write.key.id.value &&
                    value.revision == write.storageGeneration.value && value.schema == write.schema &&
                    value.payloadHash == write.payloadDigest.value && value.payload.contentEquals(write.payload.copyBytes())) }
                finally { value.payload.fill(0) }
            }
        }
        for (change in retained.claimChanges) {
            val key = physicalKey(RuntimeHistoryTableV2.CLAIM, scopeKey, change.key.namespace, change.key.key)
            val version = try { claimMutations.single { it.key.contentEquals(key) } } finally { key.fill(0) }
            if (change.action == RetainedClaimAction.RELEASE) historyShapeV2(version.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
            else withAfter(version) { row -> val value = row.claim()
                historyShapeV2(value.scope == scopeKey && value.namespace == change.key.namespace && value.key == change.key.key &&
                    value.ownerId == change.ownerId.value) }
        }
        requireCommandMutations(event, retained, financial = true)
    }

    private suspend fun requireCommandMutations(event: Event, retained: RetainedCommandEvidence, financial: Boolean) {
        val tables = setOf(RuntimeHistoryTableV2.OPERATION, RuntimeHistoryTableV2.JOURNAL,
            RuntimeHistoryTableV2.AUDIT, RuntimeHistoryTableV2.OUTBOX, RuntimeHistoryTableV2.BRANCH)
        val extra = if (financial) retained.aggregateWrites.size + retained.claimChanges.size else 0
        val allowed = if (financial) tables + setOf(RuntimeHistoryTableV2.AGGREGATE, RuntimeHistoryTableV2.CLAIM) else tables
        historyShapeV2(event.mutations.size == 5 + extra && event.mutations.all { RuntimeHistoryTableV2.fromTag(it.tableTag) in allowed } &&
            tables.all { table -> event.mutations.count { it.tableTag == table.tag } == 1 } &&
            event.header.sequence > 1L && event.header.commandSequence == retained.sequence.value &&
            event.header.commandDigest == retained.journalHash && event.header.commandEpoch == retained.authorityEpoch.value &&
            event.intent.resources.all { it.selectorTag == 3 && it.preserveHold && it.originalEvidenceDigest == retained.semanticDigest })
        val previous = parentHeader(event)
        historyShapeV2(event.header.commandSequence == previous.commandSequence + 1 &&
            event.header.commandEpoch == previous.commandEpoch && event.header.roleCommitment == previous.roleCommitment &&
            event.header.recoveryCommitment == previous.recoveryCommitment)
        val branchVersion = event.one(RuntimeHistoryTableV2.BRANCH)
        val before = beforeVersion(RuntimeHistoryTableV2.BRANCH, branchVersion.key, event.header.sequence) ?: unavailable()
        val beforeBranch = withAfter(before) { it.branch() }
        withAfter(branchVersion) { row -> historyShapeV2(branchVersion.mutationKind == RuntimeHistoryMutationKindV2.UPDATE.tag &&
            row.branch() == beforeBranch.copy(revision = Revision(beforeBranch.revision).next().value,
                sequence = retained.sequence.value, journalHash = retained.journalHash.value)) }
        for (table in tables - RuntimeHistoryTableV2.BRANCH) {
            val version = event.one(table)
            historyShapeV2(version.version == 1L && version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag &&
                version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag && version.beforeRowId == null && version.beforeDigest == null)
        }
        withAfter(event.one(RuntimeHistoryTableV2.AUDIT)) { row ->
            val value = row.audit()
            historyShapeV2(value.scope == scopeKey && value.operationId == retained.operationId.value &&
                value.kind == "command.${retained.code}" && value.actorId == retained.originalActorId.value &&
                value.originalActorId == retained.originalActorId.value && value.policyRevision == retained.policyRevision.value &&
                value.recordedAt == retained.recordedAt.toString() && value.digest == retained.semanticDigest.value)
        }
        val upload = framedText(listOf("ukkera.journal-upload/v1", scope.branchId.value, retained.authorityEpoch.value.toString(),
            retained.sequence.value.toString(), retained.journalHash.value))
        try { withAfter(event.one(RuntimeHistoryTableV2.OUTBOX)) { row ->
            val value = row.outbox()
            try { historyShapeV2(value.scope == scopeKey && value.operationId == retained.operationId.value && value.ordinal == 0 &&
                value.kind == SYNC_JOB && value.body.contentEquals(upload) && value.bodyHash == sha256(upload).value) }
            finally { value.body.fill(0) }
        } } finally { upload.fill(0) }
    }

    private suspend fun readOriginal(event: Event): RetainedOriginalV2 {
        val id = event.operationId ?: unavailable()
        originals[id]?.let { return it }
        sharedRecordedPaymentCache?.original(event)?.let { cached ->
            originals[id] = cached
            return cached
        }
        val operation = withAfter(event.one(RuntimeHistoryTableV2.OPERATION)) {
            it.operation().also { row -> reserve(row.result.size.toLong() * 4L + 1_024L) }
        }
        val journal = try { withAfter(event.one(RuntimeHistoryTableV2.JOURNAL)) {
            // Complete original bytes, scalar/effect metadata and defensive decoder copies
            // stay charged while escaped literal DATA may retain this original.
            it.journal().also { row -> reserve(row.envelope.size.toLong() * 4L + 8_192L) }
        } }
        catch (failure: Throwable) { operation.result.fill(0); throw failure }
        try {
            historyShapeV2(operation.scope == scopeKey && journal.scope == scopeKey && operation.operationId == id.value &&
                journal.operationId == id.value && operation.actorId == event.intent.originalActorId?.value &&
                operation.digest == event.intent.originalRequestDigest.value && operation.epoch == event.header.commandEpoch &&
                journal.epoch == operation.epoch && operation.sequence == event.header.commandSequence && journal.sequence == operation.sequence &&
                journal.assignmentId == coordinates.assignmentId.value && journal.hash == event.header.commandDigest.value &&
                sha256(journal.envelope).value == journal.hash && sha256(operation.result).value == operation.resultHash)
            event.command?.let { capture -> historyShapeV2(operation.command == capture.commandName &&
                operation.commandVersion == capture.commandVersion && operation.actorId == capture.authorization.actorId.value &&
                capture.authorization.scope == scope && (event.approved || operation.authenticationId == capture.authorization.sessionId.value &&
                    operation.policyRevision == capture.authorization.policyRevision.value)) }
            val original = if (RetainedCommandFramesV2.isRoot(journal.envelope)) {
                historyShapeV2(event.imported == null && operation.outcome == "committed")
                val current = (caller.originalForKernel(id) as? RetainedOriginalV2.Streamed) ?: unavailable()
                val bytes = RetainedCommandFramesV2.encodeRoot(current.evidence.root)
                try { historyShapeV2(bytes.contentEquals(journal.envelope)) } finally { bytes.fill(0) }
                val identity = current.evidence.identity
                val result = current.evidence.result.copyBytes()
                try { historyShapeV2(identity.scope == scope && identity.assignmentId == coordinates.assignmentId &&
                    identity.authorityEpoch.value == operation.epoch && identity.sequence.value == operation.sequence &&
                    identity.producer.operationId == id && identity.producer.command == CommandKey(operation.command, operation.commandVersion) &&
                    identity.producer.originalActorId.value == operation.actorId && identity.producer.semanticDigest.value == operation.digest &&
                    identity.authenticationId.value == operation.authenticationId && identity.policyRevision.value == operation.policyRevision &&
                    identity.recordedAt.toString() == operation.committedAt && identity.previousJournalHash.value == journal.previousHash &&
                    identity.resultHash.value == operation.resultHash && current.evidence.journalHash.value == journal.hash &&
                    result.contentEquals(operation.result)) } finally { result.fill(0) }
                current
            } else RetainedOriginalV2.Legacy(decodeRetainedCommand(scope, id, operation, journal) ?: unavailable())
            if (original is RetainedOriginalV2.Legacy) {
                val imported = event.imported
                if (imported == null) historyShapeV2(original.evidence.nativeOriginalProvenance == null)
                else {
                    // Native raw sources retain their distinct literal import provenance.
                    // Pairing its authentic import capsule never recasts Start mirrors as
                    // employee-command authentication or a completed business proof.
                    val evidence = original.evidence
                    historyShapeV2(evidence.committed && evidence.nativeOriginalProvenance == imported.provenance &&
                        imported.producer == StreamedProducerIdentityV2(evidence.operationId, evidence.command,
                            evidence.originalActorId, evidence.semanticDigest) && imported.scope == evidence.scope &&
                        imported.provenance.runtimeParent.sequence.value == event.header.parentSequence &&
                        imported.provenance.runtimeParent.frameHash == event.header.parentDigest)
                }
            }
            historyShapeV2(originals.put(id, original) == null)
            sharedRecordedPaymentCache?.rememberOriginal(event, original)
            return original
        } finally { operation.result.fill(0); journal.envelope.fill(0) }
    }

    /** A completed observation cut groups the selected writes and claims of each
     * actual pinned streamed producer. Every requested literal is still compared,
     * and each producer's unmodified complete fragment/EOF verification must finish. */
    private suspend fun requireSelectedStreamedObservations(
        aggregates: Collection<RuntimeNativeLiteralAggregateSource>,
        claims: Collection<RuntimeNativeLiteralClaimSource>,
    ) {
        val bytes = 512L + 128L * (aggregates.size.toLong() + claims.size)
        if (bytes > RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES - retainedBytes) {
            // The implementation's grouping structures never add an admission limit.
            for (source in aggregates) {
                val original = source.original as? RetainedOriginalV2.Streamed ?: continue
                requireSelectedStreamedObservations(original.evidence, mapOf(source.row.key to source.row), emptyMap())
            }
            for (source in claims) {
                val original = source.original as? RetainedOriginalV2.Streamed ?: continue
                requireSelectedStreamedObservations(original.evidence, emptyMap(), mapOf(source.key to source.ownerId))
            }
            return
        }
        reserve(bytes)
        try {
            val writes = linkedMapOf<RetainedStreamedCommand, MutableMap<AggregateKey, StoredAggregate>>()
            val acquired = linkedMapOf<RetainedStreamedCommand, MutableMap<ClaimKey, DomainId>>()
            for (source in aggregates) {
                val original = source.original as? RetainedOriginalV2.Streamed ?: continue
                historyShapeV2(writes.getOrPut(original.evidence) { linkedMapOf() }.put(source.row.key, source.row) == null)
            }
            for (source in claims) {
                val original = source.original as? RetainedOriginalV2.Streamed ?: continue
                historyShapeV2(acquired.getOrPut(original.evidence) { linkedMapOf() }.put(source.key, source.ownerId) == null)
            }
            for (original in writes.keys + acquired.keys)
                requireSelectedStreamedObservations(original, writes[original].orEmpty(), acquired[original].orEmpty())
        } finally { release(bytes) }
    }

    private suspend fun requireSelectedStreamedObservations(original: RetainedStreamedCommand,
        writes: Map<AggregateKey, StoredAggregate>, claims: Map<ClaimKey, DomainId>) {
        val selectedWrites = mutableSetOf<AggregateKey>()
        val selectedClaims = mutableSetOf<ClaimKey>()
        original.frames { frame ->
            when (frame) {
                is RetainedCommandFrameV2.Write -> {
                    val write = frame.value
                    writes[write.key]?.let { row ->
                        historyShapeV2(selectedWrites.add(write.key) && write.storageGeneration == row.revision &&
                            write.schema == row.schema && write.payload == row.payload && write.payloadDigest == row.digest)
                    }
                }
                is RetainedCommandFrameV2.Claim -> {
                    val claim = frame.value
                    claims[claim.key]?.let { owner ->
                        historyShapeV2(selectedClaims.add(claim.key) &&
                            claim.action == RetainedClaimAction.ACQUIRE && claim.ownerId == owner)
                    }
                }
                else -> Unit
            }
        }
        historyShapeV2(selectedWrites == writes.keys && selectedClaims == claims.keys)
    }

    private suspend fun aggregateBefore(event: Event, key: AggregateKey,
        verifyStreamed: Boolean = true): RuntimeNativeLiteralAggregateSource? {
        val packedKey = physicalKey(RuntimeHistoryTableV2.AGGREGATE, scopeKey, key.kind, key.id.value)
        val version = try { beforeVersion(RuntimeHistoryTableV2.AGGREGATE, packedKey, event.header.sequence) } finally { packedKey.fill(0) }
            ?: return null
        val writer = earlierWriter(event, version)
        val original = readOriginal(writer)
        val row = withAfter(version) { value ->
            val aggregate = value.aggregate()
            try { historyShapeV2(aggregate.scope == scopeKey && aggregate.kind == key.kind && aggregate.id == key.id.value &&
                aggregate.payloadHash == sha256(aggregate.payload).value)
                reserve(aggregate.payload.size.toLong() * 2L + 512L)
                StoredAggregate(key, Revision(aggregate.revision), aggregate.schema, StoredBytes(aggregate.payload), PayloadDigest(aggregate.payloadHash))
            } finally { aggregate.payload.fill(0) }
        }
        if (!verifyStreamed && original is RetainedOriginalV2.Streamed)
            return RuntimeNativeLiteralAggregateSource(row, original, writer.header.sequence)
        var matched = 0
        fun compare(write: RetainedAggregateWrite) {
            if (write.key != key) return
            historyShapeV2(write.storageGeneration == row.revision && write.schema == row.schema &&
                write.payload == row.payload && write.payloadDigest == row.digest); matched++
        }
        when (original) {
            is RetainedOriginalV2.Legacy -> { historyShapeV2(original.evidence.committed); original.evidence.aggregateWrites.forEach(::compare) }
            is RetainedOriginalV2.Streamed -> original.evidence.frames { if (it is RetainedCommandFrameV2.Write) compare(it.value) }
        }
        historyShapeV2(matched == 1)
        return RuntimeNativeLiteralAggregateSource(row, original, writer.header.sequence)
    }

    private suspend fun claimBefore(event: Event, key: ClaimKey,
        verifyStreamed: Boolean = true): RuntimeNativeLiteralClaimSource? {
        val packedKey = physicalKey(RuntimeHistoryTableV2.CLAIM, scopeKey, key.namespace, key.key)
        val version = try { beforeVersion(RuntimeHistoryTableV2.CLAIM, packedKey, event.header.sequence) } finally { packedKey.fill(0) }
            ?: return null
        val writer = earlierWriter(event, version)
        val original = readOriginal(writer)
        val owner = withAfter(version) { value -> val claim = value.claim()
            historyShapeV2(claim.scope == scopeKey && claim.namespace == key.namespace && claim.key == key.key)
            DomainId(claim.ownerId)
        }
        if (!verifyStreamed && original is RetainedOriginalV2.Streamed)
            return RuntimeNativeLiteralClaimSource(key, owner, original, writer.header.sequence)
        var matched = 0
        fun compare(change: RetainedClaimChange) {
            if (change.key != key) return
            historyShapeV2(change.action == RetainedClaimAction.ACQUIRE && change.ownerId == owner); matched++
        }
        when (original) {
            is RetainedOriginalV2.Legacy -> { historyShapeV2(original.evidence.committed); original.evidence.claimChanges.forEach(::compare) }
            is RetainedOriginalV2.Streamed -> original.evidence.frames { if (it is RetainedCommandFrameV2.Claim) compare(it.value) }
        }
        historyShapeV2(matched == 1)
        return RuntimeNativeLiteralClaimSource(key, owner, original, writer.header.sequence)
    }

    private suspend fun earlierWriter(event: Event, version: RuntimeHistoryRowVersionRowV2): Event {
        val writer = if (checkpointSelection) checkpointWriter(version) else events[version.sequence] ?: unavailable()
        historyShapeV2(writer.header.sequence < event.header.sequence && writer.header.commandEpoch == event.header.commandEpoch &&
            writer.header.assignmentId == event.header.assignmentId && writer.header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY &&
            writer.operationId != event.operationId)
        return writer
    }

    private suspend fun beforeVersion(table: RuntimeHistoryTableV2, key: ByteArray, sequence: Long): RuntimeHistoryRowVersionRowV2? {
        val last = if (checkpointSelection) checkpointVersionBefore(table, key, sequence)
            else histories[token(table, key)]?.lastOrNull { it.sequence < sequence }
        return last?.takeUnless { it.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag }
    }

    private suspend fun noVersionBefore(table: RuntimeHistoryTableV2, key: ByteArray, sequence: Long): Boolean =
        if (checkpointSelection) checkpointVersionBefore(table, key, sequence) == null
        else histories[token(table, key)].orEmpty().none { it.sequence < sequence }

    private suspend fun parentHeader(event: Event): RuntimeHistoryEventHeaderV2 {
        if (!checkpointSelection) return (events[event.header.parentSequence] ?: unavailable()).header
        val header = event.header
        historyShapeV2(header.parentKind == 2 && header.parentSequence == header.sequence - 1 && header.parentSequence > 0L)
        checkpointHeaderReads++
        val parentEvent = frame.checkpointEvent(caller, header.parentSequence)
        // The parent pointer inside this authenticated header and the settled root's own
        // event digest are independent commitments; both must name the same event.
        historyShapeV2(parentEvent.header.sequence == header.parentSequence && parentEvent.digest == header.parentDigest &&
            parentEvent.header.installationGenesisDigest == header.installationGenesisDigest)
        return parentEvent.header
    }

    /** Last authenticated version of this physical key strictly before [sequence], with
     * tombstones. Absence is proved by the settled ordered range, never by a missing row. */
    private suspend fun checkpointVersionBefore(table: RuntimeHistoryTableV2, key: ByteArray,
        sequence: Long): RuntimeHistoryRowVersionRowV2? {
        historyShapeV2(checkpointSelection && sequence > 1L)
        reserve(RuntimeHistoryProfileV2.MAX_KEY_BYTES * 2L + 512L)
        checkpointVersionReads++
        val version = frame.checkpointVersionThrough(caller, table, key, sequence - 1) ?: return null
        checkpointVersions += version
        return version
    }

    /** Select one original at the settled cut. Its own event body, capsule, branch row and
     * every actual mutation predecessor are verified; no unrelated event is read. */
    private suspend fun checkpointSelectedOriginal(requested: RetainedCommandEvidence): Event? {
        checkpointSelection = true
        requireActualParentHead()
        checkpointHeaderReads++
        val witness = frame.checkpointOriginalEvent(caller, requested.operationId) ?: return null
        val event = checkpointLoadedEvent(witness, dependencies = true)
        val anchor = frame.earlierSourceHead(requested)
        historyShapeV2(event.operationId == requested.operationId &&
            (event.header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY || event.header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT) &&
            event.header.commandEpoch == requested.authorityEpoch.value && event.header.commandSequence == requested.sequence.value &&
            event.header.commandDigest == requested.journalHash && event.header.sequence <= parent.historySequence &&
            (anchor == null || anchor == event.recordedHead()))
        requireCheckpointPredecessors(event)
        requireActualParentHead()
        reportRuntimeHistoryStage(RuntimeHistoryDiagnosticStage.HISTORICAL_SOURCE_CHECKPOINT_SELECTED)
        return event
    }

    /** One-hop actual writer of an authenticated earlier version. Its body is verified and
     * the version must be byte-identical to the writer's own mutation at that ordinal. */
    private suspend fun checkpointWriter(version: RuntimeHistoryRowVersionRowV2): Event {
        checkpointHeaderReads++
        val witness = frame.checkpointEvent(caller, version.sequence)
        val writer = checkpointLoadedEvent(witness, dependencies = false)
        val own = writer.mutations.getOrNull(version.ordinal) ?: unavailable()
        historyShapeV2(sameMutation(own, version))
        return writer
    }

    /** One graph source selected by its own operation at or before the graph root. */
    private suspend fun checkpointOriginalById(id: OperationId, root: Event): Event? {
        checkpointHeaderReads++
        val witness = frame.checkpointOriginalEvent(caller, id) ?: return null
        if (witness.header.sequence > root.header.sequence) return null
        val event = checkpointLoadedEvent(witness, dependencies = true)
        historyShapeV2(event.operationId == id)
        requireCheckpointPredecessors(event)
        return event
    }

    private suspend fun earlierOriginal(selected: Event, id: OperationId): RetainedOriginalV2? {
        val event = if (checkpointSelection) {
            checkpointHeaderReads++
            val witness = frame.checkpointOriginalEvent(caller, id) ?: return null
            if (witness.header.sequence >= selected.header.sequence) return null
            checkpointLoadedEvent(witness, dependencies = false).also { historyShapeV2(it.operationId == id) }
        } else byOperation[id] ?: return null
        if (event.header.sequence >= selected.header.sequence || event.header.commandEpoch != selected.header.commandEpoch ||
            event.header.assignmentId != selected.header.assignmentId) return null
        return readOriginal(event)
    }

    /** Existing complete traversal for historical key enumeration only. */
    private suspend fun requireUnsupportedPrefix() {
        if (!checkpointSelection || !unsupportedPrefixPending) return
        unsupportedPrefixPending = false
        unsupportedPrefixRuns++
        authenticateHistory(unsupportedPrefixRequested)
    }

    private suspend fun checkpointLoadedEvent(witness: RuntimeHistorySelectedEventV2, dependencies: Boolean): Event {
        val header = witness.header
        checkpointEvents[header.sequence]?.let { cached ->
            historyShapeV2(cached.digest == witness.digest && cached.header.sequence == header.sequence &&
                cached.encodedBytes == witness.encodedBytes)
            if (!dependencies || cached.dependencies != null) return cached
        }
        if (!dependencies) {
            sharedRecordedPaymentCache?.event(witness)?.let { cached ->
                checkpointEvents[header.sequence] = cached
                return cached
            }
        }
        historyShapeV2(header.sequence > 1L && header.changeCount > 0 && header.parentKind == 2 &&
            header.parentSequence == header.sequence - 1 && header.purpose != RuntimeWritePurposeV2.ORIGINAL_INSTALLATION &&
            (header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY || header.purpose == RuntimeWritePurposeV2.COMMAND_REJECT))
        reserve(header.intentBytes.toLong() * 2L + header.factBytes.toLong() * 2L + 2048L)
        val capsuleBudget = 4L * (header.intentBytes.toLong() + header.dependencyBytes + header.factBytes)
        reserve(capsuleBudget)
        checkpointBodyReads++
        val event = try {
            frame.withSelectedHistoryBody(witness) { loaded, intent, capsule ->
                historyShapeV2(loaded.size == header.changeCount)
                val mutations = ArrayList<RuntimeHistoryRowVersionRowV2>(loaded.size)
                try {
                    loaded.forEachIndexed { ordinal, version ->
                        historyShapeV2(version.sequence == header.sequence && version.ordinal == ordinal)
                        val encoded = RuntimeHistoryCodecV2.encodeMutation(version)
                        try { reserve(encoded.size.toLong() + version.key.size * 5L + 256L) } finally { encoded.fill(0) }
                        mutations += version.copy(key = version.key.copyOf())
                    }
                    historyShapeV2(header.imageBytes == mutations.filter { it.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag }
                        .sumOf { checkNotNull(it.imageBytes).toLong() })
                    val approved = RuntimeActionApprovalEvidenceCodec.hasCommandProfile(capsule.facts)
                    val imported = if (RuntimeNativeOriginalImportEvidenceCodec.hasProfile(capsule.facts))
                        RuntimeNativeOriginalImportEvidenceCodec.decode(capsule.facts) else null
                    val command = when {
                        RuntimeCommandAuthorizationEvidenceCodec.hasProfile(capsule.facts) -> RuntimeCommandAuthorizationEvidenceCodec.decode(capsule.facts)
                        approved -> RuntimeActionApprovalEvidenceCodec.decodeCommand(capsule.facts).command()
                        else -> null
                    }
                    historyShapeV2((command == null) != (imported == null) && intent.originalOperationId != null &&
                        intent.originalRequestId == intent.originalOperationId)
                    command?.let { historyShapeV2(it.authorization.scope == scope && it.purposeTag == header.purpose.tag &&
                        it.capturedChanges == header.changeCount && it.operationId.value == intent.originalOperationId?.value &&
                        it.authorization.actorId == intent.originalActorId && it.semanticDigest == intent.originalRequestDigest) }
                    imported?.let { historyShapeV2(header.purpose == RuntimeWritePurposeV2.COMMAND_APPLY && it.scope == scope &&
                        it.capturedChanges == header.changeCount && it.producer.operationId.value == intent.originalOperationId?.value &&
                        it.producer.originalActorId == intent.originalActorId && it.producer.semanticDigest == intent.originalRequestDigest) }
                    historyShapeV2(mutations.count { it.tableTag == RuntimeHistoryTableV2.OPERATION.tag } == 1 &&
                        mutations.count { it.tableTag == RuntimeHistoryTableV2.JOURNAL.tag } == 1)
                    val fields = if (dependencies) {
                        reserve(header.dependencyBytes.toLong() * 16L + 8_192L)
                        runtimeFoodCheckDependencyFields(capsule.dependencies)
                    } else null
                    Event(header, witness.digest, intent, command, approved, imported, mutations, fields,
                        -1L, -1L, witness.encodedBytes)
                } catch (failure: Throwable) {
                    mutations.forEach { it.key.fill(0) }
                    throw failure
                }
            }
        } finally { release(capsuleBudget) }
        // A dependency-free copy may still be referenced; retire it until clear().
        checkpointEvents.put(header.sequence, event)?.let { replaced -> if (replaced !== event) checkpointRetired += replaced }
        requireCheckpointBranch(event)
        if (!dependencies) sharedRecordedPaymentCache?.rememberEvent(event)
        return event
    }

    /** The branch row at this event's own cut binds its command fields and commitments. */
    private suspend fun requireCheckpointBranch(event: Event) {
        val header = event.header
        val key = physicalKey(RuntimeHistoryTableV2.BRANCH, scopeKey)
        checkpointVersionReads++
        val version = try { frame.checkpointVersionThrough(caller, RuntimeHistoryTableV2.BRANCH, key, header.sequence) }
            finally { key.fill(0) } ?: unavailable()
        try {
            historyShapeV2(version.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
            val own = event.mutations.lastOrNull { it.tableTag == RuntimeHistoryTableV2.BRANCH.tag }
            if (own != null) historyShapeV2(sameMutation(own, version))
            else historyShapeV2(version.sequence < header.sequence)
            val after = withAfter(version) { it.branch() }
            historyShapeV2(after.scope == scopeKey && after.assignmentId == coordinates.assignmentId.value &&
                after.deviceId == coordinates.deviceId.value && after.epoch == header.commandEpoch &&
                after.sequence == header.commandSequence && after.journalHash == header.commandDigest.value &&
                RuntimeHistoryCodecV2.roleCommitment(after) == header.roleCommitment &&
                RuntimeHistoryCodecV2.recoveryCommitment(after) == header.recoveryCommitment)
        } finally { version.key.fill(0) }
    }

    /** Version continuity of the selected event's own mutations against the settled root.
     * Every versioned table, including JOURNAL, AUDIT and OUTBOX, uses its exact
     * physical-key version floor. JOURNAL additionally keeps its distinct insert-once
     * operation index: absent through the previous event and present at this one. */
    private suspend fun requireCheckpointPredecessors(event: Event) {
        val sequence = event.header.sequence
        val local = linkedMapOf<String, RuntimeHistoryRowVersionRowV2>()
        for (version in event.mutations) {
            currentCoroutineContext().ensureActive()
            val table = RuntimeHistoryTableV2.fromTag(version.tableTag)
            val token = token(table, version.key)
            if (table == RuntimeHistoryTableV2.JOURNAL) {
                val operation = checkNotNull(event.operationId)
                checkpointJournalReads++
                historyShapeV2(frame.checkpointJournalSequence(caller, operation) == sequence)
            }
            val prior = when {
                local.containsKey(token) -> local.getValue(token)
                RuntimeHistoryStateValues.hasVersions(table) -> checkpointVersionBefore(table, version.key, sequence)
                else -> null
            }
            if (prior == null) historyShapeV2(version.version == 1L && version.previousSequence == null)
            else {
                historyShapeV2(version.version == prior.version + 1 && version.previousSequence == prior.sequence &&
                    version.previousOrdinal == prior.ordinal && version.previousVersion == prior.version)
                if (version.mutationKind == RuntimeHistoryMutationKindV2.INSERT.tag)
                    historyShapeV2(prior.afterKind == RuntimeHistoryAfterKindV2.TOMBSTONE.tag)
                else historyShapeV2(prior.afterKind != RuntimeHistoryAfterKindV2.TOMBSTONE.tag &&
                    version.beforeRowId == prior.afterRowId && version.beforeDigest == prior.afterDigest)
            }
            local[token] = version
        }
    }

    private fun sameMutation(left: RuntimeHistoryRowVersionRowV2, right: RuntimeHistoryRowVersionRowV2): Boolean {
        val a = RuntimeHistoryCodecV2.encodeMutation(left)
        try {
            val b = RuntimeHistoryCodecV2.encodeMutation(right)
            try { return a.contentEquals(b) } finally { b.fill(0) }
        } finally { a.fill(0) }
    }

    private suspend fun <T> withAfter(version: RuntimeHistoryRowVersionRowV2, consume: (RuntimeHistoryRowViewV2) -> T): T {
        val immutable = version.afterKind == RuntimeHistoryAfterKindV2.RETAINED_IMMUTABLE.tag
        historyShapeV2(immutable || version.afterKind == RuntimeHistoryAfterKindV2.IMAGE.tag)
        val budget = if (immutable) 4L * RuntimeHistoryProfileV2.MAX_ROW_BYTES
            else checkNotNull(version.imageBytes).toLong() * 4L + 4L * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES
        reserve(budget)
        return try { frame.withHistoryAfter(version, scopeKey, consume) } finally { release(budget) }
    }

    /** At most one bounded original row is assembled; the event itself always streams. */
    private inner class ImageCursor(private val header: RuntimeHistoryEventHeaderV2) {
        private val images = mutableListOf<RuntimeHistoryRowVersionRowV2>()
        private var at = 0; private var copied = 0; private var bytes: ByteArray? = null; private var budget = 0L
        fun add(version: RuntimeHistoryRowVersionRowV2) { images += version }
        fun append(chunk: RuntimeHistoryChunkRowV2) {
            val start = chunk.ordinal.toLong() * RuntimeHistoryProfileV2.MAX_CHUNK_BYTES
            while (at < images.size) {
                val version = images[at]; val offset = checkNotNull(version.imageOffset); val size = checkNotNull(version.imageBytes)
                val from = maxOf(start, offset); val to = minOf(start + chunk.bytes.size, offset + size)
                if (from >= to) break
                if (bytes == null) { budget = size.toLong() * 4L; reserve(budget); bytes = ByteArray(size) }
                historyShapeV2(from - offset == copied.toLong())
                chunk.bytes.copyInto(checkNotNull(bytes), copied, (from - start).toInt(), (to - start).toInt()); copied += (to - from).toInt()
                if (copied != size) break
                val value = checkNotNull(bytes)
                var row: RuntimeHistoryRowViewV2? = null
                try {
                    val decoded = RuntimeHistoryRowViewV2(RuntimeHistoryRowCodecV2.decode(value)); row = decoded
                    historyShapeV2(sha256(value).value == version.afterDigest); requireHistoryAfterRow(version, decoded, scopeKey)
                    if (decoded.table == RuntimeHistoryTableV2.BRANCH) branch = decoded.branch()
                } finally { row?.clear(); value.fill(0); bytes = null; copied = 0; release(budget); budget = 0L }
                at++
            }
        }
        fun finish() { historyShapeV2(at == images.size && bytes == null && header.imageBytes == images.sumOf { checkNotNull(it.imageBytes).toLong() }) }
        fun clear() { bytes?.fill(0); bytes = null; if (budget != 0L) release(budget); budget = 0L; images.clear() }
    }

    fun clear() {
        if (checkpointSelection) try {
            if (retainedOriginalReadProfileEnabled()) reportRetainedOriginalReadProfile(
                "POS_HISTORICAL_SOURCE_SELECTION mode=checkpoint headers=$checkpointHeaderReads bodies=$checkpointBodyReads " +
                    "versions=$checkpointVersionReads journals=$checkpointJournalReads unsupported_prefix=$unsupportedPrefixRuns " +
                    "prefix_events=${localEvents.size} pages=$checkpointPages page_candidates=$checkpointPageCandidates " +
                    "pages_out_of_domain=$checkpointPagesOutOfDomain")
        } catch (_: Throwable) { /* Profiling cannot change source selection. */ }
        checkpointEvents.values.forEach { event -> event.mutations.forEach { it.key.fill(0) } }
        checkpointEvents.clear()
        checkpointRetired.forEach { event -> event.mutations.forEach { it.key.fill(0) } }
        checkpointRetired.clear()
        unsupportedPrefixPending = false
        unsupportedPrefixRequested = null
        checkpointVersions.forEach { it.key.fill(0) }
        checkpointVersions.clear()
        checkpointSelection = false
        localHistories.values.forEach { history -> history.forEach { it.key.fill(0) } }
        localHistories.clear()
        localEvents.clear()
        localByOperation.clear()
        originals.clear()
        selectedLegacyReader = null
        branch = null
        legacyGraphCommandCut = null
        authenticatedLegacyCut = null
    }
    private fun reserve(bytes: Long) { retainedBytes = historyAddV2(retainedBytes, bytes, RuntimeBusinessHistoryJoin.MAX_RETAINED_BYTES) }
    private fun release(bytes: Long) { historyShapeV2(bytes >= 0L && bytes <= retainedBytes); retainedBytes -= bytes }
    private fun Event.one(table: RuntimeHistoryTableV2): RuntimeHistoryRowVersionRowV2 =
        mutations.singleOrNull { it.tableTag == table.tag } ?: unavailable()
    private fun token(table: RuntimeHistoryTableV2, key: ByteArray): String {
        val prefix = table.tag.toString()
        val chars = CharArray(prefix.length + 1 + key.size * 2)
        for (i in prefix.indices) chars[i] = prefix[i]
        var out = prefix.length
        chars[out++] = ':'
        for (b in key) {
            val value = b.toInt() and 0xff
            chars[out++] = HEX_DIGITS[value ushr 4]
            chars[out++] = HEX_DIGITS[value and 0x0f]
        }
        return chars.concatToString()
    }
    private fun physicalKey(table: RuntimeHistoryTableV2, vararg values: String): ByteArray {
        val cells = values.map { value -> val bytes = value.encodeToByteArray(throwOnInvalidSequence = true)
            try { NativeHistoryPhysicalCellV2.Text(bytes) } finally { bytes.fill(0) } }
        return try { RuntimeHistoryRowCodecV2.encodeKey(table, cells) } finally { cells.forEach { it.clear() } }
    }
    private fun framedText(values: List<String>): ByteArray {
        val fields = values.map { it.encodeToByteArray(throwOnInvalidSequence = true) }
        return try { com.ukkera.pos.database.frame(fields) } finally { fields.forEach { it.fill(0) } }
    }
    private fun unavailable(): Nothing = throw RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.UNRESOLVED_PROTOCOL)
    private companion object {
        val HEX_DIGITS = "0123456789abcdef".toCharArray()
        const val PAGE_BATCH = 64
        const val ORDER_KIND = "sales.food.order"
        const val FOOD_IDENTITY = "sales.food.identity"
    }
}
