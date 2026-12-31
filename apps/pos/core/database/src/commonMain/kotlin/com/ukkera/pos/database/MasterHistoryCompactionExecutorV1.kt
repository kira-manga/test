package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.AvailableHistoryRange
import com.ukkera.pos.recovery.CoordinatedLookupObservation
import com.ukkera.pos.recovery.CoverageAssessment
import com.ukkera.pos.recovery.HistoryCoverage
import com.ukkera.pos.recovery.HistoryCoveragePolicy
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.recovery.SequenceRange
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Binding Owner Decision #6 (#303 / #693 Phase 2) operational compaction retention guard.
 *
 * Enforces:
 * - `>= 90 days` full hot operational & return/warranty evidence retention,
 * - Full `4,096`-position AND `4 MiB` `journal_envelope` cursor-lag window (preserving `LAN-C11`/`C12`/`C16`),
 * - Indefinite protection of any open/unsettled/held records (`openSequenceFloor`, `protectedOperationIds`,
 *   and active holds/recovery obligations).
 */
@Serializable
public data class BranchOperationalCompactionPolicyV1(
    public val retentionProfile: LocalEvidenceRetentionProfileV1 = LocalEvidenceRetentionProfileV1(
        receiptRemedyWindowDays = MINIMUM_OPERATIONAL_HOT_DAYS,
        accountingRecordWindowDays = MINIMUM_OPERATIONAL_HOT_DAYS,
        legalClaimWindowDays = MINIMUM_OPERATIONAL_HOT_DAYS,
        minimumHotIndexTailCount = MINIMUM_CURSOR_LAG_POSITIONS,
    ),
    public val minimumCursorLagPositions: Long = MINIMUM_CURSOR_LAG_POSITIONS,
    public val minimumCursorLagBytes: Long = MINIMUM_CURSOR_LAG_BYTES,
    public val segmentSize: Long = DEFAULT_SEGMENT_SIZE,
) {
    init {
        require(retentionProfile.effectiveRetentionWindowDays >= MINIMUM_OPERATIONAL_HOT_DAYS) {
            "Operational hot retention must be >= $MINIMUM_OPERATIONAL_HOT_DAYS days (Decision #6 / #303)"
        }
        require(retentionProfile.minimumHotIndexTailCount >= MINIMUM_CURSOR_LAG_POSITIONS) {
            "Hot tail count must be >= $MINIMUM_CURSOR_LAG_POSITIONS positions (LAN-C11/C12/C16)"
        }
        require(minimumCursorLagPositions >= MINIMUM_CURSOR_LAG_POSITIONS) {
            "Cursor-lag position floor must be >= $MINIMUM_CURSOR_LAG_POSITIONS"
        }
        require(minimumCursorLagBytes >= MINIMUM_CURSOR_LAG_BYTES) {
            "Cursor-lag byte floor must be >= $MINIMUM_CURSOR_LAG_BYTES bytes (4 MiB)"
        }
        require(segmentSize in 1L..1_000_000L)
    }

    public companion object {
        public const val MINIMUM_OPERATIONAL_HOT_DAYS: Int = 90
        public const val MINIMUM_CURSOR_LAG_POSITIONS: Long = 4_096L
        public const val MINIMUM_CURSOR_LAG_BYTES: Long = 4_194_304L
        public const val DEFAULT_SEGMENT_SIZE: Long = 10_000L
    }
}

/**
 * Immutable operation-ID tombstone & cryptographic digest preserved across history compaction
 * so duplicate submissions (`operationId`) are always detected and never re-executed (#693 Phase 2).
 */
@Serializable
public data class CompactedOperationTombstoneV1(
    public val scope: String,
    public val operationId: String,
    public val epoch: Long,
    public val sequence: Long,
    public val actorId: String,
    public val command: String,
    public val commandVersion: Int,
    public val semanticDigest: String,
    public val outcome: String,
    public val resultHash: String,
    public val journalHash: String,
    public val previousJournalHash: String,
    public val committedAt: String,
)

@Serializable
public sealed interface TombstoneMatchV1 {
    @Serializable
    public data object NotCompacted : TombstoneMatchV1

    @Serializable
    public data class ExactReplay(public val tombstone: CompactedOperationTombstoneV1) : TombstoneMatchV1

    @Serializable
    public data class IdentityConflict(public val tombstone: CompactedOperationTombstoneV1) : TombstoneMatchV1
}

/**
 * Fail-closed immutable tombstone index for duplicate-after-compaction verification.
 */
@Serializable
public data class CompactedTombstoneIndexV1(
    public val scope: String,
    public val tombstones: List<CompactedOperationTombstoneV1>,
) {
    private val byOperationId: Map<String, CompactedOperationTombstoneV1> by lazy {
        tombstones.associateBy { it.operationId }
    }

    public fun verifyDuplicate(
        operationId: OperationId,
        actorId: DomainId,
        command: CommandKey,
        semanticDigest: PayloadDigest,
    ): TombstoneMatchV1 {
        val row = byOperationId[operationId.value] ?: return TombstoneMatchV1.NotCompacted
        val exact = row.actorId == actorId.value &&
            row.command == command.name &&
            row.commandVersion == command.version &&
            row.semanticDigest == semanticDigest.value
        return if (exact) TombstoneMatchV1.ExactReplay(row) else TombstoneMatchV1.IdentityConflict(row)
    }
}

/**
 * Deterministic LZ4-compressed, SHA-256-sealed protected archive segment emitted by
 * [MasterHistoryCompactionExecutorV1] before any hot-tail pruning is authorized.
 */
@Serializable
public data class CompactedArchiveSegmentV1(
    public val schemaVersion: Int = 1,
    public val scope: String,
    public val authority: AuthorityIdentity,
    public val firstSequence: Long,
    public val lastSequence: Long,
    public val firstPreviousJournalHash: String,
    public val lastJournalHash: String,
    public val rawPayloadBytes: Int,
    public val compressedPayloadHex: String,
    public val rawPayloadSha256: String,
    public val compressedPayloadSha256: String,
    public val tombstones: List<CompactedOperationTombstoneV1>,
    public val fragmentRowCount: Int,
    public val settledAggregateKeys: List<String> = emptyList(),
) {
    /** Verifies SHA-256 digests, decompresses deterministically, and returns the exact archived payload JSON. */
    public fun verifyAndDecompress(maxOutputBytes: Int = 64 * 1_024 * 1_024): String {
        val compressed = compactionHexToBytes(compressedPayloadHex)
        check(sha256(compressed).value == compressedPayloadSha256) { "compaction.archive.compressed_digest_mismatch" }
        val raw = DeterministicBlockCodecV1.decompress(compressed, rawPayloadBytes, maxOutputBytes)
        check(sha256(raw).value == rawPayloadSha256) { "compaction.archive.raw_digest_mismatch" }
        return raw.decodeToString()
    }
}

@Serializable
internal data class ArchivedOperationRecordV1(
    val tombstone: CompactedOperationTombstoneV1,
    val resultHex: String,
    val envelopeHex: String,
    val fragments: List<ArchivedFragmentRecordV1>,
)

@Serializable
internal data class ArchivedFragmentRecordV1(
    val ordinal: Long,
    val byteCount: Long,
    val payloadHex: String,
    val payloadHash: String,
)

internal data class CompactionArchiveReadBundleV1(
    val archivedRecords: List<ArchivedOperationRecordV1>,
    val settledAggregateKeys: List<String>,
    val openReservationCount: Int = 0,
    val openOrderOrCollectionCount: Int = 0,
) {
    val hasOpenOperationalRecords: Boolean
        get() = openReservationCount > 0 || openOrderOrCollectionCount > 0
}

@Serializable
public data class CompactionEligibilityWindowV1(
    public val headSequence: Long,
    public val positionProtectedFloor: Long,
    public val byteProtectedFloor: Long,
    public val ageProtectedFloor: Long,
    public val openRecordProtectedFloor: Long,
    public val effectiveProtectedFloor: Long,
    public val eligibleRange: SequenceRange?,
    public val eligibleOperationCount: Long,
    public val eligibleRawBytes: Long,
)

@Serializable
public sealed interface MasterPhysicalCompactionOutcomeV1 {
    @Serializable
    public data class Compacted(
        public val eligibility: CompactionEligibilityWindowV1,
        public val coverageResult: MasterHistoryCompactionResultV1,
        public val archiveSegment: CompactedArchiveSegmentV1,
        public val tombstoneIndex: CompactedTombstoneIndexV1,
        public val archivedRange: AvailableHistoryRange,
    ) : MasterPhysicalCompactionOutcomeV1

    @Serializable
    public data class NothingEligible(
        public val eligibility: CompactionEligibilityWindowV1,
    ) : MasterPhysicalCompactionOutcomeV1

    @Serializable
    public data class Refused(
        public val reason: CompactionRefusalReasonV1,
        public val eligibility: CompactionEligibilityWindowV1,
        public val coverageAssessment: CoverageAssessment,
    ) : MasterPhysicalCompactionOutcomeV1
}

/**
 * Checkpoint- and backup-gated Master history compaction executor (#693 Phase 2 / #303 Decision #6).
 *
 * Reads the real Room v10 `MasterRoomDatabase` (`operation_result`, `journal_envelope`,
 * `journal_fragment_v2`) inside a read-only connection, enforces every retention, cursor-lag,
 * open-record, hold/obligation, and verified-archive-proof boundary, seals a deterministic LZ4
 * archive segment with immutable operation-ID tombstones, and transitions [HistoryCoverage]
 * through [MasterHistoryCompactionPlannerV1] with fail-closed [CoverageAssessment.VERIFIED_COMPLETE].
 *
 * Live Room v10 immutable-fact SQLite triggers are NEVER weakened or bypassed in-place; physical
 * SQLite page reclamation operates via [materializeCompactedReplica] on an isolated compacted
 * database image + `VACUUM`.
 */
public class MasterHistoryCompactionExecutorV1(
    private val policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    private val verifier: RecoveryEvidenceVerifier,
) {
    private val planner: MasterHistoryCompactionPlannerV1 =
        MasterHistoryCompactionPlannerV1(policy.retentionProfile, verifier, policy.segmentSize)

    private val json: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    /**
     * Scans the Room v10 journal tail in read-only mode to compute the exact eligible cold prefix
     * strictly respecting:
     * 1. `>= 90 days` hot operational retention,
     * 2. `>= 4,096` protected trailing sequences,
     * 3. `>= 4 MiB` protected trailing `journal_envelope` bytes,
     * 4. Indefinite protection for `openRecordSequenceFloor` and `protectedOperationIds`.
     */
    internal suspend fun computeEligibility(
        database: MasterRoomDatabase,
        scope: BranchScope,
        authority: AuthorityIdentity,
        now: UtcInstant,
        openRecordSequenceFloor: Long? = null,
        protectedOperationIds: Set<OperationId> = emptySet(),
        ignoreStoreSyncOutbox: Boolean = true,
    ): CompactionEligibilityWindowV1 = database.useReaderConnection { connection ->
        connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
            computeEligibilityOnConnection(
                connection = connection,
                scope = scope,
                authority = authority,
                now = now,
                openRecordSequenceFloor = openRecordSequenceFloor,
                protectedOperationIds = protectedOperationIds,
                ignoreStoreSyncOutbox = ignoreStoreSyncOutbox,
            )
        }
    }

    /** Single-transaction eligibility read compatible with owned read-only rolled-back Room frames. */
    internal suspend fun computeEligibilityOnConnection(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity,
        now: UtcInstant,
        openRecordSequenceFloor: Long? = null,
        protectedOperationIds: Set<OperationId> = emptySet(),
        ignoreStoreSyncOutbox: Boolean = true,
    ): CompactionEligibilityWindowV1 {
        val scopeKey = scope.storageKey()
        val epoch = authority.epoch.value
        val cutoffMillis = now.value.toEpochMilliseconds() - policy.retentionProfile.effectiveRetentionWindowMillis

        // O(1) index-only bounds check: avoid materializing the journal when empty or within
        // the mandatory minimumCursorLagPositions trailing window (4,096 positions).
        val bounds = connection.usePrepared(
            """
            SELECT MIN(j.sequence), MAX(j.sequence)
            FROM journal_envelope j
            JOIN operation_result o
              ON o.scope = j.scope AND o.operationId = j.operationId
            WHERE j.scope = ? AND j.epoch = ?
            """.trimIndent(),
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            stmt.bindLong(2, epoch)
            if (stmt.step() && !stmt.isNull(0) && !stmt.isNull(1)) {
                stmt.getLong(0) to stmt.getLong(1)
            } else null
        }

        if (bounds == null) {
            return CompactionEligibilityWindowV1(
                headSequence = 0L,
                positionProtectedFloor = 1L,
                byteProtectedFloor = 1L,
                ageProtectedFloor = 1L,
                openRecordProtectedFloor = openRecordSequenceFloor ?: 1L,
                effectiveProtectedFloor = 1L,
                eligibleRange = null,
                eligibleOperationCount = 0L,
                eligibleRawBytes = 0L,
            )
        }

        val (firstSequence, headSequence) = bounds
        // Protect minimumCursorLagPositions + 1 trailing sequences (headSequence - minimumCursorLagPositions..headSequence)
        // so a client presenting lag == minimumCursorLagPositions still finds its previous.sequence anchor row.
        val positionProtectedFloor = (headSequence - policy.minimumCursorLagPositions).coerceAtLeast(1L)

        if (headSequence <= policy.minimumCursorLagPositions || positionProtectedFloor <= firstSequence) {
            val openFloor = openRecordSequenceFloor ?: firstSequence
            val effective = minOf(positionProtectedFloor, firstSequence, openFloor)
            return CompactionEligibilityWindowV1(
                headSequence = headSequence,
                positionProtectedFloor = positionProtectedFloor,
                byteProtectedFloor = firstSequence,
                ageProtectedFloor = firstSequence,
                openRecordProtectedFloor = openFloor,
                effectiveProtectedFloor = effective,
                eligibleRange = null,
                eligibleOperationCount = 0L,
                eligibleRawBytes = 0L,
            )
        }

        // Stream backward from headSequence to protect the full >= 4 MiB trailing journal_envelope window
        // without materializing the entire journal into heap.
        var tailBytes = 0L
        var byteProtectedFloor = firstSequence
        connection.usePrepared(
            """
            SELECT j.sequence, length(j.envelope)
            FROM journal_envelope j
            JOIN operation_result o
              ON o.scope = j.scope AND o.operationId = j.operationId
            WHERE j.scope = ? AND j.epoch = ?
            ORDER BY j.sequence DESC
            """.trimIndent(),
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            stmt.bindLong(2, epoch)
            while (stmt.step()) {
                val seq = stmt.getLong(0)
                tailBytes += stmt.getLong(1)
                byteProtectedFloor = seq
                if (tailBytes >= policy.minimumCursorLagBytes) break
            }
        }
        if (tailBytes < policy.minimumCursorLagBytes) {
            byteProtectedFloor = firstSequence
        }

        val tailProtectedFloor = minOf(positionProtectedFloor, byteProtectedFloor)

        // Stream forward only within j.sequence < tailProtectedFloor to find the first row
        // whose committedAt is within the >= 90-day hot window (cannot be pruned).
        var ageProtectedFloor = tailProtectedFloor
        if (tailProtectedFloor > firstSequence) {
            connection.usePrepared(
                """
                SELECT j.sequence, o.committedAt
                FROM journal_envelope j
                JOIN operation_result o
                  ON o.scope = j.scope AND o.operationId = j.operationId
                WHERE j.scope = ? AND j.epoch = ? AND j.sequence < ?
                ORDER BY j.sequence ASC
                """.trimIndent(),
            ) { stmt ->
                stmt.bindText(1, scopeKey)
                stmt.bindLong(2, epoch)
                stmt.bindLong(3, tailProtectedFloor)
                while (stmt.step()) {
                    val seq = stmt.getLong(0)
                    val committedMillis = UtcInstant.parseCanonical(stmt.getText(1)).value.toEpochMilliseconds()
                    if (committedMillis > cutoffMillis) {
                        ageProtectedFloor = seq
                        break
                    }
                }
            }
        }

        var openFloor = openRecordSequenceFloor ?: (headSequence + 1L)
        val candidateUpperBound = minOf(tailProtectedFloor, ageProtectedFloor, openFloor)
        if (candidateUpperBound > firstSequence) {
            val outboxFloor = if (ignoreStoreSyncOutbox) {
                connection.usePrepared(
                    """
                    SELECT MIN(j.sequence)
                    FROM journal_envelope j
                    JOIN outbox_intent oi
                      ON oi.scope = j.scope AND oi.operationId = j.operationId
                    WHERE j.scope = ? AND j.epoch = ? AND oi.kind != ? AND j.sequence < ?
                    """.trimIndent(),
                ) { stmt ->
                    stmt.bindText(1, scopeKey)
                    stmt.bindLong(2, epoch)
                    stmt.bindText(3, SYNC_JOB)
                    stmt.bindLong(4, candidateUpperBound)
                    if (stmt.step() && !stmt.isNull(0)) stmt.getLong(0) else null
                }
            } else {
                connection.usePrepared(
                    """
                    SELECT MIN(j.sequence)
                    FROM journal_envelope j
                    JOIN outbox_intent oi
                      ON oi.scope = j.scope AND oi.operationId = j.operationId
                    WHERE j.scope = ? AND j.epoch = ? AND j.sequence < ?
                    """.trimIndent(),
                ) { stmt ->
                    stmt.bindText(1, scopeKey)
                    stmt.bindLong(2, epoch)
                    stmt.bindLong(3, candidateUpperBound)
                    if (stmt.step() && !stmt.isNull(0)) stmt.getLong(0) else null
                }
            }
            if (outboxFloor != null && outboxFloor < openFloor) {
                openFloor = outboxFloor
            }
            for (opId in protectedOperationIds) {
                val seq = connection.usePrepared(
                    "SELECT sequence FROM journal_envelope WHERE scope = ? AND epoch = ? AND operationId = ?",
                ) { stmt ->
                    stmt.bindText(1, scopeKey)
                    stmt.bindLong(2, epoch)
                    stmt.bindText(3, opId.value)
                    if (stmt.step() && !stmt.isNull(0)) stmt.getLong(0) else null
                }
                if (seq != null && seq < openFloor) {
                    openFloor = seq
                }
            }
        }

        val effectiveProtectedFloor = minOf(positionProtectedFloor, byteProtectedFloor, ageProtectedFloor, openFloor)
        if (effectiveProtectedFloor <= firstSequence) {
            return CompactionEligibilityWindowV1(
                headSequence = headSequence,
                positionProtectedFloor = positionProtectedFloor,
                byteProtectedFloor = byteProtectedFloor,
                ageProtectedFloor = ageProtectedFloor,
                openRecordProtectedFloor = openFloor,
                effectiveProtectedFloor = effectiveProtectedFloor,
                eligibleRange = null,
                eligibleOperationCount = 0L,
                eligibleRawBytes = 0L,
            )
        }

        val stats = connection.usePrepared(
            """
            SELECT MIN(j.sequence), MAX(j.sequence), COUNT(*),
                   COALESCE(SUM(length(j.envelope) + length(o.result)), 0)
            FROM journal_envelope j
            JOIN operation_result o
              ON o.scope = j.scope AND o.operationId = j.operationId
            WHERE j.scope = ? AND j.epoch = ? AND j.sequence < ?
            """.trimIndent(),
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            stmt.bindLong(2, epoch)
            stmt.bindLong(3, effectiveProtectedFloor)
            if (stmt.step() && !stmt.isNull(0) && !stmt.isNull(1)) {
                longArrayOf(stmt.getLong(0), stmt.getLong(1), stmt.getLong(2), stmt.getLong(3))
            } else null
        }

        if (stats == null || stats[2] <= 0L) {
            return CompactionEligibilityWindowV1(
                headSequence = headSequence,
                positionProtectedFloor = positionProtectedFloor,
                byteProtectedFloor = byteProtectedFloor,
                ageProtectedFloor = ageProtectedFloor,
                openRecordProtectedFloor = openFloor,
                effectiveProtectedFloor = effectiveProtectedFloor,
                eligibleRange = null,
                eligibleOperationCount = 0L,
                eligibleRawBytes = 0L,
            )
        }

        return CompactionEligibilityWindowV1(
            headSequence = headSequence,
            positionProtectedFloor = positionProtectedFloor,
            byteProtectedFloor = byteProtectedFloor,
            ageProtectedFloor = ageProtectedFloor,
            openRecordProtectedFloor = openFloor,
            effectiveProtectedFloor = effectiveProtectedFloor,
            eligibleRange = SequenceRange(JournalSequence(stats[0]), JournalSequence(stats[1])),
            eligibleOperationCount = stats[2],
            eligibleRawBytes = stats[3],
        )
    }

    /**
     * Executes checkpoint-/backup-gated archive compaction for the eligible cold prefix of [database].
     *
     * [backupEvidenceFactory] receives the sealed [CompactedArchiveSegmentV1] (including its
     * SHA-256 digests and exact sequence bounds) and returns the [RecoveryEvidenceRef] proving that
     * the encrypted backup/archive has been durably stored; returning `null` or an unverified ref
     * causes fail-closed refusal with [CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED].
     */
    internal suspend fun executeArchiveCompaction(
        database: MasterRoomDatabase,
        scope: BranchScope,
        authority: AuthorityIdentity,
        coverage: HistoryCoverage,
        admission: RecoveryAdmissionState,
        observation: CoordinatedLookupObservation,
        now: UtcInstant,
        openRecordSequenceFloor: Long? = null,
        protectedOperationIds: Set<OperationId> = emptySet(),
        coversOpenCustodyOrShift: Boolean = false,
        referencedByActiveRemedyOrClaim: Boolean = false,
        backupEvidenceFactory: suspend (CompactedArchiveSegmentV1) -> RecoveryEvidenceRef?,
    ): MasterPhysicalCompactionOutcomeV1 {
        val eligibility = computeEligibility(
            database = database,
            scope = scope,
            authority = authority,
            now = now,
            openRecordSequenceFloor = openRecordSequenceFloor,
            protectedOperationIds = protectedOperationIds,
        )
        val range = eligibility.eligibleRange
            ?: return MasterPhysicalCompactionOutcomeV1.NothingEligible(eligibility)

        // Fail closed BEFORE archiving or invoking backupEvidenceFactory when branch mismatch,
        // active holds, open custody/shifts, or active remedies/claims forbid compaction.
        val preRefusalReason = when {
            admission.branchId != scope.branchId -> CompactionRefusalReasonV1.WRONG_BRANCH
            admission.holds.isNotEmpty() -> CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE
            coversOpenCustodyOrShift || referencedByActiveRemedyOrClaim ->
                CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE
            else -> null
        }
        if (preRefusalReason != null) {
            return MasterPhysicalCompactionOutcomeV1.Refused(
                reason = preRefusalReason,
                eligibility = eligibility,
                coverageAssessment = HistoryCoveragePolicy(verifier).assess(coverage, observation),
            )
        }

        val bundle = database.useReaderConnection { connection ->
            connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                readArchiveRecordsOnConnection(connection, scope, authority, range)
            }
        }
        return sealArchiveCompactionFromRecords(
            scope = scope,
            authority = authority,
            eligibility = eligibility,
            archivedRecords = bundle.archivedRecords,
            settledAggregateKeys = bundle.settledAggregateKeys,
            coverage = coverage,
            admission = admission,
            observation = observation,
            now = now,
            coversOpenCustodyOrShift = coversOpenCustodyOrShift,
            referencedByActiveRemedyOrClaim = referencedByActiveRemedyOrClaim,
            backupEvidenceFactory = backupEvidenceFactory,
        )
    }

    /** Single-transaction read of eligible archive rows for owned read-only rolled-back Room frames. */
    internal suspend fun readArchiveRecordsOnConnection(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity,
        range: SequenceRange,
    ): CompactionArchiveReadBundleV1 {
        val scopeKey = scope.storageKey()
        val epoch = authority.epoch.value
        val ops = connection.usePrepared(
            """
            SELECT j.sequence, j.operationId, j.previousHash, j.hash, j.envelope,
                   o.actorId, o.command, o.commandVersion, o.digest, o.outcome,
                   o.resultHash, o.committedAt, o.result, o.authenticationId, o.policyRevision,
                   j.assignmentId
            FROM journal_envelope j
            JOIN operation_result o
              ON o.scope = j.scope AND o.operationId = j.operationId
            WHERE j.scope = ? AND j.epoch = ? AND j.sequence BETWEEN ? AND ?
            ORDER BY j.sequence ASC
            """.trimIndent(),
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            stmt.bindLong(2, epoch)
            stmt.bindLong(3, range.first.value)
            stmt.bindLong(4, range.last.value)
            buildList {
                while (stmt.step()) {
                    val seq = stmt.getLong(0)
                    val opId = stmt.getText(1)
                    val prevHash = stmt.getText(2)
                    val jHash = stmt.getText(3)
                    val envBytes = stmt.getBlob(4)
                    val actorId = stmt.getText(5)
                    val cmd = stmt.getText(6)
                    val cmdVer = stmt.getLong(7).toInt()
                    val digest = stmt.getText(8)
                    val outcome = stmt.getText(9)
                    val resHash = stmt.getText(10)
                    val committedAt = stmt.getText(11)
                    val resBytes = stmt.getBlob(12)
                    val authId = stmt.getText(13)
                    val policyRev = stmt.getLong(14)
                    val assignmentId = stmt.getText(15)
                    check(sha256(envBytes).value == jHash) { "compaction.source.journal_hash_mismatch" }
                    check(sha256(resBytes).value == resHash) { "compaction.source.result_hash_mismatch" }
                    val tombstone = CompactedOperationTombstoneV1(
                        scope = scopeKey,
                        operationId = opId,
                        epoch = epoch,
                        sequence = seq,
                        actorId = actorId,
                        command = cmd,
                        commandVersion = cmdVer,
                        semanticDigest = digest,
                        outcome = outcome,
                        resultHash = resHash,
                        journalHash = jHash,
                        previousJournalHash = prevHash,
                        committedAt = committedAt,
                    )
                    val opRow = OperationRow(
                        scope = scopeKey, operationId = opId, actorId = actorId,
                        command = cmd, commandVersion = cmdVer, digest = digest, outcome = outcome,
                        result = resBytes, resultHash = resHash, sequence = seq, epoch = epoch,
                        committedAt = committedAt, authenticationId = authId, policyRevision = policyRev,
                    )
                    val jRow = JournalRow(
                        scope = scopeKey, sequence = seq, operationId = opId,
                        assignmentId = assignmentId, epoch = epoch, previousHash = prevHash,
                        hash = jHash, envelope = envBytes,
                    )
                    add(Triple(tombstone, opRow, jRow))
                }
            }
        }

        val compactedOpIds = ops.mapTo(HashSet()) { it.first.operationId }
        val candidateSettledKeys = linkedSetOf<String>()

        // 1. Collect settled historical aggregate keys from real retained journal envelopes
        //    (both legacy envelopes and streamed v2 fragments).
        for ((tombstone, opRow, jRow) in ops) {
            val isStreamedV2 = extractFramedEnvelopeTag(jRow.envelope) == "ukkera.journal/root/v2"
            if (isStreamedV2) {
                val parser = StockFrameStreamDecoderV2 { rawFrame ->
                    val decoded = RetainedCommandFramesV2.decode(rawFrame)
                    if (decoded is RetainedCommandFrameV2.Write && decoded.value.key.kind in SETTLED_COMPACTABLE_AGGREGATE_KINDS) {
                        candidateSettledKeys += "${decoded.value.key.kind}/${decoded.value.key.id.value}"
                    }
                }
                try {
                    connection.usePrepared(
                        "SELECT byteCount, payload, payloadHash FROM journal_fragment_v2 WHERE scope = ? AND operationId = ? ORDER BY ordinal ASC",
                    ) { stmt ->
                        stmt.bindText(1, scopeKey)
                        stmt.bindText(2, tombstone.operationId)
                        while (stmt.step()) {
                            val byteCount = stmt.getLong(0)
                            check(byteCount in 1L..STOCK_JOURNAL_FRAGMENT_BYTES_V2.toLong()) {
                                "compaction.fragment_size_invalid:${tombstone.operationId}"
                            }
                            val storedPayload = stmt.getBlob(1)
                            val plainPayload = StorageBlobCompressionV1.decode(
                                storedPayload,
                                STOCK_JOURNAL_FRAGMENT_BYTES_V2,
                                expectedLength = byteCount.toInt(),
                            )
                            if (plainPayload !== storedPayload) storedPayload.fill(0)
                            val payloadHash = stmt.getText(2)
                            try {
                                check(plainPayload.size.toLong() == byteCount && sha256(plainPayload).value == payloadHash) {
                                    "compaction.fragment_hash_mismatch:${tombstone.operationId}"
                                }
                                parser.append(plainPayload)
                            } finally {
                                plainPayload.fill(0)
                            }
                        }
                    }
                    parser.finish()
                } finally {
                    parser.clear()
                }
            } else {
                val decoded = runCatching {
                    decodeRetainedCommand(scope, OperationId(tombstone.operationId), opRow, jRow)
                }.getOrNull()
                if (decoded != null) {
                    for (write in decoded.aggregateWrites) {
                        if (write.key.kind in SETTLED_COMPACTABLE_AGGREGATE_KINDS) {
                            candidateSettledKeys += "${write.key.kind}/${write.key.id.value}"
                        }
                    }
                }
            }
        }

        // 2. Collect open/unknown reservations first so neither they nor their linked
        // allocations, orders, or collections can ever be pruned.
        val openReservationIds = HashSet<String>()
        val protectedLinkedKeys = HashSet<String>()
        connection.usePrepared(
            "SELECT recordKind, recordId, orderId, collectionId FROM stock_reservation_index_v2 WHERE scope = ? AND (status NOT IN (3, 4) OR exposure = 4)",
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            while (stmt.step()) {
                val kind = stmt.getText(0)
                val resId = stmt.getText(1)
                val orderId = stmt.getText(2)
                val collectionId = stmt.getText(3)
                openReservationIds += resId
                protectedLinkedKeys += "$kind/$resId"
                protectedLinkedKeys += "sales.order/$orderId"
                protectedLinkedKeys += "sales.collection/$collectionId"
            }
        }
        if (openReservationIds.isNotEmpty()) {
            connection.usePrepared(
                "SELECT recordKind, recordId, reservationId FROM stock_allocation_index_v2 WHERE scope = ?",
            ) { stmt ->
                stmt.bindText(1, scopeKey)
                while (stmt.step()) {
                    if (stmt.getText(2) in openReservationIds) {
                        protectedLinkedKeys += "${stmt.getText(0)}/${stmt.getText(1)}"
                    }
                }
            }
        }

        // Collect settled historical stock reservation/allocation index rows produced by compacted operations.
        connection.usePrepared("SELECT recordKind, recordId, producerOperationId, reservationId FROM stock_allocation_index_v2 WHERE scope = ?") { stmt ->
            stmt.bindText(1, scopeKey)
            while (stmt.step()) {
                val kind = stmt.getText(0)
                val id = stmt.getText(1)
                val producerOpId = stmt.getText(2)
                val resId = stmt.getText(3)
                if (producerOpId in compactedOpIds &&
                    resId !in openReservationIds &&
                    kind in SETTLED_COMPACTABLE_AGGREGATE_KINDS
                ) {
                    candidateSettledKeys += "$kind/$id"
                }
            }
        }
        connection.usePrepared("SELECT recordKind, recordId, producerOperationId FROM stock_reservation_index_v2 WHERE scope = ? AND status IN (3, 4) AND exposure != 4") { stmt ->
            stmt.bindText(1, scopeKey)
            while (stmt.step()) {
                val kind = stmt.getText(0)
                val id = stmt.getText(1)
                val producerOpId = stmt.getText(2)
                if (producerOpId in compactedOpIds && kind in SETTLED_COMPACTABLE_AGGREGATE_KINDS) {
                    candidateSettledKeys += "$kind/$id"
                }
            }
        }
        candidateSettledKeys.removeAll(protectedLinkedKeys)

        // 3. Exclude ANY aggregate key touched by hot operations (both v1 and streamed v2 across all epochs)
        // and verify sales.order / sales.collection candidates are actually settled/closed.
        if (candidateSettledKeys.isNotEmpty()) {
            val hotStreamedOpIds = mutableListOf<String>()
            connection.usePrepared(
                """
                SELECT j.sequence, j.operationId, j.previousHash, j.hash, j.envelope,
                       o.actorId, o.command, o.commandVersion, o.digest, o.outcome,
                       o.resultHash, o.committedAt, o.result, o.authenticationId, o.policyRevision,
                       j.assignmentId, j.epoch
                FROM journal_envelope j
                JOIN operation_result o
                  ON o.scope = j.scope AND o.operationId = j.operationId
                WHERE j.scope = ? AND (j.epoch != ? OR j.sequence > ?)
                """.trimIndent(),
            ) { stmt ->
                stmt.bindText(1, scopeKey)
                stmt.bindLong(2, epoch)
                stmt.bindLong(3, range.last.value)
                while (stmt.step()) {
                    val opIdStr = stmt.getText(1)
                    val rowEpoch = stmt.getLong(16)
                    val envelopeBytes = stmt.getBlob(4)
                    val opRow = OperationRow(
                        scope = scopeKey, operationId = opIdStr, actorId = stmt.getText(5),
                        command = stmt.getText(6), commandVersion = stmt.getLong(7).toInt(),
                        digest = stmt.getText(8), outcome = stmt.getText(9),
                        result = stmt.getBlob(12), resultHash = stmt.getText(10),
                        sequence = stmt.getLong(0), epoch = rowEpoch,
                        committedAt = stmt.getText(11), authenticationId = stmt.getText(13),
                        policyRevision = stmt.getLong(14),
                    )
                    val jRow = JournalRow(
                        scope = scopeKey, sequence = stmt.getLong(0), operationId = opIdStr,
                        assignmentId = stmt.getText(15), epoch = rowEpoch,
                        previousHash = stmt.getText(2), hash = stmt.getText(3),
                        envelope = envelopeBytes,
                    )
                    val rootTag = extractFramedEnvelopeTag(envelopeBytes)
                    when (rootTag) {
                        "ukkera.journal/root/v2" -> hotStreamedOpIds += opIdStr
                        "ukkera.journal/v1",
                        StorageBlobCompressionV1.JOURNAL_ENVELOPE_LZ4_TAG,
                        NativeOriginalRetainedCodecV1.JOURNAL_TAG -> {
                            val decoded = decodeRetainedCommand(scope, OperationId(opIdStr), opRow, jRow)
                                ?: error("compaction.hot_operation_decode_failed:$opIdStr")
                            for (write in decoded.aggregateWrites) {
                                candidateSettledKeys.remove("${write.key.kind}/${write.key.id.value}")
                            }
                        }
                        else -> {
                            // Non-framed synthetic test envelopes carry no retained aggregate writes.
                        }
                    }
                }
            }
            // Exclude every aggregate key written by hot streamed v2 operations via their retained fragments.
            for (hotOpId in hotStreamedOpIds) {
                val parser = StockFrameStreamDecoderV2 { rawFrame ->
                    val decoded = RetainedCommandFramesV2.decode(rawFrame)
                    if (decoded is RetainedCommandFrameV2.Write) {
                        candidateSettledKeys.remove("${decoded.value.key.kind}/${decoded.value.key.id.value}")
                    }
                }
                try {
                    connection.usePrepared(
                        "SELECT byteCount, payload, payloadHash FROM journal_fragment_v2 WHERE scope = ? AND operationId = ? ORDER BY ordinal ASC",
                    ) { stmt ->
                        stmt.bindText(1, scopeKey)
                        stmt.bindText(2, hotOpId)
                        while (stmt.step()) {
                            val byteCount = stmt.getLong(0)
                            check(byteCount in 1L..STOCK_JOURNAL_FRAGMENT_BYTES_V2.toLong()) {
                                "compaction.hot_fragment_size_invalid:$hotOpId"
                            }
                            val storedPayload = stmt.getBlob(1)
                            val plainPayload = StorageBlobCompressionV1.decode(
                                storedPayload,
                                STOCK_JOURNAL_FRAGMENT_BYTES_V2,
                                expectedLength = byteCount.toInt(),
                            )
                            if (plainPayload !== storedPayload) storedPayload.fill(0)
                            val payloadHash = stmt.getText(2)
                            try {
                                check(plainPayload.size.toLong() == byteCount && sha256(plainPayload).value == payloadHash) {
                                    "compaction.hot_fragment_hash_mismatch:$hotOpId"
                                }
                                parser.append(plainPayload)
                            } finally {
                                plainPayload.fill(0)
                            }
                        }
                    }
                    parser.finish()
                } finally {
                    parser.clear()
                }
            }
            // Verify sales.order / sales.collection candidates are actually settled/closed before pruning.
            val orderOrCollectionCandidates = candidateSettledKeys.filter {
                it.startsWith("sales.order/") || it.startsWith("sales.collection/")
            }
            for (candidateKey in orderOrCollectionCandidates) {
                val slash = candidateKey.indexOf('/')
                val kind = candidateKey.substring(0, slash)
                val id = candidateKey.substring(slash + 1)
                val settled = connection.usePrepared(
                    "SELECT payload FROM aggregate_state WHERE scope = ? AND kind = ? AND id = ?",
                ) { stmt ->
                    stmt.bindText(1, scopeKey)
                    stmt.bindText(2, kind)
                    stmt.bindText(3, id)
                    if (!stmt.step()) false else {
                        val stored = stmt.getBlob(0)
                        val plain = StorageBlobCompressionV1.decode(stored, MAX_STORED_BYTES)
                        if (plain !== stored) stored.fill(0)
                        val text = try { plain.decodeToString() } finally { plain.fill(0) }
                        isSettledOrderOrCollectionJson(kind, text)
                    }
                }
                if (!settled) candidateSettledKeys.remove(candidateKey)
            }
        }

        val records = ops.map { (tombstone, opRow, jRow) ->
            val fragments = connection.usePrepared(
                """
                SELECT ordinal, byteCount, payload, payloadHash
                FROM journal_fragment_v2
                WHERE scope = ? AND operationId = ?
                ORDER BY ordinal ASC
                """.trimIndent(),
            ) { stmt ->
                stmt.bindText(1, scopeKey)
                stmt.bindText(2, tombstone.operationId)
                buildList {
                    while (stmt.step()) {
                        val ordinal = stmt.getLong(0)
                        val byteCount = stmt.getLong(1)
                        check(byteCount in 1L..STOCK_JOURNAL_FRAGMENT_BYTES_V2.toLong()) {
                            "compaction.source.fragment_size_invalid"
                        }
                        val storedPayload = stmt.getBlob(2)
                        val plainPayload = StorageBlobCompressionV1.decode(
                            storedPayload,
                            STOCK_JOURNAL_FRAGMENT_BYTES_V2,
                            expectedLength = byteCount.toInt(),
                        )
                        if (plainPayload !== storedPayload) storedPayload.fill(0)
                        val payloadHash = stmt.getText(3)
                        try {
                            check(plainPayload.size.toLong() == byteCount && sha256(plainPayload).value == payloadHash) {
                                "compaction.source.fragment_hash_mismatch"
                            }
                            add(
                                ArchivedFragmentRecordV1(
                                    ordinal = ordinal,
                                    byteCount = byteCount,
                                    payloadHex = compactionBytesToHex(plainPayload),
                                    payloadHash = payloadHash,
                                ),
                            )
                        } finally {
                            plainPayload.fill(0)
                        }
                    }
                }
            }
            ArchivedOperationRecordV1(
                tombstone = tombstone,
                resultHex = compactionBytesToHex(opRow.result),
                envelopeHex = compactionBytesToHex(jRow.envelope),
                fragments = fragments,
            )
        }
        return CompactionArchiveReadBundleV1(
            archivedRecords = records,
            settledAggregateKeys = candidateSettledKeys.sorted(),
        )
    }

    /** Pure in-memory sealing and policy verification executed OUTSIDE owned Room frames/watchdogs. */
    internal suspend fun sealArchiveCompactionFromRecords(
        scope: BranchScope,
        authority: AuthorityIdentity,
        eligibility: CompactionEligibilityWindowV1,
        archivedRecords: List<ArchivedOperationRecordV1>,
        settledAggregateKeys: List<String>,
        coverage: HistoryCoverage,
        admission: RecoveryAdmissionState,
        observation: CoordinatedLookupObservation,
        now: UtcInstant,
        coversOpenCustodyOrShift: Boolean = false,
        referencedByActiveRemedyOrClaim: Boolean = false,
        backupEvidenceFactory: suspend (CompactedArchiveSegmentV1) -> RecoveryEvidenceRef?,
    ): MasterPhysicalCompactionOutcomeV1 {
        val range = eligibility.eligibleRange
            ?: return MasterPhysicalCompactionOutcomeV1.NothingEligible(eligibility)
        val preRefusalReason = when {
            admission.branchId != scope.branchId -> CompactionRefusalReasonV1.WRONG_BRANCH
            admission.holds.isNotEmpty() -> CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE
            coversOpenCustodyOrShift || referencedByActiveRemedyOrClaim ->
                CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE
            else -> null
        }
        if (preRefusalReason != null) {
            return MasterPhysicalCompactionOutcomeV1.Refused(
                reason = preRefusalReason,
                eligibility = eligibility,
                coverageAssessment = HistoryCoveragePolicy(verifier).assess(coverage, observation),
            )
        }
        val scopeKey = scope.storageKey()

        check(archivedRecords.isNotEmpty()) { "compaction.source.empty_segment" }
        // Verify contiguous hash-chain linkage across the archived prefix.
        for (idx in 1 until archivedRecords.size) {
            val prev = archivedRecords[idx - 1].tombstone
            val curr = archivedRecords[idx].tombstone
            check(curr.sequence == prev.sequence + 1L && curr.previousJournalHash == prev.journalHash) {
                "compaction.source.broken_journal_chain"
            }
        }

        val rawPayloadBytes = json.encodeToString(archivedRecords).encodeToByteArray()
        val compressedBytes = DeterministicBlockCodecV1.compress(rawPayloadBytes)
        val segment = CompactedArchiveSegmentV1(
            scope = scopeKey,
            authority = authority,
            firstSequence = archivedRecords.first().tombstone.sequence,
            lastSequence = archivedRecords.last().tombstone.sequence,
            firstPreviousJournalHash = archivedRecords.first().tombstone.previousJournalHash,
            lastJournalHash = archivedRecords.last().tombstone.journalHash,
            rawPayloadBytes = rawPayloadBytes.size,
            compressedPayloadHex = compactionBytesToHex(compressedBytes),
            rawPayloadSha256 = sha256(rawPayloadBytes).value,
            compressedPayloadSha256 = sha256(compressedBytes).value,
            tombstones = archivedRecords.map { it.tombstone },
            fragmentRowCount = archivedRecords.sumOf { it.fragments.size },
            settledAggregateKeys = settledAggregateKeys,
        )

        val newestCommittedAt = UtcInstant.parseCanonical(archivedRecords.last().tombstone.committedAt)
        val backupRef = backupEvidenceFactory(segment)
        val candidate = CompactionCandidateSegmentV1(
            authority = authority,
            range = range,
            newestCommittedAt = newestCommittedAt,
            coversOpenCustodyOrShift = coversOpenCustodyOrShift,
            referencedByActiveRemedyOrClaim = referencedByActiveRemedyOrClaim,
            protectedArchiveEvidence = backupRef,
        )

        val result = planner.executeCompaction(
            coverage = coverage,
            admission = admission,
            candidates = listOf(candidate),
            observation = observation,
            now = now,
        )
        if (result.coverageAssessment != CoverageAssessment.VERIFIED_COMPLETE || result.compactedRanges.isEmpty()) {
            val reason = result.skippedRefusals.firstOrNull() ?: CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED
            return MasterPhysicalCompactionOutcomeV1.Refused(
                reason = reason,
                eligibility = eligibility,
                coverageAssessment = result.coverageAssessment,
            )
        }

        return MasterPhysicalCompactionOutcomeV1.Compacted(
            eligibility = eligibility,
            coverageResult = result,
            archiveSegment = segment,
            tombstoneIndex = CompactedTombstoneIndexV1(scope = scopeKey, tombstones = segment.tombstones),
            archivedRange = result.compactedRanges.single(),
        )
    }

    /**
     * Materializes a freshly vacuumed compacted Room v10 replica database retaining:
     * - Exact `branch_authority`, `aggregate_state`, `unique_claim`, and `outbox_intent` rows for hot/live state,
     * - Full `operation_result`, `journal_envelope`, `journal_fragment_v2`, and `audit_event` rows for every
     *   hot sequence strictly above [compacted.archiveSegment.lastSequence],
     * - Physical space reclamation via `VACUUM` without altering or weakening any live Room v10 trigger.
     */
    internal suspend fun materializeCompactedHotReplica(
        source: MasterRoomDatabase,
        target: MasterRoomDatabase,
        compacted: MasterPhysicalCompactionOutcomeV1.Compacted,
    ): CompactedReplicaSummaryV1 {
        val scopeKey = compacted.archiveSegment.scope
        val epoch = compacted.archiveSegment.authority.epoch.value
        val prunedThroughSeq = compacted.archiveSegment.lastSequence
        val compactedOpIds = compacted.archiveSegment.tombstones.mapTo(HashSet()) { it.operationId }
        val settledAggKeys = compacted.archiveSegment.settledAggregateKeys.toHashSet()
        val prunedAggIds = HashSet<String>()
        var prunedAggregateCount = 0
        var prunedClaimCount = 0
        var prunedStockIndexCount = 0

        // Snapshot all rows to preserve from the source database inside a consistent read transaction.
        data class BranchSnapshot(
            val scope: String, val assignmentId: String, val deviceId: String,
            val revision: Long, val epoch: Long, val sequence: Long,
            val journalHash: String, val writable: Long, val recoveryJson: String,
        )
        data class AggregateSnapshot(
            val scope: String, val kind: String, val id: String,
            val revision: Long, val schema: String, val payload: ByteArray, val payloadHash: String,
        )
        data class ClaimSnapshot(
            val scope: String, val namespace: String, val key: String, val ownerId: String,
        )
        data class HotOperationSnapshot(
            val scope: String, val operationId: String, val actorId: String,
            val command: String, val commandVersion: Long, val digest: String,
            val outcome: String, val result: ByteArray, val resultHash: String,
            val sequence: Long, val epoch: Long, val committedAt: String,
            val authenticationId: String, val policyRevision: Long,
        )
        data class HotJournalSnapshot(
            val scope: String, val sequence: Long, val operationId: String,
            val assignmentId: String, val epoch: Long, val previousHash: String,
            val hash: String, val envelope: ByteArray,
        )
        data class HotFragmentSnapshot(
            val scope: String, val operationId: String, val ordinal: Long,
            val byteCount: Long, val payload: ByteArray, val payloadHash: String,
        )
        data class HotAuditSnapshot(
            val id: String, val scope: String, val operationId: String, val kind: String,
            val actorId: String, val originalActorId: String, val policyRevision: Long,
            val recordedAt: String, val digest: String,
        )
        data class HotOutboxSnapshot(
            val scope: String, val operationId: String, val ordinal: Long,
            val kind: String, val body: ByteArray, val bodyHash: String,
        )
        data class StockPositionSnapshot(
            val scope: String, val recordKind: String, val recordId: String,
            val aggregateGeneration: Long, val producerOperationId: String, val payloadHash: String,
            val skuId: String, val warehouseId: String, val ownership: Long, val ownerId: String,
            val custody: Long, val lotId: String, val serialId: String, val expiryMillis: Long?, val expiryOrder: Long,
        )
        data class StockAllocationSnapshot(
            val scope: String, val recordKind: String, val recordId: String,
            val aggregateGeneration: Long, val producerOperationId: String, val payloadHash: String,
            val reservationId: String, val allocationId: String, val lineId: String,
            val positionId: String, val holdReason: Long,
        )
        data class StockReservationSnapshot(
            val scope: String, val recordKind: String, val recordId: String,
            val aggregateGeneration: Long, val producerOperationId: String, val payloadHash: String,
            val orderId: String, val collectionId: String, val originalActorId: String,
            val status: Long, val exposure: Long, val expiresAtMillis: Long?,
        )
        data class StockValueSnapshot(
            val scope: String, val recordKind: String, val recordId: String,
            val aggregateGeneration: Long, val producerOperationId: String, val payloadHash: String,
            val poolId: String, val sourceId: String, val parentEventId: String,
            val issueId: String, val allocationId: String, val linkedPoolId: String, val eventOrdinal: Long,
        )
        data class ProtectedTwoKeySnapshot(
            val scope: String, val id: String,
            val schemaVersion: Long, val formatVersion: Long, val algorithm: String,
            val revision: Long, val keyId: String, val nonce: ByteArray, val ciphertextAndTag: ByteArray,
        )
        data class ProtectedThrottleSnapshot(
            val scope: String, val actorId: String, val dimensionKey: String,
            val schemaVersion: Long, val formatVersion: Long, val algorithm: String,
            val revision: Long, val keyId: String, val nonce: ByteArray, val ciphertextAndTag: ByteArray,
        )
        data class ProtectedAuthConfigSnapshot(
            val scope: String, val actorId: String, val loginKey: String,
            val schemaVersion: Long, val formatVersion: Long, val algorithm: String,
            val revision: Long, val keyId: String, val nonce: ByteArray, val ciphertextAndTag: ByteArray,
        )

        var branch: BranchSnapshot? = null
        val aggregates = mutableListOf<AggregateSnapshot>()
        val claims = mutableListOf<ClaimSnapshot>()
        val hotOps = mutableListOf<HotOperationSnapshot>()
        val hotJournals = mutableListOf<HotJournalSnapshot>()
        val hotFragments = mutableListOf<HotFragmentSnapshot>()
        val hotAudits = mutableListOf<HotAuditSnapshot>()
        val allOutboxes = mutableListOf<HotOutboxSnapshot>()
        val stockPositions = mutableListOf<StockPositionSnapshot>()
        val stockAllocations = mutableListOf<StockAllocationSnapshot>()
        val stockReservations = mutableListOf<StockReservationSnapshot>()
        val stockValues = mutableListOf<StockValueSnapshot>()
        val protectedAccounts = mutableListOf<ProtectedTwoKeySnapshot>()
        val protectedPolicies = mutableListOf<ProtectedTwoKeySnapshot>()
        val protectedAdmissions = mutableListOf<ProtectedTwoKeySnapshot>()
        val protectedThrottles = mutableListOf<ProtectedThrottleSnapshot>()
        val protectedAccessIssuances = mutableListOf<ProtectedTwoKeySnapshot>()
        val protectedAuthConfigs = mutableListOf<ProtectedAuthConfigSnapshot>()
        val protectedRefreshIssuances = mutableListOf<ProtectedTwoKeySnapshot>()
        val protectedAuthEvents = mutableListOf<ProtectedTwoKeySnapshot>()
        val protectedSessionArchives = mutableListOf<ProtectedTwoKeySnapshot>()
        val protectedActionApprovals = mutableListOf<ProtectedTwoKeySnapshot>()

        source.useReaderConnection { conn ->
            conn.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                usePrepared(
                    "SELECT scope, assignmentId, deviceId, revision, epoch, sequence, journalHash, writable, recoveryJson FROM branch_authority WHERE scope = ?",
                ) { s ->
                    s.bindText(1, scopeKey)
                    if (s.step()) {
                        branch = BranchSnapshot(
                            s.getText(0), s.getText(1), s.getText(2), s.getLong(3),
                            s.getLong(4), s.getLong(5), s.getText(6), s.getLong(7), s.getText(8),
                        )
                    }
                }
                usePrepared(
                    "SELECT scope, kind, id, revision, schema, payload, payloadHash FROM aggregate_state WHERE scope = ?",
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        val kind = s.getText(1)
                        val id = s.getText(2)
                        if ("$kind/$id" in settledAggKeys && kind in SETTLED_COMPACTABLE_AGGREGATE_KINDS) {
                            prunedAggregateCount++
                            prunedAggIds += id
                        } else {
                            aggregates += AggregateSnapshot(
                                s.getText(0), kind, id, s.getLong(3),
                                s.getText(4), s.getBlob(5), s.getText(6),
                            )
                        }
                    }
                }
                val retainedAggIds = aggregates.mapTo(HashSet()) { it.id }
                usePrepared(
                    "SELECT scope, namespace, `key`, ownerId FROM unique_claim WHERE scope = ?",
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        val ownerId = s.getText(3)
                        if (ownerId in prunedAggIds && ownerId !in retainedAggIds) {
                            prunedClaimCount++
                        } else {
                            claims += ClaimSnapshot(s.getText(0), s.getText(1), s.getText(2), ownerId)
                        }
                    }
                }
                usePrepared(
                    """
                    SELECT scope, operationId, actorId, command, commandVersion, digest, outcome, result, resultHash,
                           sequence, epoch, committedAt, authenticationId, policyRevision
                    FROM operation_result
                    WHERE scope = ? AND (epoch != ? OR sequence > ?)
                    ORDER BY epoch ASC, sequence ASC
                    """.trimIndent(),
                ) { s ->
                    s.bindText(1, scopeKey); s.bindLong(2, epoch); s.bindLong(3, prunedThroughSeq)
                    while (s.step()) {
                        hotOps += HotOperationSnapshot(
                            s.getText(0), s.getText(1), s.getText(2), s.getText(3), s.getLong(4),
                            s.getText(5), s.getText(6), s.getBlob(7), s.getText(8), s.getLong(9),
                            s.getLong(10), s.getText(11), s.getText(12), s.getLong(13),
                        )
                    }
                }
                usePrepared(
                    """
                    SELECT scope, sequence, operationId, assignmentId, epoch, previousHash, hash, envelope
                    FROM journal_envelope
                    WHERE scope = ? AND (epoch != ? OR sequence > ?)
                    ORDER BY epoch ASC, sequence ASC
                    """.trimIndent(),
                ) { s ->
                    s.bindText(1, scopeKey); s.bindLong(2, epoch); s.bindLong(3, prunedThroughSeq)
                    while (s.step()) {
                        hotJournals += HotJournalSnapshot(
                            s.getText(0), s.getLong(1), s.getText(2), s.getText(3),
                            s.getLong(4), s.getText(5), s.getText(6), s.getBlob(7),
                        )
                    }
                }
                val hotOpIdSet = hotOps.mapTo(HashSet()) { it.operationId }
                for (opId in hotOpIdSet) {
                    usePrepared(
                        "SELECT scope, operationId, ordinal, byteCount, payload, payloadHash FROM journal_fragment_v2 WHERE scope = ? AND operationId = ? ORDER BY ordinal ASC",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, opId)
                        while (s.step()) {
                            hotFragments += HotFragmentSnapshot(
                                s.getText(0), s.getText(1), s.getLong(2),
                                s.getLong(3), s.getBlob(4), s.getText(5),
                            )
                        }
                    }
                    usePrepared(
                        "SELECT id, scope, operationId, kind, actorId, originalActorId, policyRevision, recordedAt, digest FROM audit_event WHERE scope = ? AND operationId = ?",
                    ) { s ->
                        s.bindText(1, scopeKey); s.bindText(2, opId)
                        while (s.step()) {
                            hotAudits += HotAuditSnapshot(
                                s.getText(0), s.getText(1), s.getText(2), s.getText(3),
                                s.getText(4), s.getText(5), s.getLong(6), s.getText(7), s.getText(8),
                            )
                        }
                    }
                }
                // Copy ALL pending business outbox_intent rows plus hot-window SYNC_JOB rows (pruning
                // archived store-owned SYNC_JOB rows whose operation was compacted into the sealed archive).
                usePrepared(
                    "SELECT scope, operationId, ordinal, kind, body, bodyHash FROM outbox_intent WHERE scope = ? ORDER BY operationId ASC, ordinal ASC",
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        val row = HotOutboxSnapshot(
                            s.getText(0), s.getText(1), s.getLong(2),
                            s.getText(3), s.getBlob(4), s.getText(5),
                        )
                        if (row.operationId !in hotOpIdSet && row.kind == SYNC_JOB) continue
                        check(row.operationId in hotOpIdSet) { "compaction.replica.orphaned_outbox_intent" }
                        allOutboxes += row
                    }
                }
                // Copy all 4 derived relational stock index tables.
                usePrepared(
                    """
                    SELECT scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                           skuId, warehouseId, ownership, ownerId, custody, lotId, serialId, expiryMillis, expiryOrder
                    FROM stock_position_index_v2 WHERE scope = ?
                    """.trimIndent(),
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        stockPositions += StockPositionSnapshot(
                            s.getText(0), s.getText(1), s.getText(2), s.getLong(3), s.getText(4), s.getText(5),
                            s.getText(6), s.getText(7), s.getLong(8), s.getText(9), s.getLong(10),
                            s.getText(11), s.getText(12), if (s.isNull(13)) null else s.getLong(13), s.getLong(14),
                        )
                    }
                }
                usePrepared(
                    """
                    SELECT scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                           reservationId, allocationId, lineId, positionId, holdReason
                    FROM stock_allocation_index_v2 WHERE scope = ?
                    """.trimIndent(),
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        val kind = s.getText(1)
                        val recordId = s.getText(2)
                        val producerOp = s.getText(4)
                        if ("$kind/$recordId" in settledAggKeys && producerOp in compactedOpIds && kind in SETTLED_COMPACTABLE_AGGREGATE_KINDS) {
                            prunedStockIndexCount++
                        } else {
                            stockAllocations += StockAllocationSnapshot(
                                s.getText(0), kind, recordId, s.getLong(3), producerOp, s.getText(5),
                                s.getText(6), s.getText(7), s.getText(8), s.getText(9), s.getLong(10),
                            )
                        }
                    }
                }
                usePrepared(
                    """
                    SELECT scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                           orderId, collectionId, originalActorId, status, exposure, expiresAtMillis
                    FROM stock_reservation_index_v2 WHERE scope = ?
                    """.trimIndent(),
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        val kind = s.getText(1)
                        val recordId = s.getText(2)
                        val producerOp = s.getText(4)
                        val status = s.getLong(9)
                        val exposure = s.getLong(10)
                        if ("$kind/$recordId" in settledAggKeys && producerOp in compactedOpIds && (status == 3L || status == 4L) && exposure != 4L && kind in SETTLED_COMPACTABLE_AGGREGATE_KINDS) {
                            prunedStockIndexCount++
                        } else {
                            stockReservations += StockReservationSnapshot(
                                s.getText(0), kind, recordId, s.getLong(3), producerOp, s.getText(5),
                                s.getText(6), s.getText(7), s.getText(8), status, exposure,
                                if (s.isNull(11)) null else s.getLong(11),
                            )
                        }
                    }
                }
                usePrepared(
                    """
                    SELECT scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                           poolId, sourceId, parentEventId, issueId, allocationId, linkedPoolId, eventOrdinal
                    FROM stock_value_index_v2 WHERE scope = ?
                    """.trimIndent(),
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        val kind = s.getText(1)
                        val recordId = s.getText(2)
                        val producerOp = s.getText(4)
                        if ("$kind/$recordId" in settledAggKeys && producerOp in compactedOpIds && kind in SETTLED_COMPACTABLE_AGGREGATE_KINDS) {
                            prunedStockIndexCount++
                        } else {
                            stockValues += StockValueSnapshot(
                                s.getText(0), kind, recordId, s.getLong(3), producerOp, s.getText(5),
                                s.getText(6), s.getText(7), s.getText(8), s.getText(9), s.getText(10), s.getText(11), s.getLong(12),
                            )
                        }
                    }
                }
                // Copy all 10 protected_* security tables.
                suspend fun readTwoKey(table: String, idCol: String, dest: MutableList<ProtectedTwoKeySnapshot>) {
                    usePrepared(
                        "SELECT scope, `$idCol`, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag FROM `$table` WHERE scope = ?",
                    ) { s ->
                        s.bindText(1, scopeKey)
                        while (s.step()) {
                            dest += ProtectedTwoKeySnapshot(
                                s.getText(0), s.getText(1), s.getLong(2), s.getLong(3),
                                s.getText(4), s.getLong(5), s.getText(6), s.getBlob(7), s.getBlob(8),
                            )
                        }
                    }
                }
                readTwoKey("protected_local_account", "actorId", protectedAccounts)
                readTwoKey("protected_effective_policy", "actorId", protectedPolicies)
                readTwoKey("protected_device_admission", "deviceId", protectedAdmissions)
                readTwoKey("protected_local_access_issuance", "sessionId", protectedAccessIssuances)
                readTwoKey("protected_local_refresh_issuance", "sessionId", protectedRefreshIssuances)
                readTwoKey("protected_local_auth_event", "eventId", protectedAuthEvents)
                readTwoKey("protected_local_session_archive", "sessionId", protectedSessionArchives)
                readTwoKey("protected_local_action_approval", "approvalId", protectedActionApprovals)
                usePrepared(
                    "SELECT scope, actorId, dimensionKey, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag FROM protected_login_throttle WHERE scope = ?",
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        protectedThrottles += ProtectedThrottleSnapshot(
                            s.getText(0), s.getText(1), s.getText(2), s.getLong(3), s.getLong(4),
                            s.getText(5), s.getLong(6), s.getText(7), s.getBlob(8), s.getBlob(9),
                        )
                    }
                }
                usePrepared(
                    "SELECT scope, actorId, loginKey, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag FROM protected_local_auth_configuration WHERE scope = ?",
                ) { s ->
                    s.bindText(1, scopeKey)
                    while (s.step()) {
                        protectedAuthConfigs += ProtectedAuthConfigSnapshot(
                            s.getText(0), s.getText(1), s.getText(2), s.getLong(3), s.getLong(4),
                            s.getText(5), s.getLong(6), s.getText(7), s.getBlob(8), s.getBlob(9),
                        )
                    }
                }
            }
        }

        val b = checkNotNull(branch) { "compaction.replica.missing_branch_authority" }
        target.useWriterConnection { conn ->
            conn.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                usePrepared(
                    "INSERT INTO branch_authority(scope, assignmentId, deviceId, revision, epoch, sequence, journalHash, writable, recoveryJson) VALUES(?,?,?,?,?,?,?,?,?)",
                ) { s ->
                    s.bindText(1, b.scope); s.bindText(2, b.assignmentId); s.bindText(3, b.deviceId)
                    s.bindLong(4, b.revision); s.bindLong(5, b.epoch); s.bindLong(6, b.sequence)
                    s.bindText(7, b.journalHash); s.bindLong(8, b.writable); s.bindText(9, b.recoveryJson)
                    s.step()
                }
                for (agg in aggregates) {
                    // Respect aggregate_revision_insert (initial revision=1) and advance sequentially if >1.
                    usePrepared(
                        "INSERT INTO aggregate_state(scope, kind, id, revision, schema, payload, payloadHash) VALUES(?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, agg.scope); s.bindText(2, agg.kind); s.bindText(3, agg.id)
                        s.bindLong(4, 1L); s.bindText(5, agg.schema); s.bindBlob(6, agg.payload); s.bindText(7, agg.payloadHash)
                        s.step()
                    }
                    for (rev in 2L..agg.revision) {
                        usePrepared(
                            "UPDATE aggregate_state SET revision = ?, schema = ?, payload = ?, payloadHash = ? WHERE scope = ? AND kind = ? AND id = ?",
                        ) { s ->
                            s.bindLong(1, rev); s.bindText(2, agg.schema); s.bindBlob(3, agg.payload); s.bindText(4, agg.payloadHash)
                            s.bindText(5, agg.scope); s.bindText(6, agg.kind); s.bindText(7, agg.id)
                            s.step()
                        }
                    }
                }
                for (c in claims) {
                    usePrepared("INSERT INTO unique_claim(scope, namespace, `key`, ownerId) VALUES(?,?,?,?)") { s ->
                        s.bindText(1, c.scope); s.bindText(2, c.namespace); s.bindText(3, c.key); s.bindText(4, c.ownerId)
                        s.step()
                    }
                }
                for (op in hotOps) {
                    usePrepared(
                        """
                        INSERT INTO operation_result(scope, operationId, actorId, command, commandVersion, digest, outcome, result, resultHash,
                                                     sequence, epoch, committedAt, authenticationId, policyRevision)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, op.scope); s.bindText(2, op.operationId); s.bindText(3, op.actorId)
                        s.bindText(4, op.command); s.bindLong(5, op.commandVersion); s.bindText(6, op.digest)
                        s.bindText(7, op.outcome); s.bindBlob(8, op.result); s.bindText(9, op.resultHash)
                        s.bindLong(10, op.sequence); s.bindLong(11, op.epoch); s.bindText(12, op.committedAt)
                        s.bindText(13, op.authenticationId); s.bindLong(14, op.policyRevision)
                        s.step()
                    }
                }
                for (j in hotJournals) {
                    usePrepared(
                        "INSERT INTO journal_envelope(scope, sequence, operationId, assignmentId, epoch, previousHash, hash, envelope) VALUES(?,?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, j.scope); s.bindLong(2, j.sequence); s.bindText(3, j.operationId)
                        s.bindText(4, j.assignmentId); s.bindLong(5, j.epoch); s.bindText(6, j.previousHash)
                        s.bindText(7, j.hash); s.bindBlob(8, j.envelope)
                        s.step()
                    }
                }
                for (f in hotFragments) {
                    usePrepared(
                        "INSERT INTO journal_fragment_v2(scope, operationId, ordinal, byteCount, payload, payloadHash) VALUES(?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, f.scope); s.bindText(2, f.operationId); s.bindLong(3, f.ordinal)
                        s.bindLong(4, f.byteCount); s.bindBlob(5, f.payload); s.bindText(6, f.payloadHash)
                        s.step()
                    }
                }
                for (a in hotAudits) {
                    usePrepared(
                        "INSERT INTO audit_event(id, scope, operationId, kind, actorId, originalActorId, policyRevision, recordedAt, digest) VALUES(?,?,?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, a.id); s.bindText(2, a.scope); s.bindText(3, a.operationId); s.bindText(4, a.kind)
                        s.bindText(5, a.actorId); s.bindText(6, a.originalActorId); s.bindLong(7, a.policyRevision)
                        s.bindText(8, a.recordedAt); s.bindText(9, a.digest)
                        s.step()
                    }
                }
                for (o in allOutboxes) {
                    usePrepared(
                        "INSERT INTO outbox_intent(scope, operationId, ordinal, kind, body, bodyHash) VALUES(?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, o.scope); s.bindText(2, o.operationId); s.bindLong(3, o.ordinal)
                        s.bindText(4, o.kind); s.bindBlob(5, o.body); s.bindText(6, o.bodyHash)
                        s.step()
                    }
                }
                for (sp in stockPositions) {
                    usePrepared(
                        """
                        INSERT INTO stock_position_index_v2(scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                                                            skuId, warehouseId, ownership, ownerId, custody, lotId, serialId, expiryMillis, expiryOrder)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, sp.scope); s.bindText(2, sp.recordKind); s.bindText(3, sp.recordId)
                        s.bindLong(4, sp.aggregateGeneration); s.bindText(5, sp.producerOperationId); s.bindText(6, sp.payloadHash)
                        s.bindText(7, sp.skuId); s.bindText(8, sp.warehouseId); s.bindLong(9, sp.ownership)
                        s.bindText(10, sp.ownerId); s.bindLong(11, sp.custody); s.bindText(12, sp.lotId)
                        s.bindText(13, sp.serialId)
                        if (sp.expiryMillis == null) s.bindNull(14) else s.bindLong(14, sp.expiryMillis)
                        s.bindLong(15, sp.expiryOrder)
                        s.step()
                    }
                }
                for (sa in stockAllocations) {
                    usePrepared(
                        """
                        INSERT INTO stock_allocation_index_v2(scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                                                              reservationId, allocationId, lineId, positionId, holdReason)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, sa.scope); s.bindText(2, sa.recordKind); s.bindText(3, sa.recordId)
                        s.bindLong(4, sa.aggregateGeneration); s.bindText(5, sa.producerOperationId); s.bindText(6, sa.payloadHash)
                        s.bindText(7, sa.reservationId); s.bindText(8, sa.allocationId); s.bindText(9, sa.lineId)
                        s.bindText(10, sa.positionId); s.bindLong(11, sa.holdReason)
                        s.step()
                    }
                }
                for (sr in stockReservations) {
                    usePrepared(
                        """
                        INSERT INTO stock_reservation_index_v2(scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                                                               orderId, collectionId, originalActorId, status, exposure, expiresAtMillis)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, sr.scope); s.bindText(2, sr.recordKind); s.bindText(3, sr.recordId)
                        s.bindLong(4, sr.aggregateGeneration); s.bindText(5, sr.producerOperationId); s.bindText(6, sr.payloadHash)
                        s.bindText(7, sr.orderId); s.bindText(8, sr.collectionId); s.bindText(9, sr.originalActorId)
                        s.bindLong(10, sr.status); s.bindLong(11, sr.exposure)
                        if (sr.expiresAtMillis == null) s.bindNull(12) else s.bindLong(12, sr.expiresAtMillis)
                        s.step()
                    }
                }
                for (sv in stockValues) {
                    usePrepared(
                        """
                        INSERT INTO stock_value_index_v2(scope, recordKind, recordId, aggregateGeneration, producerOperationId, payloadHash,
                                                         poolId, sourceId, parentEventId, issueId, allocationId, linkedPoolId, eventOrdinal)
                        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                    ) { s ->
                        s.bindText(1, sv.scope); s.bindText(2, sv.recordKind); s.bindText(3, sv.recordId)
                        s.bindLong(4, sv.aggregateGeneration); s.bindText(5, sv.producerOperationId); s.bindText(6, sv.payloadHash)
                        s.bindText(7, sv.poolId); s.bindText(8, sv.sourceId); s.bindText(9, sv.parentEventId)
                        s.bindText(10, sv.issueId); s.bindText(11, sv.allocationId); s.bindText(12, sv.linkedPoolId)
                        s.bindLong(13, sv.eventOrdinal)
                        s.step()
                    }
                }
                suspend fun writeTwoKeyDirect(table: String, idCol: String, rows: List<ProtectedTwoKeySnapshot>) {
                    for (r in rows) {
                        usePrepared(
                            "INSERT INTO `$table`(scope, `$idCol`, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag) VALUES(?,?,?,?,?,?,?,?,?)",
                        ) { s ->
                            s.bindText(1, r.scope); s.bindText(2, r.id); s.bindLong(3, r.schemaVersion)
                            s.bindLong(4, r.formatVersion); s.bindText(5, r.algorithm); s.bindLong(6, r.revision)
                            s.bindText(7, r.keyId); s.bindBlob(8, r.nonce); s.bindBlob(9, r.ciphertextAndTag)
                            s.step()
                        }
                    }
                }
                writeTwoKeyDirect("protected_local_account", "actorId", protectedAccounts)
                writeTwoKeyDirect("protected_effective_policy", "actorId", protectedPolicies)
                writeTwoKeyDirect("protected_device_admission", "deviceId", protectedAdmissions)
                writeTwoKeyDirect("protected_local_access_issuance", "sessionId", protectedAccessIssuances)
                writeTwoKeyDirect("protected_local_refresh_issuance", "sessionId", protectedRefreshIssuances)
                writeTwoKeyDirect("protected_local_auth_event", "eventId", protectedAuthEvents)
                writeTwoKeyDirect("protected_local_session_archive", "sessionId", protectedSessionArchives)
                for (t in protectedThrottles) {
                    usePrepared(
                        "INSERT INTO protected_login_throttle(scope, actorId, dimensionKey, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, t.scope); s.bindText(2, t.actorId); s.bindText(3, t.dimensionKey)
                        s.bindLong(4, t.schemaVersion); s.bindLong(5, t.formatVersion); s.bindText(6, t.algorithm)
                        s.bindLong(7, t.revision); s.bindText(8, t.keyId); s.bindBlob(9, t.nonce); s.bindBlob(10, t.ciphertextAndTag)
                        s.step()
                    }
                }
                // Respect protected_local_auth_configuration_revision_insert (initial revision=0) + sequential +1 update guard.
                for (cfg in protectedAuthConfigs) {
                    usePrepared(
                        "INSERT INTO protected_local_auth_configuration(scope, actorId, loginKey, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, cfg.scope); s.bindText(2, cfg.actorId); s.bindText(3, cfg.loginKey)
                        s.bindLong(4, cfg.schemaVersion); s.bindLong(5, cfg.formatVersion); s.bindText(6, cfg.algorithm)
                        s.bindLong(7, 0L); s.bindText(8, cfg.keyId); s.bindBlob(9, cfg.nonce); s.bindBlob(10, cfg.ciphertextAndTag)
                        s.step()
                    }
                    for (rev in 1L..cfg.revision) {
                        usePrepared(
                            "UPDATE protected_local_auth_configuration SET schemaVersion = ?, formatVersion = ?, algorithm = ?, revision = ?, keyId = ?, nonce = ?, ciphertextAndTag = ? WHERE scope = ? AND actorId = ?",
                        ) { s ->
                            s.bindLong(1, cfg.schemaVersion); s.bindLong(2, cfg.formatVersion); s.bindText(3, cfg.algorithm)
                            s.bindLong(4, rev); s.bindText(5, cfg.keyId); s.bindBlob(6, cfg.nonce); s.bindBlob(7, cfg.ciphertextAndTag)
                            s.bindText(8, cfg.scope); s.bindText(9, cfg.actorId)
                            s.step()
                        }
                    }
                }
                // Respect protected_local_action_approval_revision_insert (initial revision=0) + optional 0->1 consumption guard.
                for (app in protectedActionApprovals) {
                    usePrepared(
                        "INSERT INTO protected_local_action_approval(scope, approvalId, schemaVersion, formatVersion, algorithm, revision, keyId, nonce, ciphertextAndTag) VALUES(?,?,?,?,?,?,?,?,?)",
                    ) { s ->
                        s.bindText(1, app.scope); s.bindText(2, app.id); s.bindLong(3, app.schemaVersion)
                        s.bindLong(4, app.formatVersion); s.bindText(5, app.algorithm); s.bindLong(6, 0L)
                        s.bindText(7, app.keyId); s.bindBlob(8, app.nonce); s.bindBlob(9, app.ciphertextAndTag)
                        s.step()
                    }
                    if (app.revision == 1L) {
                        usePrepared(
                            "UPDATE protected_local_action_approval SET schemaVersion = ?, formatVersion = ?, algorithm = ?, revision = 1, keyId = ?, nonce = ?, ciphertextAndTag = ? WHERE scope = ? AND approvalId = ?",
                        ) { s ->
                            s.bindLong(1, app.schemaVersion); s.bindLong(2, app.formatVersion); s.bindText(3, app.algorithm)
                            s.bindText(4, app.keyId); s.bindBlob(5, app.nonce); s.bindBlob(6, app.ciphertextAndTag)
                            s.bindText(7, app.scope); s.bindText(8, app.id)
                            s.step()
                        }
                    }
                }
            }
            conn.usePrepared("VACUUM") { it.step() }
            checkpointMasterWal(conn)
        }

        return CompactedReplicaSummaryV1(
            retainedHotOperations = hotOps.size,
            retainedHotJournals = hotJournals.size,
            retainedHotFragments = hotFragments.size,
            retainedAggregates = aggregates.size,
            prunedOperations = compacted.archiveSegment.tombstones.size,
            prunedAggregates = prunedAggregateCount,
            prunedClaims = prunedClaimCount,
            prunedStockIndexRows = prunedStockIndexCount,
        )
    }

    public companion object {
        /**
         * Settled per-transaction historical aggregate kinds eligible for archive-backed hot-table
         * pruning once their producing operations are strictly below `prunedThroughSeq` and untouched
         * by any hot operation, open reservation, or pending outbox intent (#727).
         * Live master data (catalog, SKUs, warehouses, stock positions, cash drawers, shifts, role
         * templates, settings, and security records) is NEVER in this set.
         */
        public val SETTLED_COMPACTABLE_AGGREGATE_KINDS: Set<String> = setOf(
            "sales.order",
            "sales.order.context",
            "sales.order.price-sources",
            "sales.collection",
            "sales.collection.before",
            "sales.paid_sale",
            "sales.journal.order",
            "sales.journal.payment",
            "sales.journal.application",
            "sales.journal.finalize",
            "sales.customer-receipt.issue",
            "sales.customer-receipt.reprint",
            "sales.return.entitlement",
            "sales.return.sale-policy",
            "sales.cash.fact",
            "sales.stock.producer_link",
            "stock.payment.read_evidence",
            "physical.journal-source",
            "kernel.operation-reservation",
            "local.stock.v2.posting",
            "local.stock.v2.issue",
            "local.stock.v2.issue-line",
            "local.stock.v2.reservation",
            "local.stock.v2.allocation",
        )

        internal fun extractFramedEnvelopeTag(envelope: ByteArray): String? {
            // Canonical frame() / RetainedCommandFramesV2 layout: [4-byte big-endian len0][field0 bytes]...
            if (envelope.size < 5) return null
            val tagLen = ((envelope[0].toInt() and 0xFF) shl 24) or
                ((envelope[1].toInt() and 0xFF) shl 16) or
                ((envelope[2].toInt() and 0xFF) shl 8) or
                (envelope[3].toInt() and 0xFF)
            if (tagLen !in 1..64 || 4 + tagLen > envelope.size) return null
            return envelope.decodeToString(startIndex = 4, endIndex = 4 + tagLen)
        }

        internal fun isSettledOrderOrCollectionJson(kind: String, jsonText: String): Boolean {
            val root = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull() as? JsonObject ?: return false
            val state = root["state"] as? JsonObject ?: return false
            val fieldName = when (kind) {
                "sales.order" -> "paidSaleId"
                "sales.collection" -> "saleId"
                else -> return false
            }
            val value = state[fieldName] as? JsonPrimitive ?: return false
            return value.isString && value.content.isNotBlank()
        }
    }
}

@Serializable
public data class CompactedReplicaSummaryV1(
    public val retainedHotOperations: Int,
    public val retainedHotJournals: Int,
    public val retainedHotFragments: Int,
    public val retainedAggregates: Int,
    public val prunedOperations: Int,
    public val prunedAggregates: Int = 0,
    public val prunedClaims: Int = 0,
    public val prunedStockIndexRows: Int = 0,
)

private fun compactionBytesToHex(bytes: ByteArray): String {
    val hexChars = "0123456789abcdef"
    val out = CharArray(bytes.size * 2)
    for (i in bytes.indices) {
        val v = bytes[i].toInt() and 0xFF
        out[i * 2] = hexChars[v ushr 4]
        out[i * 2 + 1] = hexChars[v and 0x0F]
    }
    return out.concatToString()
}

private fun compactionHexToBytes(hex: String): ByteArray {
    require(hex.length % 2 == 0) { "Invalid hex length" }
    val out = ByteArray(hex.length / 2)
    for (i in out.indices) {
        val hi = hex[i * 2].digitToInt(16)
        val lo = hex[i * 2 + 1].digitToInt(16)
        out[i] = ((hi shl 4) or lo).toByte()
    }
    return out
}
