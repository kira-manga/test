package com.ukkera.pos.database

import com.ukkera.pos.recovery.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.UtcInstant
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
        val ageMillis = now.value.toEpochMilliseconds() - candidate.newestCommittedAt.value.toEpochMilliseconds()
        if (ageMillis < profile.effectiveRetentionWindowMillis) {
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
