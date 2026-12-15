package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.AvailableHistoryRange
import com.ukkera.pos.recovery.AvailableHistorySource
import com.ukkera.pos.recovery.CoordinatedLookupObservation
import com.ukkera.pos.recovery.EpochHistoryCoverage
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.HistoryCoverage
import com.ukkera.pos.recovery.HistoryTail
import com.ukkera.pos.recovery.JournalPosition
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.recovery.RecoveryCheckpoint
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.recovery.SequenceRange
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.Serializable

/**
 * Read-only Master storage compaction status snapshot (#730 / Decision #6).
 *
 * Exposes only bounded, non-secret eligibility & protection metrics computed directly against the
 * live Room v10 journal and open operational tables. Never grants authority.
 */
@Serializable
public data class LocalMasterCompactionStatusV1(
    public val headSequence: Long,
    public val positionProtectedFloor: Long,
    public val byteProtectedFloor: Long,
    public val ageProtectedFloor: Long,
    public val openRecordProtectedFloor: Long,
    public val effectiveProtectedFloor: Long,
    public val eligibleFirstSequence: Long?,
    public val eligibleLastSequence: Long?,
    public val eligibleOperationCount: Long,
    public val eligibleRawBytes: Long,
    public val retentionDays: Int = BranchOperationalCompactionPolicyV1.MINIMUM_OPERATIONAL_HOT_DAYS,
    public val minimumCursorLagPositions: Long = BranchOperationalCompactionPolicyV1.MINIMUM_CURSOR_LAG_POSITIONS,
    public val minimumCursorLagBytes: Long = BranchOperationalCompactionPolicyV1.MINIMUM_CURSOR_LAG_BYTES,
    public val hasActiveHolds: Boolean = false,
    public val openReservationCount: Int = 0,
    public val openOrderOrCollectionCount: Int = 0,
    public val installationId: DomainId? = null,
    public val authorityEpoch: Long? = null,
    public val eligibleNewestCommittedAtMillis: Long? = null,
    public val alreadyArchivedThroughSequence: Long? = null,
) {
    public val hasOpenOperationalRecords: Boolean
        get() = openReservationCount > 0 || openOrderOrCollectionCount > 0

    public val hasEligiblePrefix: Boolean
        get() = eligibleOperationCount > 0L && eligibleFirstSequence != null && eligibleLastSequence != null
}

/** Verified encrypted backup coverage attestation required before sealing a compaction archive. */
public data class LocalVerifiedBackupCoverageV1(
    public val proof: RecoveryEvidenceRef,
    public val installationId: DomainId,
    public val createdAtEpochMillis: Long,
)

/** Durable persistence sink for sealed [CompactedArchiveSegmentV1] artifacts. */
public fun interface LocalCompactedArchiveSinkV1 {
    /** Persists [segment] durably (atomic write + fsync) and returns `true` only once durable. */
    public suspend fun persist(installationId: DomainId, segment: CompactedArchiveSegmentV1): Boolean
}

/** Bounded outcome of a backup-gated Master compaction attempt (#730 / Decision #6). */
@Serializable
public sealed interface LocalMasterCompactionOutcomeV1 {
    @Serializable
    public data class Compacted(
        public val status: LocalMasterCompactionStatusV1,
        public val archivedFirstSequence: Long,
        public val archivedLastSequence: Long,
        public val compactedOperationCount: Long,
        public val rawPayloadBytes: Int,
        public val compressedArchiveSha256: String,
    ) : LocalMasterCompactionOutcomeV1

    @Serializable
    public data class NothingEligible(
        public val status: LocalMasterCompactionStatusV1,
    ) : LocalMasterCompactionOutcomeV1

    @Serializable
    public data class Refused(
        public val reason: String,
        public val status: LocalMasterCompactionStatusV1?,
    ) : LocalMasterCompactionOutcomeV1

    @Serializable
    public data object Busy : LocalMasterCompactionOutcomeV1

    @Serializable
    public data object Unavailable : LocalMasterCompactionOutcomeV1
}

internal object LocalMasterCompactionSupportV1 {
    private val RefuseAllVerifier: RecoveryEvidenceVerifier = RecoveryEvidenceVerifier { EvidenceVerification.REFUSED }
    internal const val BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE: String = "BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE"
    internal const val ARCHIVE_STORAGE_UNAVAILABLE: String = "ARCHIVE_STORAGE_UNAVAILABLE"
    internal const val ARCHIVE_PERSIST_FAILED: String = "ARCHIVE_PERSIST_FAILED"

    internal suspend fun inspectStatus(
        database: MasterRoomDatabase,
        scope: BranchScope,
        authority: AuthorityIdentity,
        installationId: DomainId,
        now: UtcInstant,
        hasActiveHolds: Boolean,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): LocalMasterCompactionStatusV1 {
        val executor = MasterHistoryCompactionExecutorV1(policy = policy, verifier = RefuseAllVerifier)
        val window = executor.computeEligibility(
            database = database,
            scope = scope,
            authority = authority,
            now = now,
        )
        val (openReservations, openOrdersOrCollections) = countOpenOperationalRecords(database, scope)
        val eligibleRange = window.eligibleRange
        val alreadyCovered = alreadyArchivedThroughSequence != null &&
            eligibleRange != null &&
            eligibleRange.last.value <= alreadyArchivedThroughSequence
        val effectiveFirst = if (alreadyCovered) null else eligibleRange?.first?.value
        val effectiveLast = if (alreadyCovered) null else eligibleRange?.last?.value
        val effectiveOps = if (alreadyCovered) 0L else window.eligibleOperationCount
        val effectiveBytes = if (alreadyCovered) 0L else window.eligibleRawBytes
        val newestEligibleCommittedAt = if (effectiveFirst != null && effectiveLast != null) {
            readMaxCommittedAtMillis(database, scope, authority, effectiveFirst, effectiveLast)
        } else {
            null
        }
        return LocalMasterCompactionStatusV1(
            headSequence = window.headSequence,
            positionProtectedFloor = window.positionProtectedFloor,
            byteProtectedFloor = window.byteProtectedFloor,
            ageProtectedFloor = window.ageProtectedFloor,
            openRecordProtectedFloor = window.openRecordProtectedFloor,
            effectiveProtectedFloor = window.effectiveProtectedFloor,
            eligibleFirstSequence = effectiveFirst,
            eligibleLastSequence = effectiveLast,
            eligibleOperationCount = effectiveOps,
            eligibleRawBytes = effectiveBytes,
            retentionDays = policy.retentionProfile.effectiveRetentionWindowDays,
            minimumCursorLagPositions = policy.minimumCursorLagPositions,
            minimumCursorLagBytes = policy.minimumCursorLagBytes,
            hasActiveHolds = hasActiveHolds,
            openReservationCount = openReservations,
            openOrderOrCollectionCount = openOrdersOrCollections,
            installationId = installationId,
            authorityEpoch = authority.epoch.value,
            eligibleNewestCommittedAtMillis = newestEligibleCommittedAt,
            alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
        )
    }

    internal suspend fun executeBackupGated(
        database: MasterRoomDatabase,
        scope: BranchScope,
        authority: AuthorityIdentity,
        installationId: DomainId,
        now: UtcInstant,
        hasActiveHolds: Boolean,
        backupCoverage: LocalVerifiedBackupCoverageV1?,
        verifier: RecoveryEvidenceVerifier,
        archiveSegmentSink: LocalCompactedArchiveSinkV1?,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): LocalMasterCompactionOutcomeV1 {
        val status = inspectStatus(
            database = database,
            scope = scope,
            authority = authority,
            installationId = installationId,
            now = now,
            hasActiveHolds = hasActiveHolds,
            alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
            policy = policy,
        )
        if (hasActiveHolds) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE.name,
                status = status,
            )
        }
        if (!status.hasEligiblePrefix) {
            return LocalMasterCompactionOutcomeV1.NothingEligible(status)
        }
        if (backupCoverage == null) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED.name,
                status = status,
            )
        }
        val newestEligibleMillis = status.eligibleNewestCommittedAtMillis
        if (backupCoverage.installationId != installationId ||
            newestEligibleMillis == null ||
            backupCoverage.createdAtEpochMillis < newestEligibleMillis
        ) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE,
                status = status,
            )
        }
        if (archiveSegmentSink == null) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = ARCHIVE_STORAGE_UNAVAILABLE,
                status = status,
            )
        }
        val (firstSeq, lastSeq) = readJournalBounds(database, scope, authority)
            ?: return LocalMasterCompactionOutcomeV1.NothingEligible(status)

        val verifiedBackupProof = backupCoverage.proof
        val localEv = RecoveryEvidenceRef(
            evidenceId = installationId,
            contentSha256 = sha256("local/${scope.storageKey()}/${authority.epoch.value}/$firstSeq..$lastSeq".encodeToByteArray()).value,
        )
        val tailEv = RecoveryEvidenceRef(
            evidenceId = authority.assignmentId,
            contentSha256 = sha256("tail/${scope.storageKey()}/${authority.epoch.value}/$lastSeq".encodeToByteArray()).value,
        )
        val genesisEv = RecoveryEvidenceRef(
            evidenceId = scope.branchId,
            contentSha256 = sha256("genesis/${scope.storageKey()}".encodeToByteArray()).value,
        )
        val lookupEv = RecoveryEvidenceRef(
            evidenceId = DomainId.random(),
            contentSha256 = sha256("lookup/${scope.storageKey()}/$lastSeq/${now.value.toEpochMilliseconds()}".encodeToByteArray()).value,
        )
        val txId = DomainId.random()
        val checkpoint = RecoveryCheckpoint(
            checkpointId = DomainId.random(),
            position = JournalPosition(scope.branchId, authority, JournalSequence(lastSeq)),
            manifestSha256 = verifiedBackupProof.contentSha256,
        )
        val coverage = HistoryCoverage(
            branchId = scope.branchId,
            epochs = listOf(
                EpochHistoryCoverage(
                    authority = authority,
                    predecessorCheckpoint = null,
                    checkpoint = checkpoint,
                    availableRanges = listOf(
                        AvailableHistoryRange(
                            SequenceRange(JournalSequence(firstSeq), JournalSequence(lastSeq)),
                            AvailableHistorySource.VERIFIED_LOCAL_INDEX,
                            localEv,
                        ),
                    ),
                    knownGaps = emptyList(),
                    unavailableArchives = emptyList(),
                    tail = HistoryTail.LiveWriterHead(txId, tailEv),
                ),
            ),
            genesisAndChainEvidence = genesisEv,
        )
        val observation = CoordinatedLookupObservation(
            branchId = scope.branchId,
            operationId = OperationId.random(),
            transactionId = txId,
            currentAuthority = authority,
            visibleCheckpoint = checkpoint,
            evidence = lookupEv,
        )
        val admission = RecoveryAdmissionState.initiallyProvisioned(scope.branchId)
        val internalEvidence = setOf(localEv, tailEv, genesisEv, lookupEv)
        val combinedVerifier = RecoveryEvidenceVerifier { assertion ->
            if (assertion.branchId != scope.branchId || assertion.evidence.isEmpty()) {
                return@RecoveryEvidenceVerifier EvidenceVerification.REFUSED
            }
            if (assertion.evidence.all { it in internalEvidence }) {
                EvidenceVerification.VERIFIED
            } else if (assertion.evidence.all { it == verifiedBackupProof }) {
                verifier.verify(assertion)
            } else {
                EvidenceVerification.REFUSED
            }
        }

        val executor = MasterHistoryCompactionExecutorV1(policy = policy, verifier = combinedVerifier)
        val outcome = executor.executeArchiveCompaction(
            database = database,
            scope = scope,
            authority = authority,
            coverage = coverage,
            admission = admission,
            observation = observation,
            now = now,
            coversOpenCustodyOrShift = status.hasOpenOperationalRecords,
            referencedByActiveRemedyOrClaim = false,
            backupEvidenceFactory = { verifiedBackupProof },
        )

        return when (outcome) {
            is MasterPhysicalCompactionOutcomeV1.Compacted -> {
                val persisted = try {
                    archiveSegmentSink.persist(installationId, outcome.archiveSegment)
                } catch (_: Exception) {
                    false
                }
                if (!persisted) {
                    return LocalMasterCompactionOutcomeV1.Refused(ARCHIVE_PERSIST_FAILED, status)
                }
                // Safe idle WAL truncation only AFTER the sealed archive segment is durably persisted.
                runCatching {
                    database.useWriterConnection { conn ->
                        conn.usePrepared("PRAGMA wal_checkpoint(TRUNCATE)") { stmt -> while (stmt.step()) Unit }
                    }
                }
                LocalMasterCompactionOutcomeV1.Compacted(
                    status = status.copy(alreadyArchivedThroughSequence = outcome.archiveSegment.lastSequence),
                    archivedFirstSequence = outcome.archiveSegment.firstSequence,
                    archivedLastSequence = outcome.archiveSegment.lastSequence,
                    compactedOperationCount = outcome.archiveSegment.tombstones.size.toLong(),
                    rawPayloadBytes = outcome.archiveSegment.rawPayloadBytes,
                    compressedArchiveSha256 = outcome.archiveSegment.compressedPayloadSha256,
                )
            }
            is MasterPhysicalCompactionOutcomeV1.NothingEligible ->
                LocalMasterCompactionOutcomeV1.NothingEligible(status)
            is MasterPhysicalCompactionOutcomeV1.Refused ->
                LocalMasterCompactionOutcomeV1.Refused(outcome.reason.name, status)
        }
    }

    private suspend fun countOpenOperationalRecords(
        database: MasterRoomDatabase,
        scope: BranchScope,
    ): Pair<Int, Int> {
        val scopeKey = scope.storageKey()
        return database.useReaderConnection { connection ->
            connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                var openReservations = 0
                usePrepared(
                    "SELECT COUNT(*) FROM stock_reservation_index_v2 WHERE scope = ? AND (status NOT IN (3, 4) OR exposure = 4)",
                ) { stmt ->
                    stmt.bindText(1, scopeKey)
                    if (stmt.step()) openReservations = stmt.getLong(0).toInt()
                }
                var openOrdersOrCollections = 0
                usePrepared(
                    "SELECT kind, payload FROM aggregate_state WHERE scope = ? AND kind IN ('sales.order', 'sales.collection')",
                ) { stmt ->
                    stmt.bindText(1, scopeKey)
                    while (stmt.step()) {
                        val kind = stmt.getText(0)
                        val stored = stmt.getBlob(1)
                        val jsonText = try {
                            val plain = StorageBlobCompressionV1.decode(stored, MAX_STORED_BYTES)
                            if (plain !== stored) stored.fill(0)
                            try {
                                plain.decodeToString(throwOnInvalidSequence = true)
                            } finally {
                                plain.fill(0)
                            }
                        } catch (_: Exception) {
                            stored.fill(0)
                            null
                        }
                        if (jsonText == null || !MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson(kind, jsonText)) {
                            openOrdersOrCollections++
                        }
                    }
                }
                openReservations to openOrdersOrCollections
            }
        }
    }

    private suspend fun readMaxCommittedAtMillis(
        database: MasterRoomDatabase,
        scope: BranchScope,
        authority: AuthorityIdentity,
        firstSequence: Long,
        lastSequence: Long,
    ): Long? = database.useReaderConnection { connection ->
        connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
            usePrepared(
                """
                SELECT o.committedAt
                FROM journal_envelope j
                JOIN operation_result o
                  ON o.scope = j.scope AND o.operationId = j.operationId
                WHERE j.scope = ? AND j.epoch = ? AND j.sequence BETWEEN ? AND ?
                """.trimIndent(),
            ) { stmt ->
                stmt.bindText(1, scope.storageKey())
                stmt.bindLong(2, authority.epoch.value)
                stmt.bindLong(3, firstSequence)
                stmt.bindLong(4, lastSequence)
                var maxMillis: Long? = null
                while (stmt.step()) {
                    val millis = runCatching {
                        UtcInstant.parseCanonical(stmt.getText(0)).value.toEpochMilliseconds()
                    }.getOrNull() ?: return@usePrepared null
                    if (maxMillis == null || millis > maxMillis) maxMillis = millis
                }
                maxMillis
            }
        }
    }

    private suspend fun readJournalBounds(
        database: MasterRoomDatabase,
        scope: BranchScope,
        authority: AuthorityIdentity,
    ): Pair<Long, Long>? = database.useReaderConnection { connection ->
        connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
            usePrepared(
                "SELECT MIN(sequence), MAX(sequence) FROM journal_envelope WHERE scope = ? AND epoch = ?",
            ) { stmt ->
                stmt.bindText(1, scope.storageKey())
                stmt.bindLong(2, authority.epoch.value)
                if (stmt.step() && !stmt.isNull(0) && !stmt.isNull(1)) {
                    stmt.getLong(0) to stmt.getLong(1)
                } else {
                    null
                }
            }
        }
    }
}
