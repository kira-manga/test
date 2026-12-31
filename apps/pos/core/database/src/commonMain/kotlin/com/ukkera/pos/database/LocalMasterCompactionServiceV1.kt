package com.ukkera.pos.database

import androidx.room3.Transactor
import androidx.room3.useReaderConnection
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
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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
    public val coveredSequence: Long? = null,
    public val historyGeneration: Long? = null,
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

internal data class CompactionInspectionSnapshotV1(
    val status: LocalMasterCompactionStatusV1,
    val eligibility: CompactionEligibilityWindowV1,
    val journalBounds: Pair<Long, Long>?,
    val recoveryAdmission: RecoveryAdmissionState?,
)

private data class CompactionOperationalGuardsV1(
    val openReservationCount: Int,
    val openOrderOrCollectionCount: Int,
    val hasOpenCustodyOrShift: Boolean,
    val hasActiveRemedyOrClaim: Boolean,
) {
    val hasOpenOperationalRecords: Boolean
        get() = openReservationCount > 0 || openOrderOrCollectionCount > 0
}

internal sealed interface CompactionReadLoanResult<out T> {
    data class Value<T>(val value: T) : CompactionReadLoanResult<T>
    data object Busy : CompactionReadLoanResult<Nothing>
    data object Unavailable : CompactionReadLoanResult<Nothing>
}

internal interface CompactionReadLoanProvider {
    suspend fun <T> read(block: suspend (Transactor) -> T): CompactionReadLoanResult<T>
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
        hasActiveHolds: Boolean = false,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): LocalMasterCompactionStatusV1 = database.useReaderConnection { connection ->
        connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
            inspectStatusOnConnection(
                connection = connection,
                scope = scope,
                authority = authority,
                installationId = installationId,
                now = now,
                hasActiveHolds = hasActiveHolds,
                alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
                policy = policy,
            ).status
        }
    }

    /** Single-transaction status inspection compatible with owned read-only rolled-back Room frames. */
    internal suspend fun inspectStatusOnConnection(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity,
        installationId: DomainId,
        now: UtcInstant,
        hasActiveHolds: Boolean = false,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
    ): CompactionInspectionSnapshotV1 {
        val recoveryAdmission = readRecoveryAdmissionOnConnection(connection, scope)
        val effectiveHasActiveHolds = hasActiveHolds ||
            recoveryAdmission == null ||
            recoveryAdmission.holds.isNotEmpty() ||
            recoveryAdmission.obligations.isNotEmpty()
        val executor = MasterHistoryCompactionExecutorV1(policy = policy, verifier = RefuseAllVerifier)
        val window = executor.computeEligibilityOnConnection(
            connection = connection,
            scope = scope,
            authority = authority,
            now = now,
        )
        val eligibleRange = window.eligibleRange
        val alreadyCovered = alreadyArchivedThroughSequence != null &&
            eligibleRange != null &&
            eligibleRange.last.value <= alreadyArchivedThroughSequence
        val effectiveFirst = if (alreadyCovered || eligibleRange == null) {
            null
        } else {
            maxOf(eligibleRange.first.value, (alreadyArchivedThroughSequence ?: 0L) + 1L)
        }
        val effectiveLast = if (alreadyCovered) null else eligibleRange?.last?.value
        val effectiveRange = if (effectiveFirst != null && effectiveLast != null && effectiveFirst <= effectiveLast) {
            SequenceRange(JournalSequence(effectiveFirst), JournalSequence(effectiveLast))
        } else {
            null
        }
        val effectiveWindow = if (effectiveRange == null) {
            window.copy(eligibleRange = null, eligibleOperationCount = 0L, eligibleRawBytes = 0L)
        } else if (effectiveRange != eligibleRange) {
            val (incrementalOps, incrementalBytes) = readSequenceRangeStatsOnConnection(
                connection = connection,
                scope = scope,
                authority = authority,
                firstSequence = effectiveRange.first.value,
                lastSequence = effectiveRange.last.value,
            )
            window.copy(
                eligibleRange = effectiveRange,
                eligibleOperationCount = incrementalOps,
                eligibleRawBytes = incrementalBytes,
            )
        } else {
            window
        }
        val effectiveOps = effectiveWindow.eligibleOperationCount
        val effectiveBytes = effectiveWindow.eligibleRawBytes
        // Short-circuit historical aggregate_state scans when no 90-day prefix is eligible to
        // compact, avoiding periodic full-table JSON decompression on the single Room connection.
        val (openReservations, openOrdersOrCollections) = if (effectiveFirst != null && effectiveLast != null) {
            countOpenOperationalRecordsOnConnection(connection, scope, authority, effectiveLast)
        } else {
            countOpenReservationsOnConnection(connection, scope) to 0
        }
        val newestEligibleCommittedAt = if (effectiveFirst != null && effectiveLast != null) {
            readMaxCommittedAtMillisOnConnection(connection, scope, authority, effectiveFirst, effectiveLast)
        } else {
            null
        }
        val journalBounds = if (effectiveFirst != null && effectiveLast != null) {
            readJournalBoundsOnConnection(connection, scope, authority)
        } else {
            null
        }
        val status = LocalMasterCompactionStatusV1(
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
            hasActiveHolds = effectiveHasActiveHolds,
            openReservationCount = openReservations,
            openOrderOrCollectionCount = openOrdersOrCollections,
            installationId = installationId,
            authorityEpoch = authority.epoch.value,
            eligibleNewestCommittedAtMillis = newestEligibleCommittedAt,
            alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
        )
        return CompactionInspectionSnapshotV1(
            status = status,
            eligibility = effectiveWindow,
            journalBounds = journalBounds,
            recoveryAdmission = recoveryAdmission,
        )
    }

    internal suspend fun executeBackupGated(
        database: MasterRoomDatabase,
        scope: BranchScope,
        authority: AuthorityIdentity,
        installationId: DomainId,
        now: UtcInstant,
        hasActiveHolds: Boolean = false,
        backupCoverage: LocalVerifiedBackupCoverageV1?,
        verifier: RecoveryEvidenceVerifier,
        archiveSegmentSink: LocalCompactedArchiveSinkV1?,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
        expectedHistoryGeneration: Long? = null,
    ): LocalMasterCompactionOutcomeV1 = executeBackupGatedWithReader(
        scope = scope,
        authority = authority,
        installationId = installationId,
        now = now,
        hasActiveHolds = hasActiveHolds,
        backupCoverage = backupCoverage,
        verifier = verifier,
        archiveSegmentSink = archiveSegmentSink,
        alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
        policy = policy,
        expectedHistoryGeneration = expectedHistoryGeneration,
        readLoan = object : CompactionReadLoanProvider {
            override suspend fun <T> read(block: suspend (Transactor) -> T): CompactionReadLoanResult<T> =
                CompactionReadLoanResult.Value(
                    database.useReaderConnection { connection ->
                        connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                            block(connection)
                        }
                    },
                )
        },
    )

    /**
     * Executes backup-gated compaction using short single-transaction SQL reads via [readLoan]
     * while running LZ4/JSON archive sealing and durable [archiveSegmentSink] persistence strictly
     * outside any owned Room loan, coroutine custody element, or native operation watchdog.
     */
    internal suspend fun executeBackupGatedWithReader(
        scope: BranchScope,
        authority: AuthorityIdentity,
        installationId: DomainId,
        now: UtcInstant,
        hasActiveHolds: Boolean = false,
        backupCoverage: LocalVerifiedBackupCoverageV1?,
        verifier: RecoveryEvidenceVerifier,
        archiveSegmentSink: LocalCompactedArchiveSinkV1?,
        alreadyArchivedThroughSequence: Long? = null,
        policy: BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(),
        readLoan: CompactionReadLoanProvider,
        expectedHistoryGeneration: Long? = null,
    ): LocalMasterCompactionOutcomeV1 {
        val inspection = when (
            val loan = readLoan.read { connection ->
                inspectStatusOnConnection(
                    connection = connection,
                    scope = scope,
                    authority = authority,
                    installationId = installationId,
                    now = now,
                    hasActiveHolds = hasActiveHolds,
                    alreadyArchivedThroughSequence = alreadyArchivedThroughSequence,
                    policy = policy,
                )
            }
        ) {
            CompactionReadLoanResult.Busy -> return LocalMasterCompactionOutcomeV1.Busy
            CompactionReadLoanResult.Unavailable -> return LocalMasterCompactionOutcomeV1.Unavailable
            is CompactionReadLoanResult.Value -> loan.value
        }
        val status = inspection.status
        val inspectedAdmission = inspection.recoveryAdmission
        if (status.hasActiveHolds || inspectedAdmission == null) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE.name,
                status = status,
            )
        }
        val eligibleRange = inspection.eligibility.eligibleRange
        if (!status.hasEligiblePrefix || eligibleRange == null) {
            return LocalMasterCompactionOutcomeV1.NothingEligible(status)
        }
        if (backupCoverage == null) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = CompactionRefusalReasonV1.ARCHIVE_PROOF_REQUIRED.name,
                status = status,
            )
        }
        val newestEligibleMillis = status.eligibleNewestCommittedAtMillis
        val newestEligibleSequence = status.eligibleLastSequence
        val sequenceCovered = backupCoverage.coveredSequence == null ||
            (newestEligibleSequence != null && backupCoverage.coveredSequence >= newestEligibleSequence)
        val generationMatches = backupCoverage.historyGeneration == null ||
            if (expectedHistoryGeneration != null) {
                backupCoverage.historyGeneration in 0L..expectedHistoryGeneration
            } else {
                backupCoverage.historyGeneration >= 0L
            }
        if (backupCoverage.installationId != installationId ||
            newestEligibleMillis == null ||
            newestEligibleSequence == null ||
            backupCoverage.createdAtEpochMillis < newestEligibleMillis ||
            !sequenceCovered ||
            !generationMatches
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
        if (status.hasOpenOperationalRecords) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE.name,
                status = status,
            )
        }
        val (firstSeq, lastSeq) = inspection.journalBounds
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
        val (bundle, guards, latestAdmission) = when (
            val loan = readLoan.read { connection ->
                val currentAdmission = readRecoveryAdmissionOnConnection(connection, scope)
                val currentHeld = currentAdmission == null ||
                    currentAdmission.holds.isNotEmpty() ||
                    currentAdmission.obligations.isNotEmpty()
                val operationalGuards = inspectOperationalGuardsOnConnection(
                    connection = connection,
                    scope = scope,
                    authority = authority,
                    eligibleLastSequence = eligibleRange.last.value,
                )
                val readBundle = if (currentHeld ||
                    operationalGuards.hasOpenOperationalRecords ||
                    operationalGuards.hasOpenCustodyOrShift ||
                    operationalGuards.hasActiveRemedyOrClaim
                ) {
                    CompactionArchiveReadBundleV1(
                        archivedRecords = emptyList(),
                        settledAggregateKeys = emptyList(),
                        openReservationCount = operationalGuards.openReservationCount,
                        openOrderOrCollectionCount = operationalGuards.openOrderOrCollectionCount,
                    )
                } else {
                    executor.readArchiveRecordsOnConnection(
                        connection = connection,
                        scope = scope,
                        authority = authority,
                        range = eligibleRange,
                    )
                }
                Triple(readBundle, operationalGuards, currentAdmission)
            }
        ) {
            CompactionReadLoanResult.Busy -> return LocalMasterCompactionOutcomeV1.Busy
            CompactionReadLoanResult.Unavailable -> return LocalMasterCompactionOutcomeV1.Unavailable
            is CompactionReadLoanResult.Value -> loan.value
        }
        if (latestAdmission == null || latestAdmission.holds.isNotEmpty() || latestAdmission.obligations.isNotEmpty()) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = CompactionRefusalReasonV1.HELD_OR_OBLIGATED_RANGE.name,
                status = status.copy(hasActiveHolds = true),
            )
        }
        val admission = latestAdmission
        if (bundle.hasOpenOperationalRecords || guards.hasOpenCustodyOrShift || guards.hasActiveRemedyOrClaim) {
            return LocalMasterCompactionOutcomeV1.Refused(
                reason = CompactionRefusalReasonV1.OPEN_CUSTODY_OR_REMEDY_ACTIVE.name,
                status = status.copy(
                    openReservationCount = bundle.openReservationCount,
                    openOrderOrCollectionCount = bundle.openOrderOrCollectionCount,
                ),
            )
        }

        // Seal and persist strictly outside any Room read loan or native watchdog.
        val outcome = executor.sealArchiveCompactionFromRecords(
            scope = scope,
            authority = authority,
            eligibility = inspection.eligibility,
            archivedRecords = bundle.archivedRecords,
            settledAggregateKeys = bundle.settledAggregateKeys,
            coverage = coverage,
            admission = admission,
            observation = observation,
            now = now,
            coversOpenCustodyOrShift = guards.hasOpenCustodyOrShift,
            referencedByActiveRemedyOrClaim = guards.hasActiveRemedyOrClaim,
            backupEvidenceFactory = { verifiedBackupProof },
        )

        return when (outcome) {
            is MasterPhysicalCompactionOutcomeV1.Compacted -> {
                val persisted = try {
                    archiveSegmentSink.persist(installationId, outcome.archiveSegment)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                if (!persisted) {
                    return LocalMasterCompactionOutcomeV1.Refused(ARCHIVE_PERSIST_FAILED, status)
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

    private suspend fun readRecoveryAdmissionOnConnection(
        connection: Transactor,
        scope: BranchScope,
    ): RecoveryAdmissionState? {
        val raw = connection.usePrepared("SELECT recoveryJson FROM branch_authority WHERE scope = ?") { stmt ->
            stmt.bindText(1, scope.storageKey())
            if (stmt.step() && !stmt.isNull(0)) stmt.getText(0) else null
        } ?: return null
        return runCatching {
            Json.decodeFromString(RecoveryAdmissionState.serializer(), raw)
        }.getOrNull()?.takeIf { it.branchId == scope.branchId }
    }

    private suspend fun countOpenReservationsOnConnection(
        connection: Transactor,
        scope: BranchScope,
    ): Int {
        var openReservations = 0
        connection.usePrepared(
            "SELECT COUNT(*) FROM stock_reservation_index_v2 WHERE scope = ? AND (status NOT IN (3, 4) OR exposure = 4)",
        ) { stmt ->
            stmt.bindText(1, scope.storageKey())
            if (stmt.step()) openReservations = stmt.getLong(0).toInt()
        }
        return openReservations
    }

    private suspend fun countOpenOperationalRecordsOnConnection(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity? = null,
        eligibleLastSequence: Long? = null,
    ): Pair<Int, Int> {
        val scopeKey = scope.storageKey()
        val openReservations = countOpenReservationsOnConnection(connection, scope)
        var openOrdersOrCollections = 0
        val unlockedOpenOrderIds = mutableSetOf<String>()
        connection.usePrepared(
            "SELECT kind, id, payload FROM aggregate_state WHERE scope = ? AND kind IN ('sales.order', 'sales.collection')",
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            while (stmt.step()) {
                val kind = stmt.getText(0)
                val id = stmt.getText(1)
                val stored = stmt.getBlob(2)
                val jsonText = decodeAggregateJson(stored)
                if (jsonText == null || !MasterHistoryCompactionExecutorV1.isSettledOrderOrCollectionJson(kind, jsonText)) {
                    if (kind == "sales.order" && jsonText != null && isUnlockedUnpaidDraftOrderJson(jsonText)) {
                        unlockedOpenOrderIds += id
                    } else {
                        openOrdersOrCollections++
                    }
                }
            }
        }
        if (unlockedOpenOrderIds.isNotEmpty()) {
            openOrdersOrCollections += if (authority == null || eligibleLastSequence == null) {
                unlockedOpenOrderIds.size
            } else {
                countUnlockedOrdersNotStrictlyAfter(
                    connection = connection,
                    scope = scope,
                    authority = authority,
                    eligibleLastSequence = eligibleLastSequence,
                    unlockedOpenOrderIds = unlockedOpenOrderIds,
                )
            }
        }
        return openReservations to openOrdersOrCollections
    }

    private fun isUnlockedUnpaidDraftOrderJson(jsonText: String): Boolean {
        val root = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull() as? JsonObject ?: return false
        val state = root["state"] as? JsonObject ?: return false
        val paidSaleId = (state["paidSaleId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val collectionId = (state["collectionId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val handoff = state["handoff"]
        val hasHandoff = handoff != null && handoff !is kotlinx.serialization.json.JsonNull
        return paidSaleId.isNullOrBlank() && collectionId.isNullOrBlank() && !hasHandoff
    }

    /**
     * Returns how many [unlockedOpenOrderIds] cannot be proven to exist strictly after
     * [eligibleLastSequence] in [authority]'s hot journal window. Fail-closed: any order with
     * a write in `<= eligibleLastSequence` (or another epoch), any decode failure, or any order
     * with no retained journal write at all counts as blocking compaction.
     */
    private suspend fun countUnlockedOrdersNotStrictlyAfter(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity,
        eligibleLastSequence: Long,
        unlockedOpenOrderIds: Set<String>,
    ): Int {
        val scopeKey = scope.storageKey()
        val epoch = authority.epoch.value
        val coldTouched = mutableSetOf<String>()
        val hotTouched = mutableSetOf<String>()
        val streamedOps = mutableListOf<Pair<String, Boolean>>() // (operationId, isStrictlyHot)
        var decodeFailed = false

        connection.usePrepared(
            """
            SELECT j.sequence, j.operationId, j.previousHash, j.hash, j.envelope,
                   o.actorId, o.command, o.commandVersion, o.digest, o.outcome,
                   o.resultHash, o.committedAt, o.result, o.authenticationId, o.policyRevision,
                   j.assignmentId, j.epoch
            FROM journal_envelope j
            JOIN operation_result o
              ON o.scope = j.scope AND o.operationId = j.operationId
            WHERE j.scope = ?
            """.trimIndent(),
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            while (stmt.step()) {
                val seq = stmt.getLong(0)
                val opIdStr = stmt.getText(1)
                val rowEpoch = stmt.getLong(16)
                val isStrictlyHot = rowEpoch == epoch && seq > eligibleLastSequence
                val envelopeBytes = stmt.getBlob(4)
                val rootTag = MasterHistoryCompactionExecutorV1.extractFramedEnvelopeTag(envelopeBytes)
                when (rootTag) {
                    "ukkera.journal/root/v2" -> streamedOps += opIdStr to isStrictlyHot
                    "ukkera.journal/v1",
                    StorageBlobCompressionV1.JOURNAL_ENVELOPE_LZ4_TAG,
                    NativeOriginalRetainedCodecV1.JOURNAL_TAG -> {
                        val opRow = OperationRow(
                            scope = scopeKey, operationId = opIdStr, actorId = stmt.getText(5),
                            command = stmt.getText(6), commandVersion = stmt.getLong(7).toInt(),
                            digest = stmt.getText(8), outcome = stmt.getText(9),
                            result = stmt.getBlob(12), resultHash = stmt.getText(10),
                            sequence = seq, epoch = rowEpoch,
                            committedAt = stmt.getText(11), authenticationId = stmt.getText(13),
                            policyRevision = stmt.getLong(14),
                        )
                        val jRow = JournalRow(
                            scope = scopeKey, sequence = seq, operationId = opIdStr,
                            assignmentId = stmt.getText(15), epoch = rowEpoch,
                            previousHash = stmt.getText(2), hash = stmt.getText(3),
                            envelope = envelopeBytes,
                        )
                        val decoded = runCatching {
                            decodeRetainedCommand(scope, OperationId(opIdStr), opRow, jRow)
                        }.getOrNull()
                        if (decoded == null) {
                            decodeFailed = true
                            break
                        }
                        for (write in decoded.aggregateWrites) {
                            if (write.key.kind == "sales.order" && write.key.id.value in unlockedOpenOrderIds) {
                                if (isStrictlyHot) hotTouched += write.key.id.value else coldTouched += write.key.id.value
                            }
                        }
                    }
                    else -> {
                        decodeFailed = true
                        break
                    }
                }
            }
        }
        if (decodeFailed) return unlockedOpenOrderIds.size
        for ((opIdStr, isStrictlyHot) in streamedOps) {
            val parser = StockFrameStreamDecoderV2 { rawFrame ->
                val decoded = RetainedCommandFramesV2.decode(rawFrame)
                if (decoded is RetainedCommandFrameV2.Write &&
                    decoded.value.key.kind == "sales.order" &&
                    decoded.value.key.id.value in unlockedOpenOrderIds
                ) {
                    if (isStrictlyHot) hotTouched += decoded.value.key.id.value else coldTouched += decoded.value.key.id.value
                }
            }
            var parsedOk = false
            try {
                parsedOk = connection.usePrepared(
                    "SELECT byteCount, payload, payloadHash FROM journal_fragment_v2 WHERE scope = ? AND operationId = ? ORDER BY ordinal ASC",
                ) { stmt ->
                    stmt.bindText(1, scopeKey)
                    stmt.bindText(2, opIdStr)
                    while (stmt.step()) {
                        val byteCount = stmt.getLong(0)
                        if (byteCount !in 1L..STOCK_JOURNAL_FRAGMENT_BYTES_V2.toLong()) return@usePrepared false
                        val storedPayload = stmt.getBlob(1)
                        val plainPayload = StorageBlobCompressionV1.decode(
                            storedPayload,
                            STOCK_JOURNAL_FRAGMENT_BYTES_V2,
                            expectedLength = byteCount.toInt(),
                        )
                        if (plainPayload !== storedPayload) storedPayload.fill(0)
                        val payloadHash = stmt.getText(2)
                        try {
                            if (plainPayload.size.toLong() != byteCount || sha256(plainPayload).value != payloadHash) {
                                return@usePrepared false
                            }
                            parser.append(plainPayload)
                        } finally {
                            plainPayload.fill(0)
                        }
                    }
                    true
                }
                if (parsedOk) parser.finish()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                parsedOk = false
            } finally {
                parser.clear()
            }
            if (!parsedOk) return unlockedOpenOrderIds.size
        }
        return unlockedOpenOrderIds.count { id -> id !in hotTouched || id in coldTouched }
    }

    private suspend fun inspectOperationalGuardsOnConnection(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity? = null,
        eligibleLastSequence: Long? = null,
    ): CompactionOperationalGuardsV1 {
        val scopeKey = scope.storageKey()
        val (openReservations, openOrdersOrCollections) = countOpenOperationalRecordsOnConnection(
            connection = connection,
            scope = scope,
            authority = authority,
            eligibleLastSequence = eligibleLastSequence,
        )
        // 1. Open cash shifts / active drawer or custodian custody (indexed O(1) lookup in unique_claim).
        var hasOpenCustodyOrShift = false
        connection.usePrepared(
            "SELECT COUNT(*) FROM unique_claim WHERE scope = ? AND namespace IN ('sales.cash.active_drawer', 'sales.cash.active_custodian')",
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            if (stmt.step() && stmt.getLong(0) > 0L) hasOpenCustodyOrShift = true
        }
        // 2. Open restaurant / café food orders not yet closed/cancelled.
        if (!hasOpenCustodyOrShift) {
            connection.usePrepared(
                "SELECT payload FROM aggregate_state WHERE scope = ? AND kind = 'sales.food.order'",
            ) { stmt ->
                stmt.bindText(1, scopeKey)
                while (stmt.step()) {
                    val jsonText = decodeAggregateJson(stmt.getBlob(0))
                    if (jsonText == null || !isClosedFoodOrderJson(jsonText)) {
                        hasOpenCustodyOrShift = true
                        break
                    }
                }
            }
        }
        // 3. Active return / refund remedies not yet settled:
        //    - sales.return.claim: active while acceptedReturnId is absent/blank.
        //    - sales.return.case: active while stage is PENDING/BOUND_UNACCEPTED or acceptedReturnId is absent.
        //    - sales.return.accepted: active while any attempt is AWAITING_ATTESTATION/OUTCOME_UNKNOWN
        //      or any tenderObligation is not fully covered by ATTESTED_PAID attempts.
        var hasActiveRemedyOrClaim = false
        connection.usePrepared(
            "SELECT kind, payload FROM aggregate_state WHERE scope = ? AND kind IN ('sales.return.claim', 'sales.return.case', 'sales.return.accepted')",
        ) { stmt ->
            stmt.bindText(1, scopeKey)
            while (stmt.step()) {
                val kind = stmt.getText(0)
                val jsonText = decodeAggregateJson(stmt.getBlob(1))
                val settled = when {
                    jsonText == null -> false
                    kind == "sales.return.claim" -> isSettledReturnClaimJson(jsonText)
                    kind == "sales.return.case" -> isSettledReturnCaseJson(jsonText)
                    kind == "sales.return.accepted" -> isSettledAcceptedReturnJson(jsonText)
                    else -> false
                }
                if (!settled) {
                    hasActiveRemedyOrClaim = true
                    break
                }
            }
        }
        return CompactionOperationalGuardsV1(
            openReservationCount = openReservations,
            openOrderOrCollectionCount = openOrdersOrCollections,
            hasOpenCustodyOrShift = hasOpenCustodyOrShift,
            hasActiveRemedyOrClaim = hasActiveRemedyOrClaim,
        )
    }

    private fun decodeAggregateJson(stored: ByteArray): String? = try {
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

    /**
     * Production `sales.food.order` serializes `FoodEnvelopeV1` with `body` (`FoodBodyV1.Order`).
     * Closed orders (including merged-out checks) have a non-blank `body.closedByOperationId`
     * and null/absent `body.handoff`.
     */
    private fun isClosedFoodOrderJson(jsonText: String): Boolean {
        val root = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull() as? JsonObject ?: return false
        val body = root["body"] as? JsonObject ?: return false
        val closedByOp = (body["closedByOperationId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (closedByOp.isNullOrBlank()) return false
        val handoff = body["handoff"]
        return handoff == null || handoff is JsonNull
    }

    /**
     * Production `sales.return.claim` serializes `StoredSnapshotEnvelope<StoredReturnClaim>`.
     * A claim is no longer pending once `state.acceptedReturnId` is populated (at which point
     * refund settlement is tracked by `sales.return.accepted`).
     */
    private fun isSettledReturnClaimJson(jsonText: String): Boolean {
        val root = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull() as? JsonObject ?: return false
        val state = root["state"] as? JsonObject ?: return false
        val acceptedReturnId = (state["acceptedReturnId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return !acceptedReturnId.isNullOrBlank()
    }

    /**
     * Production `sales.return.case` serializes `LocalReturnCaseStateV1`.
     * Stages `PENDING` and `BOUND_UNACCEPTED` are active remedies; once transitioned to
     * `ACCEPTED_DISPOSITION_PENDING` with a non-blank `acceptedReturnId`, settlement is tracked
     * by `sales.return.accepted`.
     */
    private fun isSettledReturnCaseJson(jsonText: String): Boolean {
        val root = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull() as? JsonObject ?: return false
        val stage = (root["stage"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false
        if (stage != "ACCEPTED_DISPOSITION_PENDING") return false
        val acceptedReturnId = (root["acceptedReturnId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return !acceptedReturnId.isNullOrBlank()
    }

    /**
     * Production `sales.return.accepted` serializes `StoredSnapshotEnvelope<StoredAcceptedReturn>`.
     * Settled iff no attempt is in `AWAITING_ATTESTATION` or `OUTCOME_UNKNOWN` and every
     * `tenderObligations` entry is fully covered by `ATTESTED_PAID` attempts for the same
     * `originalPaymentId` and currency. Fails closed on any malformed or overflowed JSON.
     */
    private fun isSettledAcceptedReturnJson(jsonText: String): Boolean {
        val root = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull() as? JsonObject ?: return false
        val state = root["state"] as? JsonObject ?: return false
        val obligations = state["tenderObligations"] as? JsonArray ?: return false
        val attempts = state["attempts"] as? JsonArray ?: return false

        val requiredByPayment = HashMap<Pair<String, String>, Long>()
        for (item in obligations) {
            val obj = item as? JsonObject ?: return false
            val paymentId = (obj["originalPaymentId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?.takeIf { it.isNotBlank() } ?: return false
            val amountObj = obj["amount"] as? JsonObject ?: return false
            val currency = (amountObj["currency"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?.takeIf { it.isNotBlank() } ?: return false
            val minor = (amountObj["minor"] as? JsonPrimitive)?.content?.toLongOrNull() ?: return false
            if (minor < 0L) return false
            val key = paymentId to currency
            val prev = requiredByPayment[key] ?: 0L
            if (prev > Long.MAX_VALUE - minor) return false
            requiredByPayment[key] = prev + minor
        }

        val paidByPayment = HashMap<Pair<String, String>, Long>()
        for (item in attempts) {
            val obj = item as? JsonObject ?: return false
            val status = (obj["status"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return false
            if (status == "AWAITING_ATTESTATION" || status == "OUTCOME_UNKNOWN") return false
            if (status == "ATTESTED_PAID") {
                val paymentId = (obj["originalPaymentId"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?.takeIf { it.isNotBlank() } ?: return false
                val amountObj = obj["amount"] as? JsonObject ?: return false
                val currency = (amountObj["currency"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?.takeIf { it.isNotBlank() } ?: return false
                val minor = (amountObj["minor"] as? JsonPrimitive)?.content?.toLongOrNull() ?: return false
                if (minor <= 0L) return false
                val key = paymentId to currency
                val prev = paidByPayment[key] ?: 0L
                if (prev > Long.MAX_VALUE - minor) return false
                paidByPayment[key] = prev + minor
            } else if (status != "NOT_PAID") {
                return false
            }
        }

        for ((key, requiredMinor) in requiredByPayment) {
            if ((paidByPayment[key] ?: 0L) < requiredMinor) return false
        }
        return true
    }

    private suspend fun readMaxCommittedAtMillisOnConnection(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity,
        firstSequence: Long,
        lastSequence: Long,
    ): Long? = connection.usePrepared(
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

    private suspend fun readSequenceRangeStatsOnConnection(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity,
        firstSequence: Long,
        lastSequence: Long,
    ): Pair<Long, Long> = connection.usePrepared(
        """
        SELECT COUNT(*), COALESCE(SUM(length(j.envelope) + length(o.result)), 0)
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
        if (stmt.step()) {
            stmt.getLong(0) to stmt.getLong(1)
        } else {
            0L to 0L
        }
    }

    private suspend fun readJournalBoundsOnConnection(
        connection: Transactor,
        scope: BranchScope,
        authority: AuthorityIdentity,
    ): Pair<Long, Long>? = connection.usePrepared(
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
