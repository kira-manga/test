package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupMaintenanceOutcome
import com.ukkera.pos.app.setup.LocalSetupMaintenanceView
import com.ukkera.pos.app.setup.LocalSetupMasterBackupEntry
import com.ukkera.pos.app.setup.LocalSetupMasterBackupOutcome
import com.ukkera.pos.app.setup.LocalSetupMasterBackupView
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterCompactionOutcomeV1
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.recovery.store.MasterBackupOutcome
import com.ukkera.pos.recovery.store.MasterBackupTrigger
import com.ukkera.pos.recovery.store.MasterBackupVerification
import com.ukkera.pos.recovery.store.MasterRecordedRestoreMigrationCoordinator
import com.ukkera.pos.recovery.store.MasterRecordedRestoreOutcome
import com.ukkera.pos.recovery.store.MasterRestoreAnchorResolver
import com.ukkera.pos.recovery.store.MasterRestoreApproval
import com.ukkera.pos.recovery.store.MasterRestoreAuthority
import com.ukkera.pos.recovery.store.MasterRestoreRefusal
import com.ukkera.pos.recovery.store.MasterStateBackupService
import com.ukkera.pos.recovery.store.MasterStateSnapshotSource
import com.ukkera.pos.security.LocalMasterLifecycleAction
import com.ukkera.pos.types.DomainId
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException

/** Internal unit of admitted setup work executed under [LocalSetupCoordinator]'s watch and cleanup. */
internal class SetupOperation(
    val execute: suspend () -> Unit,
    val clear: () -> Unit = {},
)

internal fun setupOperation(clear: () -> Unit = {}, execute: suspend () -> Unit): SetupOperation =
    SetupOperation(execute, clear)

/** Sentinel thrown when an admitted operation requires an original setup state or prerequisite. */
internal class SetupOriginalRequired : RuntimeException("Original setup action required")

/**
 * Owns Master encrypted backup custody, restore verification, and 90-day backup-gated storage
 * maintenance / client archive pruning for [LocalSetupCoordinator].
 */
internal class SetupBackupAndMaintenanceCoordinator(
    private val gate: LocalSetupMonitor,
    private val services: LocalSetupNativeServices,
    private val launchRecord: LocalMasterLaunchRecord,
    private val stopBindingIntents: LocalMasterLifecycleIntentStore?,
    private val isRetiringLocked: () -> Boolean,
    private val isViewLockedLocked: () -> Boolean,
    private val hasActiveNativeLocked: () -> Boolean,
    private val operationalBackupMaster: () -> LocalSetupMaster?,
    private val requireOperationalTargetMasterLocked: () -> LocalSetupMaster,
    private val readLifecycleStore: (LocalMasterLifecycleIntentStore) -> LocalMasterLifecycleIntentRead,
    private val change: ((LocalSetupView) -> LocalSetupView) -> Unit,
    private val start: (LocalSetupWork, Set<LocalSetupPhase>, () -> SetupOperation) -> Unit,
    private val stopLifecyclePhases: Set<LocalSetupPhase>,
    private val resumeLifecyclePhases: Set<LocalSetupPhase>,
) {
    // One backup service per coordinator lifetime, so every backup/verify/restore on this
    // platform vault is serialized by its single mutex. Guarded by [gate].
    private var masterBackupService: MasterStateBackupService? = null
    private var storageMaintenanceScheduler: LocalStorageMaintenanceSchedulerV1? = null

    private fun masterBackupService(backups: LocalSetupMasterBackups): MasterStateBackupService = withSetupLock(gate) {
        masterBackupService ?: MasterStateBackupService(
            configuration = backups.configuration,
            // Late-bound: only the CURRENT operational Master of this coordinator captures.
            source = MasterStateSnapshotSource {
                backups.capture(checkNotNull(operationalBackupMaster()) { "No operational Master" })
            },
            custody = backups.keys,
            vault = backups.vault,
            authority = MasterRestoreAuthority { approval, _, installationId -> restoreApprovalHolds(approval, installationId) },
        ).also { masterBackupService = it }
    }

    /**
     * Restore approval = the durable, exactly bound authenticated current-authority STOP
     * (MASTER_LIFECYCLE, Master-enforced and audited) of the same installation, re-read from
     * storage at the moment of restore while the launch projection is still STOPPED. A cached
     * approval object, UI state or an absent/legacy binding never approves.
     */
    private fun restoreApprovalHolds(approval: MasterRestoreApproval, installationId: DomainId): Boolean {
        if (withSetupLock(gate) { isRetiringLocked() || hasActiveNativeLocked() }) return false
        if (launchRecord.read() != LocalMasterLaunchRecord.Read.Stopped) return false
        val store = stopBindingIntents ?: return false
        val binding = (readLifecycleStore(store) as? LocalMasterLifecycleIntentRead.Retained)?.intent ?: return false
        return binding.request.action == LocalMasterLifecycleAction.STOP &&
            binding.request.requestId == approval.approvalId &&
            binding.installationId == approval.installationId && binding.installationId == installationId
    }

    private suspend fun publishMasterBackups(
        service: MasterStateBackupService,
        outcome: LocalSetupMasterBackupOutcome? = null,
        outcomeBackupId: DomainId? = null,
        reason: String? = null,
    ) {
        val report = service.verifyChain()
        val entries = report.entries.map {
            LocalSetupMasterBackupEntry(
                it.backupId,
                it.sequence,
                it.createdAtEpochMillis,
                it.trigger == MasterBackupTrigger.SCHEDULED,
                it.schemaVersion,
                it.snapshotBytes,
            )
        }
        change { it.copy(masterBackups = LocalSetupMasterBackupView(entries, report.intact, outcome, outcomeBackupId, reason)) }
    }

    fun refreshMasterBackups() {
        start(LocalSetupWork.READING_MASTER_BACKUPS, stopLifecyclePhases) {
            val backups = services.masterBackups ?: throw SetupOriginalRequired()
            setupOperation { publishMasterBackups(masterBackupService(backups)) }
        }
    }

    fun createMasterBackup() {
        start(LocalSetupWork.CREATING_MASTER_BACKUP, stopLifecyclePhases) {
            val backups = services.masterBackups ?: throw SetupOriginalRequired()
            val master = requireOperationalTargetMasterLocked()
            if (master.mode.value != LocalMasterLifecycleMode.OPERATIONAL) throw SetupOriginalRequired()
            setupOperation {
                val service = masterBackupService(backups)
                when (val outcome = service.createBackup(MasterBackupTrigger.ON_DEMAND)) {
                    is MasterBackupOutcome.Created -> {
                        PosDiag.info(
                            component = "setup.backup",
                            event = "backup_created",
                            fields = mapOf(
                                "backupId" to outcome.entry.backupId.value,
                                "retentionCompleted" to outcome.retentionCompleted.toString(),
                            ),
                        )
                        publishMasterBackups(
                            service,
                            LocalSetupMasterBackupOutcome.CREATED,
                            outcome.entry.backupId,
                            if (outcome.retentionCompleted) null else "RETENTION_INCOMPLETE",
                        )
                    }
                    MasterBackupOutcome.NotDue -> {
                        PosDiag.info(component = "setup.backup", event = "backup_not_due")
                        publishMasterBackups(service, LocalSetupMasterBackupOutcome.NOT_DUE)
                    }
                    is MasterBackupOutcome.Failed -> {
                        PosDiag.warn(
                            component = "setup.backup",
                            event = "backup_create_failed",
                            fields = mapOf("reason" to outcome.failure.name),
                        )
                        publishMasterBackups(
                            service,
                            LocalSetupMasterBackupOutcome.CREATE_FAILED,
                            reason = outcome.failure.name,
                        )
                    }
                }
            }
        }
    }

    fun verifyMasterBackup(backupId: DomainId) {
        start(LocalSetupWork.VERIFYING_MASTER_BACKUP, stopLifecyclePhases) {
            val backups = services.masterBackups ?: throw SetupOriginalRequired()
            setupOperation {
                val service = masterBackupService(backups)
                when (val result = service.verifyBackup(backupId)) {
                    is MasterBackupVerification.Verified -> {
                        PosDiag.info(
                            component = "setup.backup",
                            event = "backup_verified",
                            fields = mapOf("backupId" to backupId.value),
                        )
                        publishMasterBackups(service, LocalSetupMasterBackupOutcome.VERIFIED, backupId)
                    }
                    is MasterBackupVerification.Refused -> {
                        PosDiag.warn(
                            component = "setup.backup",
                            event = "backup_verify_refused",
                            fields = mapOf("backupId" to backupId.value, "reason" to result.failure.name),
                        )
                        publishMasterBackups(
                            service,
                            LocalSetupMasterBackupOutcome.VERIFY_REFUSED,
                            backupId,
                            result.failure.name,
                        )
                    }
                }
            }
        }
    }

    fun restoreMasterBackup(backupId: DomainId) {
        start(LocalSetupWork.RESTORING_MASTER_BACKUP, resumeLifecyclePhases) {
            val backups = services.masterBackups ?: throw SetupOriginalRequired()
            if (hasActiveNativeLocked()) throw SetupOriginalRequired()
            setupOperation {
                val service = masterBackupService(backups)
                if (launchRecord.read() != LocalMasterLaunchRecord.Read.Stopped) {
                    publishMasterBackups(
                        service,
                        LocalSetupMasterBackupOutcome.RESTORE_REFUSED,
                        backupId,
                        MasterRestoreRefusal.APPROVAL_REQUIRED.name,
                    )
                    return@setupOperation
                }
                val binding = stopBindingIntents?.let { store ->
                    (readLifecycleStore(store) as? LocalMasterLifecycleIntentRead.Retained)?.intent
                }?.takeIf { it.request.action == LocalMasterLifecycleAction.STOP }
                if (binding == null) {
                    publishMasterBackups(
                        service,
                        LocalSetupMasterBackupOutcome.RESTORE_REFUSED,
                        backupId,
                        MasterRestoreRefusal.APPROVAL_REQUIRED.name,
                    )
                    return@setupOperation
                }
                val approval = MasterRestoreApproval(binding.request.requestId, binding.installationId)
                val anchorResolver = MasterRestoreAnchorResolver(
                    service = service,
                    custody = backups.keys,
                    expectedScope = binding.scope,
                    expectedInstallationId = binding.installationId,
                )
                val recordedRestore = MasterRecordedRestoreMigrationCoordinator(
                    service = service,
                    anchorResolver = anchorResolver,
                    targetSchemaVersion = backups.targetSchemaVersion,
                    supportedSourceSchemas = backups.configuration.supportedRestoreSchemas,
                    clock = { Clock.System.now().toEpochMilliseconds() },
                )
                when (val outcome = recordedRestore.restoreAndMigrate(
                    backupId = backupId,
                    approval = approval,
                    target = backups.restoreTarget,
                    migrationRunner = backups.migrationRunner,
                )) {
                    is MasterRecordedRestoreOutcome.HeldAndRecorded -> publishMasterBackups(
                        service,
                        LocalSetupMasterBackupOutcome.RESTORE_HELD,
                        backupId,
                    )
                    is MasterRecordedRestoreOutcome.Refused -> publishMasterBackups(
                        service,
                        LocalSetupMasterBackupOutcome.RESTORE_REFUSED,
                        backupId,
                        outcome.reason.name,
                    )
                    is MasterRecordedRestoreOutcome.Quarantined -> publishMasterBackups(
                        service,
                        LocalSetupMasterBackupOutcome.RESTORE_QUARANTINED,
                        backupId,
                        outcome.reason.name,
                    )
                }
            }
        }
    }

    suspend fun runScheduledMasterBackup(): MasterBackupOutcome? {
        if (withSetupLock(gate) { isRetiringLocked() }) return null
        val backups = services.masterBackups ?: return null
        if (operationalBackupMaster() == null) return null
        val service = masterBackupService(backups)
        val outcome = service.runScheduledIfDue()
        if (outcome !is MasterBackupOutcome.NotDue && !withSetupLock(gate) { isRetiringLocked() || isViewLockedLocked() }) {
            try {
                publishMasterBackups(
                    service,
                    when (outcome) {
                        is MasterBackupOutcome.Created -> LocalSetupMasterBackupOutcome.CREATED
                        else -> LocalSetupMasterBackupOutcome.CREATE_FAILED
                    },
                    (outcome as? MasterBackupOutcome.Created)?.entry?.backupId,
                    (outcome as? MasterBackupOutcome.Failed)?.failure?.name,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                PosDiag.warn("setup.backup", "scheduled_backup_publish_failed", error = failure)
            }
        }
        return outcome
    }

    private fun maintenanceScheduler(): LocalStorageMaintenanceSchedulerV1 = withSetupLock(gate) {
        storageMaintenanceScheduler ?: LocalStorageMaintenanceSchedulerV1(
            operationalMaster = operationalBackupMaster,
            backupServiceProvider = { services.masterBackups?.let(::masterBackupService) },
            compactedArchivesProvider = { services.masterBackups?.compactedArchives },
            clientArchivePruner = services.clientArchivePruner,
        ).also { storageMaintenanceScheduler = it }
    }

    private fun publishStorageMaintenance(report: LocalStorageMaintenanceRunReportV1) {
        val status = report.masterStatus
        val backup = report.backupProof
        val masterOutcome = report.masterCompactionOutcome
        val clientOutcome = report.clientArchiveOutcome
        val outcome = when {
            masterOutcome is LocalMasterCompactionOutcomeV1.Compacted ->
                LocalSetupMaintenanceOutcome.COMPACTED
            masterOutcome is LocalMasterCompactionOutcomeV1.NothingEligible ->
                LocalSetupMaintenanceOutcome.NOTHING_ELIGIBLE
            masterOutcome is LocalMasterCompactionOutcomeV1.Refused ->
                LocalSetupMaintenanceOutcome.REFUSED
            masterOutcome is LocalMasterCompactionOutcomeV1.Busy ->
                LocalSetupMaintenanceOutcome.BUSY
            masterOutcome is LocalMasterCompactionOutcomeV1.Unavailable ->
                LocalSetupMaintenanceOutcome.UNAVAILABLE
            clientOutcome is LocalClientArchivePruneOutcomeV1.Pruned ->
                LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_PRUNED
            clientOutcome is LocalClientArchivePruneOutcomeV1.NothingEligible ->
                LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_NOTHING_ELIGIBLE
            clientOutcome is LocalClientArchivePruneOutcomeV1.Unavailable ->
                LocalSetupMaintenanceOutcome.UNAVAILABLE
            report.skipped == LocalStorageMaintenanceSkipReason.BUSY ->
                LocalSetupMaintenanceOutcome.BUSY
            report.skipped == LocalStorageMaintenanceSkipReason.MASTER_NOT_OPERATIONAL ->
                LocalSetupMaintenanceOutcome.UNAVAILABLE
            else -> LocalSetupMaintenanceOutcome.INSPECTED
        }
        val reason = when {
            masterOutcome is LocalMasterCompactionOutcomeV1.Refused -> masterOutcome.reason
            clientOutcome is LocalClientArchivePruneOutcomeV1.Unavailable -> "CLIENT_ARCHIVE_PRUNER_UNAVAILABLE"
            else -> report.skipped?.name
        }
        val compactedOps = (masterOutcome as? LocalMasterCompactionOutcomeV1.Compacted)?.compactedOperationCount
        val prunedSegs = (clientOutcome as? LocalClientArchivePruneOutcomeV1.Pruned)?.prunedSegmentCount
        val reclaimedBytes = (clientOutcome as? LocalClientArchivePruneOutcomeV1.Pruned)?.reclaimedBytes
        val clientPruneSupported = services.clientArchivePruner != null
        PosDiag.info(
            component = "setup.maintenance",
            event = "storage_maintenance_updated",
            fields = mapOf(
                "outcome" to outcome.name,
                "reason" to (reason ?: "none"),
                "backupCount" to (backup?.backupCount ?: 0).toString(),
                "backupChainIntact" to (backup?.backupChainIntact?.toString() ?: "unknown"),
                "eligibleOps" to (status?.eligibleOperationCount ?: 0L).toString(),
                "compactedOps" to (compactedOps ?: 0L).toString(),
                "prunedSegments" to (prunedSegs ?: 0).toString(),
            ),
        )
        change {
            it.copy(
                storageMaintenance = LocalSetupMaintenanceView(
                    retentionDays = status?.retentionDays ?: maintenanceScheduler().config.retentionDays,
                    minimumCursorLagPositions = status?.minimumCursorLagPositions ?: maintenanceScheduler().config.minimumCursorLagPositions,
                    minimumCursorLagBytes = status?.minimumCursorLagBytes ?: maintenanceScheduler().config.minimumCursorLagBytes,
                    backupChainIntact = backup?.backupChainIntact,
                    backupCount = backup?.backupCount ?: 0,
                    headSequence = status?.headSequence,
                    effectiveProtectedFloor = status?.effectiveProtectedFloor,
                    eligibleOperationCount = status?.eligibleOperationCount ?: 0L,
                    eligibleRawBytes = status?.eligibleRawBytes ?: 0L,
                    hasActiveHolds = status?.hasActiveHolds ?: false,
                    openOperationalRecordCount = (status?.openReservationCount ?: 0) + (status?.openOrderOrCollectionCount ?: 0),
                    lastRunEpochMillis = report.ranAtEpochMillis,
                    lastRunScheduled = report.trigger == LocalStorageMaintenanceTrigger.SCHEDULED_IDLE,
                    outcome = outcome,
                    reason = reason,
                    compactedOperations = compactedOps,
                    prunedClientSegments = prunedSegs,
                    reclaimedClientBytes = reclaimedBytes,
                    clientArchivePruneSupported = clientPruneSupported,
                ),
            )
        }
    }

    fun refreshStorageMaintenance() {
        start(LocalSetupWork.READING_STORAGE_MAINTENANCE, stopLifecyclePhases) {
            setupOperation { publishStorageMaintenance(maintenanceScheduler().inspectStatus()) }
        }
    }

    fun runStorageCompactionNow() {
        start(LocalSetupWork.RUNNING_STORAGE_COMPACTION, stopLifecyclePhases) {
            setupOperation {
                val report = maintenanceScheduler().runMaintenance(
                    trigger = LocalStorageMaintenanceTrigger.ON_DEMAND,
                    runMasterCompaction = true,
                    runClientArchivePrune = false,
                )
                publishStorageMaintenance(report)
            }
        }
    }

    fun pruneClientArchiveNow() {
        start(LocalSetupWork.PRUNING_CLIENT_ARCHIVE, stopLifecyclePhases) {
            setupOperation { publishStorageMaintenance(maintenanceScheduler().pruneClientArchiveOnly()) }
        }
    }

    suspend fun runScheduledStorageMaintenance(): LocalStorageMaintenanceRunReportV1? {
        if (withSetupLock(gate) { isRetiringLocked() }) return null
        if (operationalBackupMaster() == null && services.clientArchivePruner == null) return null
        val report = maintenanceScheduler().runMaintenance(LocalStorageMaintenanceTrigger.SCHEDULED_IDLE)
        if (report.skipped != LocalStorageMaintenanceSkipReason.NOT_DUE && !withSetupLock(gate) { isRetiringLocked() || isViewLockedLocked() }) {
            try {
                publishStorageMaintenance(report)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                PosDiag.warn("setup.maintenance", "scheduled_maintenance_publish_failed", error = failure)
            }
        }
        return report
    }
}
