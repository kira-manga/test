package com.ukkera.pos.app.gateway.setup

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.database.BranchOperationalCompactionPolicyV1
import com.ukkera.pos.database.LocalCompactedArchiveSinkV1
import com.ukkera.pos.database.LocalMasterCompactionOutcomeV1
import com.ukkera.pos.database.LocalMasterCompactionStatusV1
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalMasterStateCapture
import com.ukkera.pos.database.LocalOriginalInstallationSetup
import com.ukkera.pos.database.LocalVerifiedBackupCoverageV1
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.recovery.store.JcaAesGcmMasterBackupKeyCustody
import com.ukkera.pos.recovery.store.MasterBackupOutcome
import com.ukkera.pos.recovery.store.MasterBackupTrigger
import com.ukkera.pos.recovery.store.MasterRoomSchemaMigrationRegistry
import com.ukkera.pos.recovery.store.MasterStateBackupService
import com.ukkera.pos.recovery.store.MasterStateSnapshotSource
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import kotlin.test.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking

/**
 * Unit & production-backup integration tests for [LocalStorageMaintenanceSchedulerV1] (#730 / Decision #6):
 * - Enforces >= 90 days, >= 4,096 positions, >= 4 MiB, >= 1 retained client archive segment.
 * - Refuses Master compaction fail-closed when encrypted backup chain is absent/unverified or stale
 *   (created before newest eligible op or mismatched installationId) or archive custody is absent.
 * - Refuses Master compaction fail-closed when active holds exist.
 * - Defers cleanly when Master is busy (`Busy`) or not yet due (`NOT_DUE` on `SCHEDULED_IDLE`).
 * - Executes backup-gated compaction cleanly when eligible + covering verified encrypted backup proof
 *   and durable archive custody exist, and reports `Unavailable` when `clientArchivePruner` is absent.
 */
class LocalStorageMaintenanceSchedulerV1Test {
    private val root = Files.createTempDirectory("ukkera-maint-scheduler-v1-test").toFile()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @AfterTest
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun configRejectsSubFloorRetentionOrCursorLagSettings() {
        assertFailsWith<IllegalArgumentException> {
            LocalStorageMaintenanceScheduleConfigV1(retentionDays = 89)
        }
        assertFailsWith<IllegalArgumentException> {
            LocalStorageMaintenanceScheduleConfigV1(minimumCursorLagPositions = 4_095L)
        }
        assertFailsWith<IllegalArgumentException> {
            LocalStorageMaintenanceScheduleConfigV1(minimumCursorLagBytes = 4_194_303L)
        }
        assertFailsWith<IllegalArgumentException> {
            LocalStorageMaintenanceScheduleConfigV1(minimumRetainedClientArchiveSegments = 0)
        }
        val valid = LocalStorageMaintenanceScheduleConfigV1()
        assertEquals(90, valid.retentionDays)
        assertEquals(4_096L, valid.minimumCursorLagPositions)
        assertEquals(4_194_304L, valid.minimumCursorLagBytes)
    }

    @Test
    fun refusesMasterCompactionWithoutVerifiedBackupAndOnActiveHoldsAndReportsUnavailablePruner() = runBlocking {
        val installationId = DomainId.random()
        val eligibleStatus = LocalMasterCompactionStatusV1(
            headSequence = 5_000L,
            positionProtectedFloor = 905L,
            byteProtectedFloor = 800L,
            ageProtectedFloor = 500L,
            openRecordProtectedFloor = 5_001L,
            effectiveProtectedFloor = 500L,
            eligibleFirstSequence = 1L,
            eligibleLastSequence = 499L,
            eligibleOperationCount = 499L,
            eligibleRawBytes = 512_000L,
            hasActiveHolds = false,
            installationId = installationId,
            authorityEpoch = 1L,
            eligibleNewestCommittedAtMillis = 1_700_000_000_000L,
        )
        val master = StubMaintenanceMaster(status = eligibleStatus)

        // 1. No backup service -> fail-closed VERIFIED_BACKUP_REQUIRED (compaction never invoked).
        val noBackupScheduler = LocalStorageMaintenanceSchedulerV1(
            operationalMaster = { master },
            backupServiceProvider = { null },
            clientArchivePruner = null,
            clockMillis = { 2_000_000_000_000L },
        )
        val noBackupReport = noBackupScheduler.runMaintenance(LocalStorageMaintenanceTrigger.ON_DEMAND)
        val noBackupRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(noBackupReport.masterCompactionOutcome)
        assertEquals("VERIFIED_BACKUP_REQUIRED", noBackupRefused.reason)
        assertEquals(0, master.executeCalls)

        // 2. Standalone client prune with no pruner -> explicitly Unavailable (never silently Inspected).
        val pruneReport = noBackupScheduler.pruneClientArchiveOnly()
        assertEquals(LocalClientArchivePruneOutcomeV1.Unavailable, pruneReport.clientArchiveOutcome)

        // 3. Active hold present -> fail-closed ACTIVE_HOLD_PRESENT even before compaction.
        master.status = eligibleStatus.copy(hasActiveHolds = true)
        val heldReport = noBackupScheduler.runMaintenance(LocalStorageMaintenanceTrigger.ON_DEMAND)
        val heldRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(heldReport.masterCompactionOutcome)
        assertEquals("ACTIVE_HOLD_PRESENT", heldRefused.reason)
        assertEquals(0, master.executeCalls)
    }

    @Test
    fun enforcesBackupCoverageIdleIntervalAndExecutesWithVerifiedEncryptedBackupProofAndClientPruning() = runBlocking {
        val backups = JcaLocalSetupMasterBackups(
            keys = JcaAesGcmMasterBackupKeyCustody("maint-key-v1") { key },
            archiveDirectory = File(root, "archives"),
            captureDirectory = File(root, "capture"),
            restoreDirectory = File(root, "restore"),
        )
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val installationId = DomainId.random()
        val sampleDb = File(root, "sample-live.db")
        BundledSQLiteDriver().open(sampleDb.absolutePath, SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE).use { conn ->
            conn.prepare("PRAGMA journal_mode=TRUNCATE").use { it.step() }
            conn.prepare("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)").use { it.step() }
            conn.prepare("INSERT OR REPLACE INTO room_master_table(id, identity_hash) VALUES(42, ?)").use { st ->
                st.bindText(1, MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY)
                st.step()
            }
            conn.prepare("PRAGMA user_version = 10").use { it.step() }
        }
        val captureMaster = StubMaintenanceMaster(
            status = null,
            snapshotSourceFile = sampleDb,
            captureScope = scope,
            captureInstallationId = installationId,
        )
        val backupService = MasterStateBackupService(
            configuration = backups.configuration,
            source = MasterStateSnapshotSource { backups.capture(captureMaster) },
            custody = backups.keys,
            vault = backups.vault,
            authority = { _, _, _ -> false },
        )
        val createdBackup = assertIs<MasterBackupOutcome.Created>(backupService.createBackup(MasterBackupTrigger.ON_DEMAND))

        // Eligible operations committed strictly BEFORE the backup timestamp so backup covers them.
        val eligibleStatus = LocalMasterCompactionStatusV1(
            headSequence = 6_000L,
            positionProtectedFloor = 1_905L,
            byteProtectedFloor = 1_500L,
            ageProtectedFloor = 1_000L,
            openRecordProtectedFloor = 6_001L,
            effectiveProtectedFloor = 1_000L,
            eligibleFirstSequence = 1L,
            eligibleLastSequence = 999L,
            eligibleOperationCount = 999L,
            eligibleRawBytes = 1_024_000L,
            installationId = installationId,
            authorityEpoch = 1L,
            eligibleNewestCommittedAtMillis = createdBackup.entry.createdAtEpochMillis - 60_000L,
        )
        var verifiedProofObserved = false
        val master = StubMaintenanceMaster(
            status = eligibleStatus,
            onExecute = { coverage, verifier, sink ->
                val cov = assertNotNull(coverage)
                assertNotNull(sink)
                assertEquals(createdBackup.entry.backupId, cov.proof.evidenceId)
                assertEquals(installationId, cov.installationId)
                val authority = com.ukkera.pos.recovery.AuthorityIdentity(DomainId.random(), DomainId.random(), Revision(1))
                val checkpoint = com.ukkera.pos.recovery.RecoveryCheckpoint(
                    checkpointId = DomainId.random(),
                    position = com.ukkera.pos.recovery.JournalPosition(scope.branchId, authority, com.ukkera.pos.types.JournalSequence(999L)),
                    manifestSha256 = cov.proof.contentSha256,
                )
                val range = com.ukkera.pos.recovery.AvailableHistoryRange(
                    range = com.ukkera.pos.recovery.SequenceRange(com.ukkera.pos.types.JournalSequence(1L), com.ukkera.pos.types.JournalSequence(999L)),
                    source = com.ukkera.pos.recovery.AvailableHistorySource.VERIFIED_PROTECTED_ARCHIVE,
                    evidence = cov.proof,
                )
                val checkResult = verifier.verify(
                    com.ukkera.pos.recovery.HistoryRangeAssertion(checkpoint = checkpoint, available = range),
                )
                assertEquals(EvidenceVerification.VERIFIED, checkResult)
                verifiedProofObserved = true
                LocalMasterCompactionOutcomeV1.Compacted(
                    status = eligibleStatus,
                    archivedFirstSequence = 1L,
                    archivedLastSequence = 999L,
                    compactedOperationCount = 999L,
                    rawPayloadBytes = 1_024_000,
                    compressedArchiveSha256 = sha256("archived-1-999".encodeToByteArray()).value,
                )
            },
        )

        var observedCutoff: UtcInstant? = null
        var observedMinRetained = -1
        val pruner = LocalClientArchivePruner { cutoff, minRetained ->
            observedCutoff = cutoff
            observedMinRetained = minRetained
            LocalClientArchivePruneOutcomeV1.Pruned(
                prunedSegmentCount = 2L,
                prunedOperationCount = 512L,
                reclaimedBytes = 240_000L,
            )
        }

        var nowMillis = 2_000_000_000_000L
        val scheduler = LocalStorageMaintenanceSchedulerV1(
            config = LocalStorageMaintenanceScheduleConfigV1(minimumRunIntervalMillis = 60_000L),
            operationalMaster = { master },
            backupServiceProvider = { backupService },
            compactedArchivesProvider = { backups.compactedArchives },
            clientArchivePruner = pruner,
            clockMillis = { nowMillis },
        )

        // 0. Stale backup (newest eligible op is AFTER backup creation) -> refused BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE.
        master.status = eligibleStatus.copy(eligibleNewestCommittedAtMillis = createdBackup.entry.createdAtEpochMillis + 60_000L)
        val staleReport = scheduler.runMaintenance(LocalStorageMaintenanceTrigger.ON_DEMAND)
        val staleRefused = assertIs<LocalMasterCompactionOutcomeV1.Refused>(staleReport.masterCompactionOutcome)
        assertEquals("BACKUP_DOES_NOT_COVER_ELIGIBLE_RANGE", staleRefused.reason)
        assertEquals(0, master.executeCalls)

        // 1. Busy Master (inspect returns null) -> returns Busy and does NOT consume the idle interval.
        master.status = null
        val busyReport = scheduler.runMaintenance(LocalStorageMaintenanceTrigger.SCHEDULED_IDLE)
        assertEquals(LocalMasterCompactionOutcomeV1.Busy, busyReport.masterCompactionOutcome)
        assertEquals(0, master.executeCalls)

        // 2. Idle eligible Master with covering verified backup -> executes compaction + prunes >90d client archive.
        master.status = eligibleStatus
        val firstRun = scheduler.runMaintenance(LocalStorageMaintenanceTrigger.SCHEDULED_IDLE)
        assertTrue(verifiedProofObserved)
        assertEquals(1, master.executeCalls)
        assertTrue(firstRun.backupProof?.readyForCompaction == true)
        val compacted = assertIs<LocalMasterCompactionOutcomeV1.Compacted>(firstRun.masterCompactionOutcome)
        assertEquals(999L, compacted.compactedOperationCount)
        val pruned = assertIs<LocalClientArchivePruneOutcomeV1.Pruned>(firstRun.clientArchiveOutcome)
        assertEquals(2L, pruned.prunedSegmentCount)
        assertEquals(1, observedMinRetained)
        assertEquals(
            nowMillis - 90L * LocalStorageMaintenanceScheduleConfigV1.MILLIS_PER_DAY,
            assertNotNull(observedCutoff).value.toEpochMilliseconds(),
        )

        // 3. Immediate second SCHEDULED_IDLE tick within interval -> skipped NOT_DUE.
        nowMillis += 10_000L
        val notDue = scheduler.runMaintenance(LocalStorageMaintenanceTrigger.SCHEDULED_IDLE)
        assertEquals(LocalStorageMaintenanceSkipReason.NOT_DUE, notDue.skipped)
        assertEquals(1, master.executeCalls)

        // 4. ON_DEMAND bypasses the scheduled interval while still enforcing Decision #6 gates.
        master.status = eligibleStatus.copy(eligibleFirstSequence = null, eligibleLastSequence = null, eligibleOperationCount = 0L)
        val onDemand = scheduler.runMaintenance(LocalStorageMaintenanceTrigger.ON_DEMAND)
        assertIs<LocalMasterCompactionOutcomeV1.NothingEligible>(onDemand.masterCompactionOutcome)
        assertEquals(1, master.executeCalls)
    }

    @Test
    fun fileCompactedArchiveCustodyPersistsVerifiesAndAdvancesWatermark() = runBlocking {
        val dir = File(root, "compacted-segments-test")
        val custody = JcaFileCompactedArchiveCustody(dir)
        val instId = DomainId.random()
        assertNull(custody.highestArchivedSequence(instId, 1L))

        val rawJson = "[{\"seq\":1},{\"seq\":2}]".encodeToByteArray()
        val compressed = com.ukkera.pos.database.DeterministicBlockCodecV1.compress(rawJson)
        val hex = compressed.joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0') }
        val authority = com.ukkera.pos.recovery.AuthorityIdentity(DomainId.random(), DomainId.random(), Revision(1))
        val segment = com.ukkera.pos.database.CompactedArchiveSegmentV1(
            scope = "org/co/br",
            authority = authority,
            firstSequence = 1L,
            lastSequence = 100L,
            firstPreviousJournalHash = "0".repeat(64),
            lastJournalHash = sha256("tail".encodeToByteArray()).value,
            rawPayloadBytes = rawJson.size,
            compressedPayloadHex = hex,
            rawPayloadSha256 = sha256(rawJson).value,
            compressedPayloadSha256 = sha256(compressed).value,
            tombstones = emptyList(),
            fragmentRowCount = 0,
        )
        assertTrue(custody.persist(instId, segment))
        assertEquals(100L, custody.highestArchivedSequence(instId, 1L))
        assertNull(custody.highestArchivedSequence(instId, 2L))
    }

    private class StubMaintenanceMaster(
        var status: LocalMasterCompactionStatusV1?,
        private val snapshotSourceFile: File? = null,
        private val captureScope: BranchScope? = null,
        private val captureInstallationId: DomainId? = null,
        private val onExecute: (LocalVerifiedBackupCoverageV1?, RecoveryEvidenceVerifier, LocalCompactedArchiveSinkV1?) -> LocalMasterCompactionOutcomeV1 = { _, _, _ ->
            LocalMasterCompactionOutcomeV1.Unavailable
        },
    ) : LocalSetupMaster {
        var executeCalls: Int = 0
        override val mode: StateFlow<LocalMasterLifecycleMode> = MutableStateFlow(LocalMasterLifecycleMode.OPERATIONAL)
        override suspend fun permitsFirstClientEnrollment(): Boolean = false
        override suspend fun prepareOriginalDefinition(account: LocalAccountProvisioning, authorityEpoch: Revision): LocalBranchInstallationSnapshotV2 =
            error("unused")
        override suspend fun installOriginal(definition: LocalBranchInstallationDefinitionV2, headLogin: String,
            headSecret: CharArray, employeePassword: CharArray): LocalMasterInstallationOutcome = error("unused")
        override suspend fun resumeOriginalAcknowledgement(): LocalMasterInstallationOutcome = error("unused")
        override suspend fun readOriginalSetup(): LocalOriginalInstallationSetup = error("unused")
        override suspend fun captureFullStateSnapshot(destinationPath: String): LocalMasterStateCapture? {
            val src = snapshotSourceFile ?: return null
            val dest = File(destinationPath)
            dest.parentFile?.mkdirs()
            src.copyTo(dest)
            return LocalMasterStateCapture(
                scope = checkNotNull(captureScope),
                installationId = checkNotNull(captureInstallationId),
                schemaVersion = 10,
                roomIdentityHash = MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY,
                historyGeneration = 1L,
                historyRecordDigest = sha256("hist-maint-1".encodeToByteArray()),
            )
        }
        override suspend fun inspectCompactionStatus(
            now: UtcInstant,
            alreadyArchivedThroughSequence: Long?,
            policy: BranchOperationalCompactionPolicyV1,
        ): LocalMasterCompactionStatusV1? = status
        override suspend fun executeBackupGatedCompaction(
            now: UtcInstant,
            backupCoverage: LocalVerifiedBackupCoverageV1?,
            verifier: RecoveryEvidenceVerifier,
            archiveSegmentSink: LocalCompactedArchiveSinkV1?,
            alreadyArchivedThroughSequence: Long?,
            policy: BranchOperationalCompactionPolicyV1,
        ): LocalMasterCompactionOutcomeV1 {
            executeCalls++
            return onExecute(backupCoverage, verifier, archiveSegmentSink)
        }
        override fun denyNewWork() = Unit
        override suspend fun quiesceAndClose(): Boolean = true
    }
}
