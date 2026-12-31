package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.database.BranchOperationalCompactionPolicyV1
import com.ukkera.pos.database.LocalEvidenceRetentionProfileV1
import com.ukkera.pos.database.LocalMasterCompactionOutcomeV1
import com.ukkera.pos.database.LocalMasterCompactionStatusV1
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalVerifiedBackupCoverageV1
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.recovery.store.MasterBackupVerification
import com.ukkera.pos.recovery.store.MasterStateBackupService
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.UtcInstant
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex

/**
 * Binding Owner Decision #6 (#303 / #730) automatic idle & on-demand storage maintenance policy.
 *
 * Enforces every non-negotiable safety floor:
 * - `retentionDays >= 90` days full hot operational & return/warranty retention,
 * - `minimumCursorLagPositions >= 4_096` trailing journal positions,
 * - `minimumCursorLagBytes >= 4_194_304` (4 MiB) trailing journal envelope bytes,
 * - `minimumRetainedClientArchiveSegments >= 1` newest sealed LAN client archive segment,
 * - verified encrypted backup chain & covering archive proof required BEFORE any Master compaction,
 * - durable archive persistence & watermark advancement before reporting `Compacted`,
 * - active holds & open operational records (orders/collections/reservations/shifts) protected.
 */
public data class LocalStorageMaintenanceScheduleConfigV1(
    public val retentionDays: Int = BranchOperationalCompactionPolicyV1.MINIMUM_OPERATIONAL_HOT_DAYS,
    public val minimumCursorLagPositions: Long = BranchOperationalCompactionPolicyV1.MINIMUM_CURSOR_LAG_POSITIONS,
    public val minimumCursorLagBytes: Long = BranchOperationalCompactionPolicyV1.MINIMUM_CURSOR_LAG_BYTES,
    public val minimumRunIntervalMillis: Long = DEFAULT_IDLE_INTERVAL_MILLIS,
    public val minimumRetainedClientArchiveSegments: Int = 1,
) {
    init {
        require(retentionDays >= BranchOperationalCompactionPolicyV1.MINIMUM_OPERATIONAL_HOT_DAYS) {
            "retentionDays must be >= ${BranchOperationalCompactionPolicyV1.MINIMUM_OPERATIONAL_HOT_DAYS} (Decision #6)"
        }
        require(minimumCursorLagPositions >= BranchOperationalCompactionPolicyV1.MINIMUM_CURSOR_LAG_POSITIONS) {
            "minimumCursorLagPositions must be >= ${BranchOperationalCompactionPolicyV1.MINIMUM_CURSOR_LAG_POSITIONS}"
        }
        require(minimumCursorLagBytes >= BranchOperationalCompactionPolicyV1.MINIMUM_CURSOR_LAG_BYTES) {
            "minimumCursorLagBytes must be >= ${BranchOperationalCompactionPolicyV1.MINIMUM_CURSOR_LAG_BYTES}"
        }
        require(minimumRunIntervalMillis in 60_000L..30L * 24 * 60 * 60 * 1000) {
            "minimumRunIntervalMillis must be between 1 minute and 30 days"
        }
        require(minimumRetainedClientArchiveSegments >= 1) {
            "minimumRetainedClientArchiveSegments must be >= 1"
        }
    }

    public fun toCompactionPolicy(): BranchOperationalCompactionPolicyV1 = BranchOperationalCompactionPolicyV1(
        retentionProfile = LocalEvidenceRetentionProfileV1(
            receiptRemedyWindowDays = retentionDays,
            accountingRecordWindowDays = retentionDays,
            legalClaimWindowDays = retentionDays,
            minimumHotIndexTailCount = minimumCursorLagPositions,
        ),
        minimumCursorLagPositions = minimumCursorLagPositions,
        minimumCursorLagBytes = minimumCursorLagBytes,
    )

    public companion object {
        public const val DEFAULT_IDLE_INTERVAL_MILLIS: Long = 24L * 60 * 60 * 1000
        public const val MILLIS_PER_DAY: Long = 24L * 60 * 60 * 1000
    }
}

public enum class LocalStorageMaintenanceTrigger {
    SCHEDULED_IDLE,
    ON_DEMAND,
}

public enum class LocalStorageMaintenanceSkipReason {
    NOT_DUE,
    BUSY,
    MASTER_NOT_OPERATIONAL,
}

public data class VerifiedBackupProofSnapshotV1(
    public val backupChainIntact: Boolean,
    public val backupCount: Int,
    public val newestBackupId: DomainId?,
    public val newestBackupVerified: Boolean,
    public val newestBackupProofRef: RecoveryEvidenceRef?,
    public val newestBackupInstallationId: DomainId? = null,
    public val newestBackupCreatedAtEpochMillis: Long? = null,
    public val newestBackupCoveredSequence: Long? = null,
    public val newestBackupHistoryGeneration: Long? = null,
) {
    public val readyForCompaction: Boolean
        get() = backupChainIntact && backupCount > 0 && newestBackupVerified && newestBackupProofRef != null

    /**
     * Verifies that the verified encrypted backup actually covers the eligible compaction prefix:
     * same `installationId`, `createdAtEpochMillis >= eligibleNewestCommittedAtMillis`, and when
     * present `coveredSequence >= eligibleLastSequence` with non-negative `historyGeneration`.
     */
    public fun coversEligiblePrefix(status: LocalMasterCompactionStatusV1): Boolean {
        if (!readyForCompaction) return false
        val expectedInstallation = status.installationId ?: return false
        val newestEligibleMillis = status.eligibleNewestCommittedAtMillis ?: return false
        val backupCreatedAt = newestBackupCreatedAtEpochMillis ?: return false
        if (newestBackupInstallationId != expectedInstallation || backupCreatedAt < newestEligibleMillis) {
            return false
        }
        val coveredSeq = newestBackupCoveredSequence
        val eligibleLastSeq = status.eligibleLastSequence
        if (coveredSeq != null && eligibleLastSeq != null && coveredSeq < eligibleLastSeq) {
            return false
        }
        val historyGen = newestBackupHistoryGeneration
        if (historyGen != null && historyGen < 0L) {
            return false
        }
        return true
    }

    public fun toCoverage(): LocalVerifiedBackupCoverageV1? {
        val proof = newestBackupProofRef ?: return null
        val installationId = newestBackupInstallationId ?: return null
        val createdAt = newestBackupCreatedAtEpochMillis ?: return null
        if (!readyForCompaction) return null
        return LocalVerifiedBackupCoverageV1(
            proof = proof,
            installationId = installationId,
            createdAtEpochMillis = createdAt,
            coveredSequence = newestBackupCoveredSequence,
            historyGeneration = newestBackupHistoryGeneration,
        )
    }
}

/**
 * Bounded, non-secret report produced by [LocalStorageMaintenanceSchedulerV1] (#730).
 */
public data class LocalStorageMaintenanceRunReportV1(
    public val trigger: LocalStorageMaintenanceTrigger,
    public val ranAtEpochMillis: Long,
    public val skipped: LocalStorageMaintenanceSkipReason? = null,
    public val backupProof: VerifiedBackupProofSnapshotV1? = null,
    public val masterStatus: LocalMasterCompactionStatusV1? = null,
    public val masterCompactionOutcome: LocalMasterCompactionOutcomeV1? = null,
    public val clientArchiveOutcome: LocalClientArchivePruneOutcomeV1? = null,
)

/**
 * Safe automatic idle & on-demand storage maintenance scheduler (#730 / Decision #6).
 *
 * Never weakens Room v10 triggers, never performs destructive resets, never stalls active
 * checkouts (non-blocking lock acquisition on idle runs), and strictly refuses Master compaction
 * whenever encrypted backup proof is missing/unverified/stale, durable archive custody is
 * unavailable, holds are active, or fewer than 90 days / 4,096 positions / 4 MiB are eligible.
 */
public class LocalStorageMaintenanceSchedulerV1(
    public val config: LocalStorageMaintenanceScheduleConfigV1 = LocalStorageMaintenanceScheduleConfigV1(),
    private val operationalMaster: () -> LocalSetupMaster?,
    private val backupServiceProvider: () -> MasterStateBackupService?,
    private val compactedArchivesProvider: () -> LocalCompactedArchiveCustody? = { null },
    private val clientArchivePruner: LocalClientArchivePruner? = null,
    private val clockMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val compactionPolicyOverride: BranchOperationalCompactionPolicyV1? = null,
) {
    private val mutex = Mutex()
    private val policy = compactionPolicyOverride ?: config.toCompactionPolicy()
    private var lastCompletedScheduledEpochMillis: Long? = null

    /** Read-only status inspection without running compaction or pruning. */
    public suspend fun inspectStatus(): LocalStorageMaintenanceRunReportV1 {
        val nowMillis = clockMillis()
        val now = UtcInstant(Instant.fromEpochMilliseconds(nowMillis))
        val backupProof = evaluateBackupProof(verifyNewestArchive = false)
        val master = operationalMaster()?.takeIf { it.mode.value == LocalMasterLifecycleMode.OPERATIONAL }
        val status = master?.let { inspectWithArchiveWatermark(it, now) }
        return LocalStorageMaintenanceRunReportV1(
            trigger = LocalStorageMaintenanceTrigger.ON_DEMAND,
            ranAtEpochMillis = nowMillis,
            skipped = if (master == null) LocalStorageMaintenanceSkipReason.MASTER_NOT_OPERATIONAL else null,
            backupProof = backupProof,
            masterStatus = status,
        )
    }

    /**
     * Runs safe backup-gated 90-day Master compaction (when eligible & idle) and >90-day LAN client
     * archive segment pruning. Never fails the caller on transient busyness.
     */
    public suspend fun runMaintenance(
        trigger: LocalStorageMaintenanceTrigger,
        runMasterCompaction: Boolean = true,
        runClientArchivePrune: Boolean = true,
    ): LocalStorageMaintenanceRunReportV1 {
        val nowMillis = clockMillis()
        if (trigger == LocalStorageMaintenanceTrigger.SCHEDULED_IDLE) {
            if (!mutex.tryLock()) {
                return LocalStorageMaintenanceRunReportV1(
                    trigger = trigger,
                    ranAtEpochMillis = nowMillis,
                    skipped = LocalStorageMaintenanceSkipReason.BUSY,
                )
            }
        } else {
            mutex.lock()
        }
        return try {
            if (trigger == LocalStorageMaintenanceTrigger.SCHEDULED_IDLE) {
                val lastRun = lastCompletedScheduledEpochMillis
                if (lastRun != null && nowMillis - lastRun in 0L until config.minimumRunIntervalMillis) {
                    return LocalStorageMaintenanceRunReportV1(
                        trigger = trigger,
                        ranAtEpochMillis = nowMillis,
                        skipped = LocalStorageMaintenanceSkipReason.NOT_DUE,
                    )
                }
            }
            val now = UtcInstant(Instant.fromEpochMilliseconds(nowMillis))
            var backupProof: VerifiedBackupProofSnapshotV1? = null
            var masterStatus: LocalMasterCompactionStatusV1? = null
            var masterOutcome: LocalMasterCompactionOutcomeV1? = null

            if (runMasterCompaction) {
                val master = operationalMaster()?.takeIf { it.mode.value == LocalMasterLifecycleMode.OPERATIONAL }
                if (master == null) {
                    masterOutcome = LocalMasterCompactionOutcomeV1.Unavailable
                } else {
                    backupProof = evaluateBackupProof(verifyNewestArchive = true)
                    val archives = compactedArchivesProvider()
                    masterStatus = inspectWithArchiveWatermark(master, now)
                    masterOutcome = when {
                        masterStatus == null -> LocalMasterCompactionOutcomeV1.Busy
                        masterStatus.hasActiveHolds -> LocalMasterCompactionOutcomeV1.Refused(
                            reason = "ACTIVE_HOLD_PRESENT",
                            status = masterStatus,
                        )
                        !masterStatus.hasEligiblePrefix -> LocalMasterCompactionOutcomeV1.NothingEligible(masterStatus)
                        !backupProof.readyForCompaction -> LocalMasterCompactionOutcomeV1.Refused(
                            reason = "VERIFIED_BACKUP_REQUIRED",
                            status = masterStatus,
                        )
                        !backupProof.coversEligiblePrefix(masterStatus) -> LocalMasterCompactionOutcomeV1.Refused(
                            reason = "BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE",
                            status = masterStatus,
                        )
                        archives == null -> LocalMasterCompactionOutcomeV1.Refused(
                            reason = "ARCHIVE_STORAGE_UNAVAILABLE",
                            status = masterStatus,
                        )
                        else -> {
                            val coverage = checkNotNull(backupProof.toCoverage())
                            val proofRef = coverage.proof
                            val verifier = RecoveryEvidenceVerifier { assertion ->
                                if (assertion.evidence.isNotEmpty() && assertion.evidence.all { it == proofRef }) {
                                    EvidenceVerification.VERIFIED
                                } else {
                                    EvidenceVerification.REFUSED
                                }
                            }
                            master.executeBackupGatedCompaction(
                                now = now,
                                backupCoverage = coverage,
                                verifier = verifier,
                                archiveSegmentSink = archives,
                                alreadyArchivedThroughSequence = masterStatus.alreadyArchivedThroughSequence,
                                policy = policy,
                            )
                        }
                    }
                }
            }

            val clientOutcome = if (runClientArchivePrune) {
                pruneClientArchiveLocked(nowMillis)
            } else {
                null
            }

            if (trigger == LocalStorageMaintenanceTrigger.SCHEDULED_IDLE &&
                masterOutcome != LocalMasterCompactionOutcomeV1.Busy
            ) {
                lastCompletedScheduledEpochMillis = nowMillis
            }

            LocalStorageMaintenanceRunReportV1(
                trigger = trigger,
                ranAtEpochMillis = nowMillis,
                backupProof = backupProof,
                masterStatus = masterStatus,
                masterCompactionOutcome = masterOutcome,
                clientArchiveOutcome = clientOutcome,
            )
        } finally {
            mutex.unlock()
        }
    }

    /** Standalone >90-day client archive pruning trigger (safe even when Master has nothing eligible). */
    public suspend fun pruneClientArchiveOnly(): LocalStorageMaintenanceRunReportV1 =
        runMaintenance(
            trigger = LocalStorageMaintenanceTrigger.ON_DEMAND,
            runMasterCompaction = false,
            runClientArchivePrune = true,
        )

    private suspend fun inspectWithArchiveWatermark(
        master: LocalSetupMaster,
        now: UtcInstant,
    ): LocalMasterCompactionStatusV1? {
        val rawStatus = master.inspectCompactionStatus(now, alreadyArchivedThroughSequence = null, policy = policy)
            ?: return null
        val archives = compactedArchivesProvider() ?: return rawStatus
        val instId = rawStatus.installationId ?: return rawStatus
        val epoch = rawStatus.authorityEpoch ?: return rawStatus
        val archivedThrough = try {
            archives.highestArchivedSequence(instId, epoch)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("setup.maintenance", "highest_archived_sequence_failed", error = failure)
            null
        } ?: return rawStatus
        return master.inspectCompactionStatus(now, alreadyArchivedThroughSequence = archivedThrough, policy = policy)
    }

    private suspend fun pruneClientArchiveLocked(nowMillis: Long): LocalClientArchivePruneOutcomeV1 {
        val pruner = clientArchivePruner ?: return LocalClientArchivePruneOutcomeV1.Unavailable
        val retentionMillis = config.retentionDays.toLong() * LocalStorageMaintenanceScheduleConfigV1.MILLIS_PER_DAY
        val cutoffMillis = (nowMillis - retentionMillis).coerceAtLeast(0L)
        return try {
            pruner.pruneOlderThan(
                cutoff = UtcInstant(Instant.fromEpochMilliseconds(cutoffMillis)),
                minimumRetainedSegments = config.minimumRetainedClientArchiveSegments,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("setup.maintenance", "client_archive_prune_failed", error = failure)
            LocalClientArchivePruneOutcomeV1.Unavailable
        }
    }

    private suspend fun evaluateBackupProof(verifyNewestArchive: Boolean): VerifiedBackupProofSnapshotV1 {
        val service = backupServiceProvider()
            ?: return VerifiedBackupProofSnapshotV1(
                backupChainIntact = false,
                backupCount = 0,
                newestBackupId = null,
                newestBackupVerified = false,
                newestBackupProofRef = null,
            )
        return try {
            val report = service.verifyChain()
            val newest = report.entries.maxByOrNull { it.sequence }
            if (!report.intact || newest == null) {
                return VerifiedBackupProofSnapshotV1(
                    backupChainIntact = report.intact,
                    backupCount = report.entries.size,
                    newestBackupId = newest?.backupId,
                    newestBackupVerified = false,
                    newestBackupProofRef = null,
                )
            }
            if (!verifyNewestArchive) {
                return VerifiedBackupProofSnapshotV1(
                    backupChainIntact = true,
                    backupCount = report.entries.size,
                    newestBackupId = newest.backupId,
                    newestBackupVerified = false,
                    newestBackupProofRef = null,
                    newestBackupInstallationId = newest.installationId,
                    newestBackupCreatedAtEpochMillis = newest.createdAtEpochMillis,
                )
            }
            when (val verified = service.verifyBackup(newest.backupId)) {
                is MasterBackupVerification.Verified -> {
                    val entry = verified.entry
                    val proofDigest = sha256(
                        "ukkera.master-backup-proof/v1/${entry.installationId.value}/${entry.backupId.value}/${entry.sequence}/${entry.createdAtEpochMillis}/${entry.snapshotBytes}"
                            .encodeToByteArray(),
                    ).value
                    VerifiedBackupProofSnapshotV1(
                        backupChainIntact = true,
                        backupCount = report.entries.size,
                        newestBackupId = entry.backupId,
                        newestBackupVerified = true,
                        newestBackupProofRef = RecoveryEvidenceRef(
                            evidenceId = entry.backupId,
                            contentSha256 = proofDigest,
                        ),
                        newestBackupInstallationId = entry.installationId,
                        newestBackupCreatedAtEpochMillis = entry.createdAtEpochMillis,
                    )
                }
                is MasterBackupVerification.Refused -> VerifiedBackupProofSnapshotV1(
                    backupChainIntact = false,
                    backupCount = report.entries.size,
                    newestBackupId = newest.backupId,
                    newestBackupVerified = false,
                    newestBackupProofRef = null,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            PosDiag.warn("setup.maintenance", "backup_proof_evaluation_failed", error = failure)
            VerifiedBackupProofSnapshotV1(
                backupChainIntact = false,
                backupCount = 0,
                newestBackupId = null,
                newestBackupVerified = false,
                newestBackupProofRef = null,
            )
        }
    }
}
