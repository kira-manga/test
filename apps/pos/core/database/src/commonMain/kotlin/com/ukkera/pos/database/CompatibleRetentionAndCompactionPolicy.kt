package com.ukkera.pos.database

import com.ukkera.pos.recovery.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.UtcInstant
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.serialization.Serializable

/**
 * Configured local evidence retention policy (#38, #196, LF-CORE-05).
 * Always enforces the longest applicable configured window across receipt remedies,
 * supplier/accounting records, and legal/claim deadlines; never silently defaults to zero.
 */
@Serializable
public data class LocalEvidenceRetentionProfileV1(
    public val receiptRemedyWindowDays: Int,
    public val accountingRecordWindowDays: Int,
    public val legalClaimWindowDays: Int,
    public val minimumHotIndexTailCount: Long = 100L,
) {
    init {
        require(receiptRemedyWindowDays in 1..3_650) { "Receipt remedy retention must be 1..3650 days" }
        require(accountingRecordWindowDays in 1..3_650) { "Accounting retention must be 1..3650 days" }
        require(legalClaimWindowDays in 1..3_650) { "Legal claim retention must be 1..3650 days" }
        require(minimumHotIndexTailCount in 1L..1_000_000L)
    }

    /** Longest applicable configured retention window in days. */
    public val effectiveRetentionWindowDays: Int
        get() = maxOf(receiptRemedyWindowDays, accountingRecordWindowDays, legalClaimWindowDays)

    public val effectiveRetentionWindowMillis: Long
        get() = effectiveRetentionWindowDays.toLong() * 86_400_000L
}

@Serializable
public data class CompactionCandidateSegmentV1(
    public val authority: AuthorityIdentity,
    public val range: SequenceRange,
    public val newestCommittedAt: UtcInstant,
    public val coversOpenCustodyOrShift: Boolean,
    public val referencedByActiveRemedyOrClaim: Boolean,
    public val protectedArchiveEvidence: RecoveryEvidenceRef?,
)

@Serializable
public enum class CompactionRefusalReasonV1 {
    WRONG_BRANCH,
    DESTRUCTIVE_RESET_FORBIDDEN,
    ARCHIVE_PROOF_REQUIRED,
    WITHIN_RETENTION_WINDOW,
    HELD_OR_OBLIGATED_RANGE,
    OPEN_CUSTODY_OR_REMEDY_ACTIVE,
    PROTECTED_HOT_TAIL_RANGE,
    SEGMENT_NOT_IN_LOCAL_INDEX,
}

@Serializable
public sealed interface CompatibleCompactionOutcomeV1 {
    @Serializable
    public data class CompactedToProtectedArchive(
        public val updatedCoverage: HistoryCoverage,
        public val archivedRange: AvailableHistoryRange,
        public val preservedObligationCount: Int,
        public val preservedHoldCount: Int,
    ) : CompatibleCompactionOutcomeV1

    @Serializable
    public data class Refused(
        public val reason: CompactionRefusalReasonV1,
        public val coverage: HistoryCoverage,
    ) : CompatibleCompactionOutcomeV1
}

/**
 * Compatible history retention and archive-backed compaction policy (#38, #196).
 *
 * - Never performs destructive reset or cascade-deletes history for archived accounts/products.
 * - Never evicts original operation/receipt/claim history inside the longest configured window.
 * - Never compacts any range overlapping unresolved holds, preserved recovery obligations,
 *   open custody/shift records, or the protected recent hot tail.
 * - Moves eligible closed ranges from [AvailableHistorySource.VERIFIED_LOCAL_INDEX] to
 *   [AvailableHistorySource.VERIFIED_PROTECTED_ARCHIVE] ONLY with verified archive evidence so
 *   compatible historical readers continue to prove [CoverageAssessment.VERIFIED_COMPLETE].
 */
public class CompatibleRetentionCompactionPolicy(
    private val profile: LocalEvidenceRetentionProfileV1,
    private val verifier: RecoveryEvidenceVerifier,
) {
    public fun compactSegment(
        coverage: HistoryCoverage,
        admission: RecoveryAdmissionState,
        candidate: CompactionCandidateSegmentV1,
        now: UtcInstant,
        destructiveResetRequested: Boolean = false,
    ): CompatibleCompactionOutcomeV1 {
        if (destructiveResetRequested) {
            return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.DESTRUCTIVE_RESET_FORBIDDEN, coverage)
        }
        if (coverage.branchId != admission.branchId || candidate.authority.epoch.value < 0L) {
            return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.WRONG_BRANCH, coverage)
        }
        if (admission.holds.isNotEmpty() || admission.obligations.isNotEmpty()) {
            return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE, coverage)
        }
        if (candidate.coversOpenCustodyOrShift || candidate.referencedByActiveRemedyOrClaim) {
            return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE, coverage)
        }
        val age = now.value - candidate.newestCommittedAt.value
        if (age < profile.effectiveRetentionWindowMillis.milliseconds) {
            return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.WITHIN_RETENTION_WINDOW, coverage)
        }
        val archiveEvidence = candidate.protectedArchiveEvidence
            ?: return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED, coverage)

        val epochIndex = coverage.epochs.indexOfFirst { it.authority == candidate.authority }
        if (epochIndex < 0) {
            return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.SEGMENT_NOT_IN_LOCAL_INDEX, coverage)
        }
        val epoch = coverage.epochs[epochIndex]
        val headSeq = epoch.checkpoint.position.sequence.value
        if (candidate.range.last.value > (headSeq - profile.minimumHotIndexTailCount).coerceAtLeast(0L)) {
            return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.PROTECTED_HOT_TAIL_RANGE, coverage)
        }
        val localMatch = epoch.availableRanges.find {
            it.source == AvailableHistorySource.VERIFIED_LOCAL_INDEX &&
                it.range.first.value <= candidate.range.first.value &&
                it.range.last.value >= candidate.range.last.value
        } ?: return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.SEGMENT_NOT_IN_LOCAL_INDEX, coverage)

        val archivedRange = AvailableHistoryRange(
            range = candidate.range,
            source = AvailableHistorySource.VERIFIED_PROTECTED_ARCHIVE,
            evidence = archiveEvidence,
        )
        if (verifier.verify(HistoryRangeAssertion(epoch.checkpoint, archivedRange)) != EvidenceVerification.VERIFIED) {
            return CompatibleCompactionOutcomeV1.Refused(CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED, coverage)
        }

        // Split localMatch cleanly around candidate.range so zero sequence numbers are lost or duplicated.
        val replacement = mutableListOf<AvailableHistoryRange>()
        if (localMatch.range.first.value < candidate.range.first.value) {
            replacement += localMatch.copy(
                range = SequenceRange(localMatch.range.first, JournalSequence(candidate.range.first.value - 1L)),
            )
        }
        replacement += archivedRange
        if (candidate.range.last.value < localMatch.range.last.value) {
            replacement += localMatch.copy(
                range = SequenceRange(JournalSequence(candidate.range.last.value + 1L), localMatch.range.last),
            )
        }
        val updatedRanges = epoch.availableRanges.flatMap { existing ->
            if (existing == localMatch) replacement else listOf(existing)
        }.sortedBy { it.range.first.value }
        val updatedEpoch = epoch.copy(availableRanges = updatedRanges)
        val updatedEpochs = coverage.epochs.mapIndexed { idx, ep -> if (idx == epochIndex) updatedEpoch else ep }
        return CompatibleCompactionOutcomeV1.CompactedToProtectedArchive(
            updatedCoverage = coverage.copy(epochs = updatedEpochs),
            archivedRange = archivedRange,
            preservedObligationCount = admission.obligations.size,
            preservedHoldCount = admission.holds.size,
        )
    }
}

/**
 * Planned verified archive-backed compaction segment derived from an epoch's
 * [AvailableHistorySource.VERIFIED_LOCAL_INDEX] range (#693).
 */
@Serializable
public data class CompactionSegmentPlanV1(
    public val authority: AuthorityIdentity,
    public val range: SequenceRange,
)

/**
 * Outcome of applying [MasterHistoryCompactionPlannerV1] across eligible closed segments
 * while proving [CoverageAssessment.VERIFIED_COMPLETE] via [HistoryCoveragePolicy].
 */
@Serializable
public data class MasterHistoryCompactionResultV1(
    public val updatedCoverage: HistoryCoverage,
    public val compactedRanges: List<AvailableHistoryRange>,
    public val skippedRefusals: List<CompactionRefusalReasonV1>,
    public val coverageAssessment: CoverageAssessment,
)

/**
 * In-memory checkpoint-anchored multi-segment compaction planner and coverage-transition validator (#693).
 *
 * - Partitions [AvailableHistorySource.VERIFIED_LOCAL_INDEX] ranges below the protected hot tail
 *   into fixed-size closed segments (`segmentSize`, default 10,000 sequences) within
 *   [EpochHistoryCoverage]'s bounded range limit.
 * - Delegates every segment transition through [CompatibleRetentionCompactionPolicy] so retention
 *   windows, active holds/obligations, open custody/remedy barriers, hot-tail protection, and
 *   verified protected-archive proofs are enforced without destructive resets.
 * - Fail-closed on both pre- and post-compaction [HistoryCoveragePolicy.assess] checks so invalid
 *   or incomplete coverage never yields mutated coverage or reported compacted ranges.
 * - Note: this class validates coverage transitions in memory only; physical SQLite/archive
 *   pruning wiring is tracked separately under #693.
 */
public class MasterHistoryCompactionPlannerV1(
    private val profile: LocalEvidenceRetentionProfileV1,
    private val verifier: RecoveryEvidenceVerifier,
    private val segmentSize: Long = 10_000L,
) {
    init {
        require(segmentSize in 1L..1_000_000L) { "Compaction segment size must be 1..1_000_000" }
    }

    private val policy: CompatibleRetentionCompactionPolicy = CompatibleRetentionCompactionPolicy(profile, verifier)
    private val coveragePolicy: HistoryCoveragePolicy = HistoryCoveragePolicy(verifier)

    /** Lists contiguous local-index segments strictly below each epoch's protected hot tail. */
    public fun planEligibleHotTailSegments(coverage: HistoryCoverage): List<CompactionSegmentPlanV1> {
        val plans = mutableListOf<CompactionSegmentPlanV1>()
        for (epoch in coverage.epochs) {
            val headSeq = epoch.checkpoint.position.sequence.value
            val maxArchivable = (headSeq - profile.minimumHotIndexTailCount).coerceAtLeast(0L)
            if (maxArchivable <= 0L) continue
            // Splitting a local range into k archived segments + at most 1 remaining tail range
            // adds up to k extra ranges; cap below EpochHistoryCoverage's 4096-range limit.
            val maxNewRanges = (MAX_EPOCH_AVAILABLE_RANGES - epoch.availableRanges.size - 1).coerceAtLeast(0)
            var addedForEpoch = 0
            val sortedAvailable = epoch.availableRanges.sortedBy { it.range.first.value }
            for (available in sortedAvailable) {
                if (addedForEpoch >= maxNewRanges) break
                if (available.source != AvailableHistorySource.VERIFIED_LOCAL_INDEX) continue
                val first = available.range.first.value
                val last = minOf(available.range.last.value, maxArchivable)
                if (first > last) continue
                var cursor = first
                while (cursor <= last && addedForEpoch < maxNewRanges) {
                    val segEnd = if (last - cursor < segmentSize) last else cursor + (segmentSize - 1L)
                    plans += CompactionSegmentPlanV1(
                        authority = epoch.authority,
                        range = SequenceRange(JournalSequence(cursor), JournalSequence(segEnd)),
                    )
                    addedForEpoch++
                    if (segEnd == last) break
                    cursor = segEnd + 1L
                }
            }
        }
        return plans
    }

    /**
     * Applies [CompatibleRetentionCompactionPolicy.compactSegment] across [candidates] in
     * deterministic `(epoch, assignmentId, firstSequence, lastSequence)` order, failing closed
     * with unmutated [coverage] and empty `compactedRanges` if either pre- or post-compaction
     * [HistoryCoveragePolicy.assess] is not [CoverageAssessment.VERIFIED_COMPLETE].
     */
    public fun executeCompaction(
        coverage: HistoryCoverage,
        admission: RecoveryAdmissionState,
        candidates: List<CompactionCandidateSegmentV1>,
        observation: CoordinatedLookupObservation,
        now: UtcInstant,
    ): MasterHistoryCompactionResultV1 {
        val initialAssessment = coveragePolicy.assess(coverage, observation)
        if (initialAssessment != CoverageAssessment.VERIFIED_COMPLETE) {
            return MasterHistoryCompactionResultV1(
                updatedCoverage = coverage,
                compactedRanges = emptyList(),
                skippedRefusals = emptyList(),
                coverageAssessment = initialAssessment,
            )
        }
        var currentCoverage = coverage
        val compacted = mutableListOf<AvailableHistoryRange>()
        val refusals = mutableListOf<CompactionRefusalReasonV1>()
        val ordered = candidates.sortedWith(
            compareBy<CompactionCandidateSegmentV1> { it.authority.epoch.value }
                .thenBy { it.authority.assignmentId.value }
                .thenBy { it.range.first.value }
                .thenBy { it.range.last.value },
        )
        for (candidate in ordered) {
            val epoch = currentCoverage.epochs.find { it.authority == candidate.authority }
            if (epoch != null && epoch.availableRanges.size + 2 > MAX_EPOCH_AVAILABLE_RANGES) {
                refusals += CompactionRefusalReasonV1.SEGMENT_NOT_IN_LOCAL_INDEX
                continue
            }
            when (val outcome = policy.compactSegment(currentCoverage, admission, candidate, now)) {
                is CompatibleCompactionOutcomeV1.CompactedToProtectedArchive -> {
                    currentCoverage = outcome.updatedCoverage
                    compacted += outcome.archivedRange
                }
                is CompatibleCompactionOutcomeV1.Refused -> {
                    refusals += outcome.reason
                }
            }
        }
        val assessment = coveragePolicy.assess(currentCoverage, observation)
        if (assessment != CoverageAssessment.VERIFIED_COMPLETE) {
            return MasterHistoryCompactionResultV1(
                updatedCoverage = coverage,
                compactedRanges = emptyList(),
                skippedRefusals = refusals,
                coverageAssessment = assessment,
            )
        }
        return MasterHistoryCompactionResultV1(
            updatedCoverage = currentCoverage,
            compactedRanges = compacted,
            skippedRefusals = refusals,
            coverageAssessment = assessment,
        )
    }

    private companion object {
        private const val MAX_EPOCH_AVAILABLE_RANGES = 4096
    }
}
