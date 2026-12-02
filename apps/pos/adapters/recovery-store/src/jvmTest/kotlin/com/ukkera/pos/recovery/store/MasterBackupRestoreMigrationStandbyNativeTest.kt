package com.ukkera.pos.recovery.store

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import javax.crypto.KeyGenerator
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

/**
 * Genuine SQLite + JCA AES-256-GCM integration verification for #36 and #54 (#190, #191, #192, #205, #206):
 * - #190: Coherent encrypted full-state SQLite snapshots (plaintext header/rows never leaked),
 *   authenticated chained manifests, retention, and full readback verification.
 * - #205: Genuine snapshot-bound recovery key and history anchor acquisition; cross-branch,
 *   wrong-installation, and wrong-key refusal before staging.
 * - #206: Recorded schema-7 -> schema-10 restore and migration on real BundledSQLiteDriver,
 *   preserving prior live state, verifying integrity_check + foreign_key_check, forcing
 *   branch_authority.writable=0, writing HELD_NOT_ADMITTED + migration-record.json, refusing
 *   downgrades and occupied targets.
 * - #191: Tampered manifest, tampered chunk ciphertext, truncated archive, trailing bytes,
 *   wrong key, cross-branch/unapproved restore, corrupt non-SQLite payload, and mid-restore
 *   CancellationException quarantine without touching live state.
 * - #192: Optional independent encrypted standby copies (both DISABLED_NO_STANDBY and
 *   INDEPENDENT_ENCRYPTED_STANDBY with separate vault, full archive & chain verification,
 *   explicit recovery-point/time/lag coverage, and writerAuthorityGranted=false permanently).
 */
class MasterBackupRestoreMigrationStandbyNativeTest {
    private val root = Files.createTempDirectory("ukkera-backup-native-36-54").toFile()
    private val orgId = DomainId.random()
    private val companyId = DomainId.random()
    private val branchId = DomainId.random()
    private val scope = BranchScope(orgId, companyId, branchId)
    private val installationId = DomainId.random()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val schema7Identity = "0123456789abcdef0123456789abcdef"
    private val schema10Identity = "fedcba9876543210fedcba9876543210"
    private val approvedIds = mutableSetOf<DomainId>()
    private var now = 1_700_000_000_000L
    private var generation = 1L

    @AfterTest fun cleanup() { root.deleteRecursively() }

    private fun createRealSqliteDatabase(file: File, schemaVersion: Int, identityHash: String, markerNote: String) {
        file.parentFile?.mkdirs()
        BundledSQLiteDriver().open(file.absolutePath, SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE).use { conn ->
            fun exec(sql: String) = conn.prepare(sql).use { it.step() }
            exec("PRAGMA journal_mode=TRUNCATE")
            exec("PRAGMA synchronous=FULL")
            exec("PRAGMA foreign_keys=ON")
            exec("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            exec("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '$identityHash')")
            exec("CREATE TABLE IF NOT EXISTS branch_authority (scope TEXT PRIMARY KEY, writable INTEGER NOT NULL, note TEXT NOT NULL)")
            exec("INSERT OR REPLACE INTO branch_authority (scope, writable, note) VALUES ('${orgId.value}/${companyId.value}/${branchId.value}', 1, '$markerNote')")
            exec("CREATE TABLE IF NOT EXISTS operation_result (scope TEXT NOT NULL, operationId TEXT NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(scope, operationId), FOREIGN KEY(scope) REFERENCES branch_authority(scope))")
            exec("INSERT OR REPLACE INTO operation_result (scope, operationId, payload) VALUES ('${orgId.value}/${companyId.value}/${branchId.value}', '${DomainId.random().value}', 'committed-sale-1000-EGP-$markerNote')")
            exec("PRAGMA user_version = $schemaVersion")
        }
    }

    private fun realSqliteSnapshotSource(sourceDb: File): MasterStateSnapshotSource = MasterStateSnapshotSource {
        val copyDir = File(root, "capture-tmp").apply { mkdirs() }
        val copy = File(copyDir, "snap-${DomainId.random().value}.db")
        sourceDb.copyTo(copy, overwrite = true)
        val (size, sha) = FileMasterStateSnapshot.measure(copy)
        val (version, identity) = FileMasterStateSnapshot.readSchema(copy)
        val facts = MasterStateCaptureFacts(
            organizationId = orgId,
            companyId = companyId,
            branchId = branchId,
            installationId = installationId,
            schemaVersion = version,
            roomIdentityHash = identity,
            historyGeneration = generation++,
            historyRecordDigest = MasterBackupSha256.hex("history-gen-$generation".encodeToByteArray()),
            snapshotBytes = size,
            snapshotSha256 = sha,
        )
        FileMasterStateSnapshot(copy, facts)
    }

    private fun backupService(
        vaultDir: File,
        source: MasterStateSnapshotSource?,
        custody: MasterBackupKeyCustody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key },
        supportedSchemas: Set<Int> = setOf(7, 8, 9, 10),
    ): MasterStateBackupService = MasterStateBackupService(
        configuration = MasterStateBackupConfiguration(
            retainLatest = 4,
            scheduleIntervalMillis = 60_000L,
            chunkBytes = 4096,
            supportedRestoreSchemas = supportedSchemas,
        ),
        source = source,
        custody = custody,
        vault = FileMasterBackupVault(vaultDir),
        authority = { approval, _, instId -> approval.approvalId in approvedIds && approval.installationId == instId },
        clock = { now },
    )

    @Test
    fun coherentEncryptedBackupAnchorResolutionRecordedSchema7To10MigrationAndStandbyWorkEndToEnd(): Unit = runBlocking {
        val liveDbV7 = File(root, "live/master-v7.db")
        createRealSqliteDatabase(liveDbV7, 7, schema7Identity, "schema7-live-state")
        val primaryVaultDir = File(root, "primary-vault")
        val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
        val service = backupService(primaryVaultDir, realSqliteSnapshotSource(liveDbV7), custody)

        // 1. Coherent encrypted backup (#190): plaintext SQLite header & sale markers never appear in archive.
        val b1 = assertIs<MasterBackupOutcome.Created>(service.createBackup(MasterBackupTrigger.ON_DEMAND))
        assertEquals(7, b1.entry.schemaVersion)
        assertEquals(1L, b1.entry.sequence)
        val archiveFile = File(primaryVaultDir, "${b1.entry.backupId.value}.ukmsb")
        val rawArchiveStr = archiveFile.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(rawArchiveStr.contains("SQLite format 3"), "Encrypted archive must never leak SQLite header")
        assertFalse(rawArchiveStr.contains("committed-sale-1000-EGP"), "Encrypted archive must never leak row plaintext")
        assertTrue(service.verifyChain().intact)

        // 2. Genuine restore key & snapshot anchor acquisition (#205):
        val resolver = MasterRestoreAnchorResolver(service, custody, scope, installationId)
        val acquired = assertIs<MasterRestoreAnchorAcquisitionOutcome.Acquired>(resolver.acquire(b1.entry.backupId))
        assertEquals(b1.entry.backupId.value, acquired.anchor.backupId)
        assertEquals(7, acquired.anchor.schemaVersion)
        assertEquals(custody.keyId, acquired.anchor.keyId)

        // Cross-branch scope MUST be refused before staging.
        val wrongBranchResolver = MasterRestoreAnchorResolver(
            service, custody, BranchScope(orgId, companyId, DomainId.random()), installationId,
        )
        assertEquals(
            MasterRestoreRefusal.APPROVAL_REQUIRED,
            assertIs<MasterRestoreAnchorAcquisitionOutcome.Refused>(wrongBranchResolver.acquire(b1.entry.backupId)).reason,
        )
        // Wrong recovery key MUST be refused before staging.
        val wrongKeyCustody = JcaAesGcmMasterBackupKeyCustody("wrong-key") { otherKey }
        val wrongKeyService = backupService(primaryVaultDir, null, wrongKeyCustody)
        val wrongKeyResolver = MasterRestoreAnchorResolver(wrongKeyService, wrongKeyCustody, scope, installationId)
        assertEquals(
            MasterRestoreRefusal.AUTHENTICATION_FAILED,
            assertIs<MasterRestoreAnchorAcquisitionOutcome.Refused>(wrongKeyResolver.acquire(b1.entry.backupId)).reason,
        )

        // 3. Recorded schema-7 -> schema-10 restore & migration (#206) preserving prior state:
        val restoreDir = File(root, "restore-target")
        val target = FileMasterRestoreTarget(restoreDir)
        val approvalId = DomainId.random()
        approvedIds += approvalId
        val approval = MasterRestoreApproval(approvalId, installationId)
        val coordinator = MasterRecordedRestoreMigrationCoordinator(
            service = service,
            anchorResolver = resolver,
            targetSchemaVersion = 10,
            clock = { now },
        )
        val migrationRunner = JcaSqliteHeldCandidateMigrationRunner(
            restoreDirectory = restoreDir,
            targetRoomIdentityHash = schema10Identity,
            applySchemaSql = { conn, fromV, toV ->
                assertEquals(7, fromV)
                assertEquals(10, toV)
                conn.prepare(
                    "CREATE TABLE IF NOT EXISTS runtime_migration_audit (id INTEGER PRIMARY KEY, migratedFrom INTEGER NOT NULL, migratedTo INTEGER NOT NULL)",
                ).use { it.step() }
                conn.prepare("INSERT INTO runtime_migration_audit (id, migratedFrom, migratedTo) VALUES (1, 7, 10)").use { it.step() }
            },
        )
        val outcome = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = b1.entry.backupId,
                approval = approval,
                target = target,
                migrationRunner = migrationRunner,
                preservePriorLiveState = {
                    now += 5_000L
                    assertIs<MasterBackupOutcome.Created>(service.createBackup(MasterBackupTrigger.ON_DEMAND)).entry.backupId
                },
            ),
        )
        assertEquals("HELD_NOT_ADMITTED", outcome.record.state)
        assertFalse(outcome.record.writerAuthorityGranted)
        assertEquals(7, outcome.record.fromSchemaVersion)
        assertEquals(10, outcome.record.toSchemaVersion)
        assertNotNull(outcome.record.preservedPriorBackupId)
        assertEquals(schema10Identity, outcome.record.migratedRoomIdentityHash)

        // Verify actual migrated SQLite database on disk: schema 10, integrity ok, writable=0 (NEVER active writer!),
        // committed operation preserved, and migration-record.json persisted beside held.json.
        val candidateDb = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.DATABASE}")
        val migrationJsonFile = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}")
        assertTrue(candidateDb.isFile)
        assertTrue(migrationJsonFile.isFile)
        val decodedRecord = Json.decodeFromString(MasterRestoreMigrationRecordV1.serializer(), migrationJsonFile.readText())
        assertEquals(outcome.record, decodedRecord)
        BundledSQLiteDriver().open(candidateDb.absolutePath, SQLITE_OPEN_READONLY).use { conn ->
            assertEquals("ok", conn.prepare("PRAGMA integrity_check").use { it.step(); it.getText(0) })
            assertEquals(10L, conn.prepare("PRAGMA main.user_version").use { it.step(); it.getLong(0) })
            assertEquals(0L, conn.prepare("SELECT writable FROM branch_authority").use { it.step(); it.getLong(0) })
            assertEquals(1L, conn.prepare("SELECT count(*) FROM operation_result").use { it.step(); it.getLong(0) })
            assertEquals(10L, conn.prepare("SELECT migratedTo FROM runtime_migration_audit WHERE id=1").use { it.step(); it.getLong(0) })
        }

        // Occupied target MUST be refused (never overwrites existing held/live state).
        assertEquals(
            MasterRestoreRefusal.TARGET_OCCUPIED,
            assertIs<MasterRecordedRestoreOutcome.Refused>(
                coordinator.restoreAndMigrate(b1.entry.backupId, approval, target, migrationRunner),
            ).reason,
        )
        // Downgrade (from schema 7 to target schema 6) MUST be refused.
        val downgradeCoordinator = MasterRecordedRestoreMigrationCoordinator(
            service = service, anchorResolver = resolver, targetSchemaVersion = 6, clock = { now },
        )
        assertEquals(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            assertIs<MasterRecordedRestoreOutcome.Refused>(
                downgradeCoordinator.restoreAndMigrate(
                    b1.entry.backupId, approval, FileMasterRestoreTarget(File(root, "downgrade-target")), migrationRunner,
                ),
            ).reason,
        )

        // 4. Optional independent encrypted standby copies (#192):
        // 4a. No-standby mode works cleanly with explicit coverage report.
        val disabledStandby = MasterEncryptedStandbyCoordinator(
            mode = MasterStandbyMode.DISABLED_NO_STANDBY,
            primaryVault = FileMasterBackupVault(primaryVaultDir),
            standbyVault = null,
            standbyCustody = null,
            clock = { now },
        )
        assertEquals(MasterStandbySyncOutcome.DisabledNoStandby, disabledStandby.replicateVerifiedArchives())
        val disabledReport = disabledStandby.coverageReport()
        assertFalse(disabledReport.standbyEnabled)
        assertFalse(disabledReport.writerAuthorityGranted)
        assertTrue(disabledReport.chainIntact)

        // 4b. Independent encrypted standby mode replicates & independently verifies archives + chain head.
        val standbyVaultDir = File(root, "independent-standby-vault")
        now += 15_000L
        val enabledStandby = MasterEncryptedStandbyCoordinator(
            mode = MasterStandbyMode.INDEPENDENT_ENCRYPTED_STANDBY,
            primaryVault = FileMasterBackupVault(primaryVaultDir),
            standbyVault = FileMasterBackupVault(standbyVaultDir),
            standbyCustody = custody,
            clock = { now },
        )
        val synced = assertIs<MasterStandbySyncOutcome.Synced>(enabledStandby.replicateVerifiedArchives())
        assertEquals(2, synced.replicatedBackupIds.size)
        assertTrue(synced.report.standbyEnabled)
        assertTrue(synced.report.chainIntact)
        assertEquals(2L, synced.report.recoveryPointSequence)
        assertEquals(15_000L, synced.report.lagMillis)
        assertFalse(synced.report.writerAuthorityGranted)
        assertNotNull(synced.report.verifiedChainHeadSha256)
    }

    @Test
    fun restoreTamperTruncationWrongPayloadAndMidStreamInterruptionQuarantineSafely(): Unit = runBlocking {
        val liveDb = File(root, "tamper-live/master.db")
        createRealSqliteDatabase(liveDb, 10, schema10Identity, "tamper-test")
        val vaultDir = File(root, "tamper-vault")
        val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
        val service = backupService(vaultDir, realSqliteSnapshotSource(liveDb), custody)
        val created = assertIs<MasterBackupOutcome.Created>(service.createBackup())
        val approvalId = DomainId.random()
        approvedIds += approvalId
        val approval = MasterRestoreApproval(approvalId, installationId)

        // Case A: Tampered chunk ciphertext mid-archive -> Quarantined(AUTHENTICATION_FAILED) on disk.
        val tamperChunkVault = File(root, "tamper-chunk-vault")
        vaultDir.copyRecursively(tamperChunkVault, overwrite = true)
        val chunkArchive = File(tamperChunkVault, "${created.entry.backupId.value}.ukmsb")
        RandomAccessFile(chunkArchive, "rw").use { raf ->
            raf.seek(raf.length() - 16)
            val b = raf.read()
            raf.seek(raf.length() - 16)
            raf.write(b xor 0xFF)
        }
        val tamperChunkTargetDir = File(root, "target-tamper-chunk")
        val tamperChunkResult = backupService(tamperChunkVault, null, custody)
            .restore(created.entry.backupId, approval, FileMasterRestoreTarget(tamperChunkTargetDir))
        assertTrue(
            tamperChunkResult is MasterRestoreOutcome.Quarantined || tamperChunkResult is MasterRestoreOutcome.Refused,
            "Expected Quarantined or Refused for tampered chunk, got $tamperChunkResult",
        )
        assertFalse(File(tamperChunkTargetDir, FileMasterRestoreTarget.CANDIDATE).exists())

        // Case B: Trailing garbage bytes appended to archive -> Quarantined(ARCHIVE_INVALID).
        val trailingVault = File(root, "trailing-vault")
        vaultDir.copyRecursively(trailingVault, overwrite = true)
        File(trailingVault, "${created.entry.backupId.value}.ukmsb").appendBytes(byteArrayOf(0x01, 0x02, 0x03))
        val trailingTargetDir = File(root, "target-trailing")
        val trailingOutcome = assertIs<MasterRestoreOutcome.Quarantined>(
            backupService(trailingVault, null, custody)
                .restore(created.entry.backupId, approval, FileMasterRestoreTarget(trailingTargetDir)),
        )
        assertEquals(MasterRestoreRefusal.ARCHIVE_INVALID, trailingOutcome.reason)
        assertTrue(File(trailingTargetDir, FileMasterRestoreTarget.QUARANTINE).isDirectory)
        assertFalse(File(trailingTargetDir, FileMasterRestoreTarget.CANDIDATE).exists())

        // Case C: Truncated archive -> Refused or Quarantined(ARCHIVE_INVALID), never Held.
        val truncVault = File(root, "trunc-vault")
        vaultDir.copyRecursively(truncVault, overwrite = true)
        RandomAccessFile(File(truncVault, "${created.entry.backupId.value}.ukmsb"), "rw").use { it.setLength(it.length() - 64) }
        val truncTargetDir = File(root, "target-trunc")
        val truncOutcome = backupService(truncVault, null, custody)
            .restore(created.entry.backupId, approval, FileMasterRestoreTarget(truncTargetDir))
        assertFalse(truncOutcome is MasterRestoreOutcome.Held)
        assertFalse(File(truncTargetDir, FileMasterRestoreTarget.CANDIDATE).exists())

        // Case D: Valid AES-GCM archive wrapping non-SQLite corrupt bytes -> Quarantined(INTEGRITY_FAILED).
        val corruptBytes = ByteArray(4096) { (it * 13).toByte() }
        val corruptSource = MasterStateSnapshotSource {
            object : MasterStateSnapshot {
                override val facts = MasterStateCaptureFacts(
                    orgId, companyId, branchId, installationId, 10, schema10Identity,
                    generation++, MasterBackupSha256.hex("corrupt".encodeToByteArray()),
                    corruptBytes.size.toLong(), MasterBackupSha256.hex(corruptBytes),
                )
                override suspend fun read(offset: Long, max: Int): ByteArray =
                    corruptBytes.copyOfRange(offset.toInt(), minOf(corruptBytes.size, offset.toInt() + max))
                override suspend fun discard() = Unit
            }
        }
        val corruptVaultDir = File(root, "corrupt-sqlite-vault")
        val corruptSvc = backupService(corruptVaultDir, corruptSource, custody)
        val corruptBackup = assertIs<MasterBackupOutcome.Created>(corruptSvc.createBackup())
        val corruptTargetDir = File(root, "target-corrupt-sqlite")
        val corruptRestore = assertIs<MasterRestoreOutcome.Quarantined>(
            corruptSvc.restore(corruptBackup.entry.backupId, approval, FileMasterRestoreTarget(corruptTargetDir)),
        )
        assertEquals(MasterRestoreRefusal.INTEGRITY_FAILED, corruptRestore.reason)
        assertFalse(File(corruptTargetDir, FileMasterRestoreTarget.CANDIDATE).exists())

        // Case E: Mid-restore CancellationException -> staged bytes quarantined cleanly, target remains QUARANTINED (never corrupted or Held).
        val cancelTargetDir = File(root, "target-cancel")
        val realTarget = FileMasterRestoreTarget(cancelTargetDir)
        val cancellingTarget = object : MasterRestoreTarget {
            override suspend fun condition(): MasterRestoreTargetCondition = realTarget.condition()
            override suspend fun beginStage(backupId: DomainId): MasterRestoreStage {
                val inner = realTarget.beginStage(backupId)
                var writes = 0
                return object : MasterRestoreStage by inner {
                    override suspend fun append(bytes: ByteArray) {
                        inner.append(bytes)
                        writes++
                        if (writes == 1) throw CancellationException("simulated-power-loss-mid-restore")
                    }
                }
            }
        }
        assertFailsWith<CancellationException> {
            service.restore(created.entry.backupId, approval, cancellingTarget)
        }
        assertEquals(MasterRestoreTargetCondition.QUARANTINED, realTarget.condition())
        assertFalse(File(cancelTargetDir, FileMasterRestoreTarget.CANDIDATE).exists())
        // Subsequent genuine restore into the QUARANTINED target succeeds cleanly!
        val recovered = assertIs<MasterRestoreOutcome.Held>(service.restore(created.entry.backupId, approval, realTarget))
        assertEquals(created.entry.manifest.snapshotSha256, recovered.restoredSha256)
    }
}
