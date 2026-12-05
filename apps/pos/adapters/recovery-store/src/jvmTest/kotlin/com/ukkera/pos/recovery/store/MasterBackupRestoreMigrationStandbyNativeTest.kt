package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryOwnedSqlV2
import com.ukkera.pos.security.NativeHistoryTableV2
import com.ukkera.pos.types.DomainId
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Genuine SQLite + JCA AES-256-GCM integration verification for #36, #54, #190, #191, #192, #205, #206, and #428:
 * - #190: Coherent encrypted full-state SQLite snapshots, authenticated chained manifests, retention, readback.
 * - #205: Genuine snapshot-bound recovery key & history anchor acquisition; cross-branch/wrong-key refusal.
 * - #54/#206: Real generated Room 7 (29 entities) -> Room 10 (31 entities) and Room 10 -> Room 10 recorded
 *   migrations using exported Room schema JSONs, exact identity hashes, owned history guards, preserved rows,
 *   fresh reopen validation, and refusal of absent/forged migrations.
 * - #191: Tamper, truncation, corrupt payload, coroutine cancellation, AND process-exit `.stage-*` interruption
 *   with reopen identification, preserved evidence, explicit quarantine, safe approved retry, and occupied protection.
 * - #428: Real platform POSIX directory sync succeeds, and directory-sync failure prevents claiming publication
 *   success across archive publish, chain-head replacement, HELD install, and migration-record publication.
 * - #192: Optional independent encrypted standby mode (DISABLED_NO_STANDBY and INDEPENDENT_ENCRYPTED_STANDBY).
 */
class MasterBackupRestoreMigrationStandbyNativeTest {
    private val root = Files.createTempDirectory("ukkera-backup-native-36-54").toFile()
    private val orgId = DomainId.random()
    private val companyId = DomainId.random()
    private val branchId = DomainId.random()
    private val scope = BranchScope(orgId, companyId, branchId)
    private val scopeKey = "${orgId.value}/${companyId.value}/${branchId.value}"
    private val installationId = DomainId.random()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val approvedIds = mutableSetOf<DomainId>()
    private var now = 1_700_000_000_000L
    private var generation = 1L

    @AfterTest fun cleanup() { root.deleteRecursively() }

    private fun schemaExportFile(version: Int): File {
        val candidates = listOf(
            File("../../core/database/schemas/com.ukkera.pos.database.MasterRoomDatabase/$version.json"),
            File("apps/pos/core/database/schemas/com.ukkera.pos.database.MasterRoomDatabase/$version.json"),
        )
        return candidates.map { it.canonicalFile }.firstOrNull { it.isFile }
            ?: error("Unable to locate generated MasterRoomDatabase schema export $version.json from ${File(".").canonicalPath}")
    }

    /**
     * Builds a real SQLite database from the checked-in generated Room export (`7.json` or `10.json`),
     * seeds genuine committed rows in `branch_authority` and `operation_result`, and installs the
     * version-appropriate `NativeHistoryOwnedSqlV2.persistentGuards` triggers.
     */
    private fun createGeneratedRoomDatabase(
        file: File,
        schemaVersion: Int,
        committedOperationId: DomainId,
        markerNote: String,
        installOwnedGuards: Boolean = true,
    ) {
        val schemaJson = Json.parseToJsonElement(schemaExportFile(schemaVersion).readText()).jsonObject
        val databaseObj = schemaJson.getValue("database").jsonObject
        val entities = databaseObj.getValue("entities").jsonArray
        val setupQueries = databaseObj.getValue("setupQueries").jsonArray

        file.parentFile?.mkdirs()
        BundledSQLiteDriver().open(file.absolutePath, SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE).use { conn ->
            fun exec(sql: String) = conn.prepare(sql).use { it.step() }
            exec("PRAGMA journal_mode=TRUNCATE")
            exec("PRAGMA synchronous=FULL")
            exec("PRAGMA foreign_keys=ON")
            val createdTables = mutableSetOf<String>()
            for (entityEl in entities) {
                val entity = entityEl.jsonObject
                val tableName = entity.getValue("tableName").jsonPrimitive.content
                createdTables += tableName
                val createSql = entity.getValue("createSql").jsonPrimitive.content
                    .replace("\${TABLE_NAME}", tableName)
                exec(createSql)
                entity["indices"]?.jsonArray?.forEach { idxEl ->
                    val idxSql = idxEl.jsonObject.getValue("createSql").jsonPrimitive.content
                        .replace("\${TABLE_NAME}", tableName)
                    exec(idxSql)
                }
            }
            for (q in setupQueries) {
                exec(q.jsonPrimitive.content)
            }
            val assignmentId = DomainId.random().value
            val deviceId = DomainId.random().value
            val actorId = DomainId.random().value
            val authId = DomainId.random().value
            val zeroSha = MasterBackupSha256.hex("journal-$markerNote".encodeToByteArray())
            val opDigest = MasterBackupSha256.hex("op-$markerNote".encodeToByteArray())
            val payloadBytes = "committed-sale-1000-EGP-$markerNote".encodeToByteArray()
            val resultSha = MasterBackupSha256.hex(payloadBytes)

            conn.prepare(
                "INSERT INTO branch_authority(scope, assignmentId, deviceId, epoch, revision, sequence, journalHash, writable, recoveryJson) " +
                    "VALUES (?, ?, ?, 1, 1, 1, ?, 1, ?)",
            ).use { st ->
                st.bindText(1, scopeKey)
                st.bindText(2, assignmentId)
                st.bindText(3, deviceId)
                st.bindText(4, zeroSha)
                st.bindText(5, """{"note":"$markerNote"}""")
                st.step()
            }
            conn.prepare(
                "INSERT INTO operation_result(scope, operationId, actorId, command, commandVersion, digest, outcome, result, resultHash, sequence, epoch, committedAt, authenticationId, policyRevision) " +
                    "VALUES (?, ?, ?, 'sale.commit', 1, ?, 'COMMITTED', ?, ?, 1, 1, '2026-12-03T00:00:00Z', ?, 1)",
            ).use { st ->
                st.bindText(1, scopeKey)
                st.bindText(2, committedOperationId.value)
                st.bindText(3, actorId)
                st.bindText(4, opDigest)
                st.bindBlob(5, payloadBytes)
                st.bindText(6, resultSha)
                st.bindText(7, authId)
                st.step()
            }
            if (installOwnedGuards) {
                for ((_, guard) in NativeHistoryOwnedSqlV2.persistentGuards) {
                    if (guard.table in createdTables) {
                        exec(requireNotNull(guard.sql))
                    }
                }
            }
            exec("PRAGMA user_version = $schemaVersion")
            assertEquals("ok", conn.prepare("PRAGMA integrity_check").use { it.step(); it.getText(0) })
            conn.prepare("PRAGMA foreign_key_check").use { assertFalse(it.step()) }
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
        configuration: MasterStateBackupConfiguration = MasterStateBackupConfiguration(
            retainLatest = 4,
            scheduleIntervalMillis = 60_000L,
            chunkBytes = 4096,
        ),
        directorySync: DirectorySync = DirectorySync(::defaultPlatformDirectorySync),
    ): MasterStateBackupService = MasterStateBackupService(
        configuration = configuration,
        source = source,
        custody = custody,
        vault = FileMasterBackupVault(vaultDir, directorySync),
        authority = { approval, _, instId -> approval.approvalId in approvedIds && approval.installationId == instId },
        clock = { now },
    )

    @Test
    fun coherentEncryptedBackupAnchorResolutionRecordedSchema7To10MigrationAndStandbyWorkEndToEnd(): Unit = runBlocking {
        val committedOpId = DomainId.random()
        val liveDbV7 = File(root, "live/master-v7.db")
        createGeneratedRoomDatabase(liveDbV7, 7, committedOpId, "schema7-live-state")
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
        assertEquals(MasterRoomSchemaMigrationRegistry.ROOM_7_IDENTITY, acquired.anchor.roomIdentityHash)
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

        // 3. Recorded genuine Room 7 -> Room 10 restore & migration (#206) preserving prior state:
        val restoreDir = File(root, "restore-target")
        val target = FileMasterRestoreTarget(restoreDir)
        val approvalId = DomainId.random()
        approvedIds += approvalId
        val approval = MasterRestoreApproval(approvalId, installationId)
        val coordinator = MasterRecordedRestoreMigrationCoordinator(
            service = service,
            anchorResolver = resolver,
            targetSchemaVersion = MasterRoomSchemaMigrationRegistry.TARGET_SCHEMA_VERSION,
            clock = { now },
        )
        val migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDir)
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
        assertEquals(MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY, outcome.record.migratedRoomIdentityHash)

        // Verify actual migrated SQLite database on fresh reopen: Room 10 identity, all 31 tables,
        // v10 state_node & ordinary_commit_witness schemas, all owned triggers, preserved committed row,
        // and migration-record.json persisted beside held.json.
        val candidateDb = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.DATABASE}")
        val migrationJsonFile = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}")
        assertTrue(candidateDb.isFile)
        assertTrue(migrationJsonFile.isFile)
        val decodedRecord = Json.decodeFromString(MasterRestoreMigrationRecordV1.serializer(), migrationJsonFile.readText())
        assertEquals(outcome.record, decodedRecord)
        BundledSQLiteDriver().open(candidateDb.absolutePath, SQLITE_OPEN_READONLY).use { conn ->
            assertEquals("ok", conn.prepare("PRAGMA integrity_check").use { it.step(); it.getText(0) })
            conn.prepare("PRAGMA foreign_key_check").use { assertFalse(it.step()) }
            assertEquals(10L, conn.prepare("PRAGMA main.user_version").use { it.step(); it.getLong(0) })
            assertEquals(
                MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY,
                conn.prepare("SELECT identity_hash FROM room_master_table WHERE id=42").use { it.step(); it.getText(0) },
            )
            // All 31 Room 10 tables exist.
            val tables = buildSet {
                conn.prepare("SELECT name FROM main.sqlite_master WHERE type='table'").use { st ->
                    while (st.step()) add(st.getText(0))
                }
            }
            for (table in NativeHistoryTableV2.entries) {
                assertTrue(table.sqlName in tables, "Missing migrated Room 10 table ${table.sqlName}")
            }
            // All owned runtime-history guard triggers (including tag 108 and 109) exist.
            val triggers = buildSet {
                conn.prepare("SELECT name FROM main.sqlite_master WHERE type='trigger'").use { st ->
                    while (st.step()) add(st.getText(0))
                }
            }
            for (guardName in NativeHistoryOwnedSqlV2.persistentGuards.keys) {
                assertTrue(guardName in triggers, "Missing owned guard trigger $guardName")
            }
            // Committed operation preserved intact.
            val preservedPayload = conn.prepare("SELECT result FROM operation_result WHERE scope=? AND operationId=?").use { st ->
                st.bindText(1, scopeKey)
                st.bindText(2, committedOpId.value)
                assertTrue(st.step())
                st.getBlob(0).decodeToString()
            }
            assertEquals("committed-sale-1000-EGP-schema7-live-state", preservedPayload)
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
        // Absent migration path (e.g., target schema 11 not defined) MUST be refused before staging.
        val absentTargetDir = File(root, "absent-migration-target")
        val absentCoordinator = MasterRecordedRestoreMigrationCoordinator(
            service = service,
            anchorResolver = resolver,
            targetSchemaVersion = 11,
            supportedSourceSchemas = setOf(7, 8, 9, 10, 11),
            clock = { now },
        )
        assertEquals(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            assertIs<MasterRecordedRestoreOutcome.Refused>(
                absentCoordinator.restoreAndMigrate(
                    b1.entry.backupId, approval, FileMasterRestoreTarget(absentTargetDir),
                    JcaSqliteHeldCandidateMigrationRunner.forRoom10(absentTargetDir),
                ),
            ).reason,
        )
        assertFalse(File(absentTargetDir, FileMasterRestoreTarget.CANDIDATE).exists())

        // 4. Optional independent encrypted standby copies (#192):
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
    fun defaultConfigurationRestoresCurrentGeneratedRoom10BackupAndRefusesForgedIdentity(): Unit = runBlocking {
        val committedOpId = DomainId.random()
        val liveDbV10 = File(root, "room10/master.db")
        createGeneratedRoomDatabase(liveDbV10, 10, committedOpId, "room10-current")
        val vaultDir = File(root, "room10-vault")
        val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
        // Uses the default MasterStateBackupConfiguration() exactly as Android & Desktop do (#54).
        val service = backupService(
            vaultDir = vaultDir,
            source = realSqliteSnapshotSource(liveDbV10),
            custody = custody,
            configuration = MasterStateBackupConfiguration(),
        )
        val created = assertIs<MasterBackupOutcome.Created>(service.createBackup())
        assertEquals(10, created.entry.schemaVersion)

        val approvalId = DomainId.random()
        approvedIds += approvalId
        val approval = MasterRestoreApproval(approvalId, installationId)
        val restoreDir = File(root, "room10-restore")
        val resolver = MasterRestoreAnchorResolver(service, custody, scope, installationId)
        val coordinator = MasterRecordedRestoreMigrationCoordinator(
            service = service,
            anchorResolver = resolver,
            targetSchemaVersion = MasterRoomSchemaMigrationRegistry.TARGET_SCHEMA_VERSION,
            clock = { now },
        )
        val outcome = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = FileMasterRestoreTarget(restoreDir),
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDir),
            ),
        )
        assertEquals(10, outcome.record.fromSchemaVersion)
        assertEquals(10, outcome.record.toSchemaVersion)
        assertEquals("HELD_NOT_ADMITTED", outcome.record.state)
        assertFalse(outcome.record.writerAuthorityGranted)
        assertEquals(MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY, outcome.record.migratedRoomIdentityHash)

        // Forged identity hash on a schema-10 database MUST be refused by forRoom10() without writing migration-record.json.
        val forgedDb = File(root, "room10-forged/master.db")
        createGeneratedRoomDatabase(forgedDb, 10, DomainId.random(), "forged", installOwnedGuards = false)
        BundledSQLiteDriver().open(forgedDb.absolutePath, SQLITE_OPEN_READWRITE).use { conn ->
            conn.prepare("UPDATE room_master_table SET identity_hash = 'ffffffffffffffffffffffffffffffff' WHERE id = 42").use { it.step() }
        }
        val forgedVault = File(root, "forged-vault")
        val forgedService = backupService(forgedVault, realSqliteSnapshotSource(forgedDb), custody, MasterStateBackupConfiguration())
        val forgedBackup = assertIs<MasterBackupOutcome.Created>(forgedService.createBackup())
        val forgedRestoreDir = File(root, "forged-restore")
        val forgedCoordinator = MasterRecordedRestoreMigrationCoordinator(
            service = forgedService,
            anchorResolver = MasterRestoreAnchorResolver(forgedService, custody, scope, installationId),
            targetSchemaVersion = 10,
            clock = { now },
        )
        val forgedOutcome = assertIs<MasterRecordedRestoreOutcome.Refused>(
            forgedCoordinator.restoreAndMigrate(
                backupId = forgedBackup.entry.backupId,
                approval = approval,
                target = FileMasterRestoreTarget(forgedRestoreDir),
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(forgedRestoreDir),
            ),
        )
        assertEquals(MasterRestoreRefusal.SCHEMA_UNSUPPORTED, forgedOutcome.reason)
        assertFalse(File(forgedRestoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}").exists())
    }

    @Test
    fun directorySyncFailurePreventsPublicationSuccessAcrossArchiveHeadHeldAndMigrationRecord(): Unit = runBlocking {
        // Real platform directory sync must succeed on Linux/macOS (never failing like RandomAccessFile(dir, "r")).
        val probeDir = File(root, "dir-sync-probe").apply { mkdirs() }
        defaultPlatformDirectorySync(probeDir)

        val liveDb = File(root, "sync-fail-live/master.db")
        createGeneratedRoomDatabase(liveDb, 10, DomainId.random(), "sync-fail")
        val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
        val approvalId = DomainId.random()
        approvedIds += approvalId
        val approval = MasterRestoreApproval(approvalId, installationId)

        // 1. Archive publication directory sync failure -> createBackup returns Failed(STORAGE_UNAVAILABLE), never Created.
        val archiveFailVaultDir = File(root, "vault-archive-sync-fail")
        val archiveFailSync = DirectorySync { throw IOException("simulated archive dir fsync failure") }
        val archiveFailService = backupService(archiveFailVaultDir, realSqliteSnapshotSource(liveDb), custody, directorySync = archiveFailSync)
        assertEquals(
            MasterBackupOutcome.Failed(MasterBackupFailure.STORAGE_UNAVAILABLE),
            archiveFailService.createBackup(),
        )
        // Reopening with real sync shows chain head was never advanced.
        assertNull(FileMasterBackupVault(archiveFailVaultDir).readChainHead())

        // 2. Chain head directory sync failure -> createBackup fails after archive publish, never reports Created.
        val headFailVaultDir = File(root, "vault-head-sync-fail")
        val headSyncCalls = AtomicInteger(0)
        val headFailSync = DirectorySync { dir ->
            if (headSyncCalls.incrementAndGet() == 2) throw IOException("simulated chain-head dir fsync failure")
            defaultPlatformDirectorySync(dir)
        }
        val headFailService = backupService(headFailVaultDir, realSqliteSnapshotSource(liveDb), custody, directorySync = headFailSync)
        assertEquals(
            MasterBackupOutcome.Failed(MasterBackupFailure.STORAGE_UNAVAILABLE),
            headFailService.createBackup(),
        )

        // Create a valid backup with real sync for restore/migration sync-failure checks.
        val goodVaultDir = File(root, "vault-good-for-sync-tests")
        val goodService = backupService(goodVaultDir, realSqliteSnapshotSource(liveDb), custody)
        val created = assertIs<MasterBackupOutcome.Created>(goodService.createBackup())

        // 3. HELD install directory sync failure -> restore returns Refused(STORAGE_UNAVAILABLE), never Held.
        val heldFailTargetDir = File(root, "target-held-sync-fail")
        val heldFailTarget = FileMasterRestoreTarget(
            directory = heldFailTargetDir,
            directorySync = DirectorySync { throw IOException("simulated held install dir fsync failure") },
        )
        assertEquals(
            MasterRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            goodService.restore(created.entry.backupId, approval, heldFailTarget),
        )
        // Stage sync failed before rename, so candidate/ was never installed and prior target remains uncorrupted.
        assertFalse(File(heldFailTargetDir, FileMasterRestoreTarget.CANDIDATE).exists())

        // 4. Migration record directory sync failure -> restoreAndMigrate returns Refused(STORAGE_UNAVAILABLE), never HeldAndRecorded.
        val migFailTargetDir = File(root, "target-mig-sync-fail")
        val migCoordinator = MasterRecordedRestoreMigrationCoordinator(
            service = goodService,
            anchorResolver = MasterRestoreAnchorResolver(goodService, custody, scope, installationId),
            targetSchemaVersion = 10,
            clock = { now },
        )
        val migFailRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = migFailTargetDir,
            directorySync = DirectorySync { throw IOException("simulated migration-record dir fsync failure") },
        )
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            migCoordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = FileMasterRestoreTarget(migFailTargetDir),
                migrationRunner = migFailRunner,
            ),
        )
    }

    @Test
    fun nonPosixDirectorySyncFailsClosedAcrossBackupRestoreAndMigration(): Unit = runBlocking {
        // Real JDK non-POSIX FileSystem (ZipFileSystem: views={"basic","zip"}, no "posix")
        // exercising the actual production syncDirectoryPath branch without proxies or mocks.
        val zipFile = File(root, "non-posix-fs.zip").toPath()
        java.nio.file.FileSystems.newFileSystem(
            java.net.URI.create("jar:${zipFile.toUri()}"),
            mapOf("create" to "true"),
        ).use { nonPosixFs ->
            assertFalse(nonPosixFs.supportedFileAttributeViews().contains("posix"))
            val nonPosixDir = java.nio.file.Files.createDirectories(nonPosixFs.getPath("/backup-dir"))
            assertTrue(java.nio.file.Files.isDirectory(nonPosixDir, java.nio.file.LinkOption.NOFOLLOW_LINKS))

            val ex = assertFailsWith<IOException> { syncDirectoryPath(nonPosixDir) }
            assertTrue(ex.message.orEmpty().contains("non-POSIX"), "Expected non-POSIX refusal message, got: ${ex.message}")

            val nonPosixSync = DirectorySync { syncDirectoryPath(nonPosixDir) }
            val liveDb = File(root, "non-posix-live/master.db")
            createGeneratedRoomDatabase(liveDb, 10, DomainId.random(), "non-posix-sync")
            val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
            val approvalId = DomainId.random()
            approvedIds += approvalId
            val approval = MasterRestoreApproval(approvalId, installationId)

            // 1. Archive creation refuses when production syncDirectoryPath rejects non-POSIX durability.
            val badVaultDir = File(root, "vault-non-posix")
            val badService = backupService(badVaultDir, realSqliteSnapshotSource(liveDb), custody, directorySync = nonPosixSync)
            assertEquals(MasterBackupOutcome.Failed(MasterBackupFailure.STORAGE_UNAVAILABLE), badService.createBackup())
            assertNull(FileMasterBackupVault(badVaultDir).readChainHead())

            // 2. Restore HELD installation and migration receipt both refuse on non-POSIX durability.
            val goodVaultDir = File(root, "vault-good-non-posix")
            val goodService = backupService(goodVaultDir, realSqliteSnapshotSource(liveDb), custody)
            val created = assertIs<MasterBackupOutcome.Created>(goodService.createBackup())

            val heldTargetDir = File(root, "target-held-non-posix")
            assertEquals(
                MasterRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
                goodService.restore(created.entry.backupId, approval, FileMasterRestoreTarget(heldTargetDir, directorySync = nonPosixSync)),
            )
            assertFalse(File(heldTargetDir, FileMasterRestoreTarget.CANDIDATE).exists())

            val migTargetDir = File(root, "target-mig-non-posix")
            val migCoordinator = MasterRecordedRestoreMigrationCoordinator(
                service = goodService,
                anchorResolver = MasterRestoreAnchorResolver(goodService, custody, scope, installationId),
                targetSchemaVersion = 10,
                clock = { now },
            )
            assertEquals(
                MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
                migCoordinator.restoreAndMigrate(
                    backupId = created.entry.backupId,
                    approval = approval,
                    target = FileMasterRestoreTarget(migTargetDir),
                    migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(migTargetDir, directorySync = nonPosixSync),
                ),
            )
        }
    }

    @Test
    fun processExitInterruptedStageIsIdentifiedPreservedAndSafelyRetriedWithoutTouchingHeldOrLiveState(): Unit = runBlocking {
        val committedOpId = DomainId.random()
        val liveDb = File(root, "interrupt-live/master.db")
        createGeneratedRoomDatabase(liveDb, 10, committedOpId, "interrupt-test")
        val liveDbBeforeSha = FileMasterStateSnapshot.measure(liveDb).second
        val vaultDir = File(root, "interrupt-vault")
        val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
        val service = backupService(vaultDir, realSqliteSnapshotSource(liveDb), custody)
        val created = assertIs<MasterBackupOutcome.Created>(service.createBackup())
        val approvalId = DomainId.random()
        val unapprovedId = DomainId.random()
        approvedIds += approvalId
        val approval = MasterRestoreApproval(approvalId, installationId)

        // Simulate abrupt process exit mid-staging: beginStage + append partial bytes, then drop without abort/quarantine/install.
        val restoreDir = File(root, "interrupt-restore-target")
        val crashedStageId = DomainId.random()
        val partialEvidence = "abandoned-stage-partial-bytes-evidence".encodeToByteArray()
        val process1Target = FileMasterRestoreTarget(restoreDir)
        val stage = process1Target.beginStage(crashedStageId)
        stage.append(partialEvidence)

        // Reopen target in a fresh process instance.
        val process2Target = FileMasterRestoreTarget(restoreDir)
        assertEquals(MasterRestoreTargetCondition.ABANDONED_STAGE, process2Target.condition())
        assertEquals(listOf(crashedStageId.value), process2Target.abandonedStageIds())

        // Unapproved restore MUST be refused without modifying or quarantining the abandoned stage.
        assertEquals(
            MasterRestoreOutcome.Refused(MasterRestoreRefusal.APPROVAL_REQUIRED),
            service.restore(created.entry.backupId, MasterRestoreApproval(unapprovedId, installationId), process2Target),
        )
        assertEquals(MasterRestoreTargetCondition.ABANDONED_STAGE, process2Target.condition())
        assertEquals(listOf(crashedStageId.value), process2Target.abandonedStageIds())

        // Explicit quarantine action preserves all abandoned bytes and marker, transitioning to QUARANTINED.
        val quarantined = process2Target.quarantineAbandonedStages()
        assertEquals(1, quarantined.size)
        assertEquals(MasterRestoreTargetCondition.QUARANTINED, process2Target.condition())
        val quarantineDir = File(restoreDir, "${FileMasterRestoreTarget.QUARANTINE}/${quarantined.single()}")
        assertTrue(File(quarantineDir, "refusal.txt").readText().contains(FileMasterRestoreTarget.INTERRUPTED_STAGE_MARKER))
        assertTrue(File(quarantineDir, FileMasterRestoreTarget.DATABASE).readBytes().contentEquals(partialEvidence))

        // Second simulated process exit -> direct approved retry automatically quarantines abandoned stage and succeeds!
        val crashedStageId2 = DomainId.random()
        val stage2 = FileMasterRestoreTarget(restoreDir).beginStage(crashedStageId2)
        stage2.append(partialEvidence)
        val process3Target = FileMasterRestoreTarget(restoreDir)
        assertEquals(MasterRestoreTargetCondition.ABANDONED_STAGE, process3Target.condition())

        val coordinator = MasterRecordedRestoreMigrationCoordinator(
            service = service,
            anchorResolver = MasterRestoreAnchorResolver(service, custody, scope, installationId),
            targetSchemaVersion = 10,
            clock = { now },
        )
        val retried = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = process3Target,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDir),
            ),
        )
        assertEquals("HELD_NOT_ADMITTED", retried.record.state)
        assertEquals(MasterRestoreTargetCondition.OCCUPIED, process3Target.condition())
        // Both interrupted stages are preserved in quarantine (never deleted!).
        val allQuarantined = File(restoreDir, FileMasterRestoreTarget.QUARANTINE).list()?.sorted().orEmpty()
        assertEquals(2, allQuarantined.size)

        // Existing HELD candidate MUST remain protected even if a stray .stage-* appears alongside it.
        val strayStage = File(restoreDir, "${FileMasterRestoreTarget.STAGE_PREFIX}${DomainId.random().value}").apply { mkdirs() }
        File(strayStage, FileMasterRestoreTarget.DATABASE).writeBytes(partialEvidence)
        val candidateDb = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.DATABASE}")
        val candidateShaBefore = FileMasterStateSnapshot.measure(candidateDb).second
        assertEquals(MasterRestoreTargetCondition.OCCUPIED, process3Target.condition())
        assertTrue(process3Target.quarantineAbandonedStages().isEmpty())
        assertEquals(
            MasterRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED),
            service.restore(created.entry.backupId, approval, process3Target),
        )
        assertEquals(candidateShaBefore, FileMasterStateSnapshot.measure(candidateDb).second)
        assertEquals(liveDbBeforeSha, FileMasterStateSnapshot.measure(liveDb).second)
    }

    @Test
    fun restoreTamperTruncationWrongPayloadAndMidStreamInterruptionQuarantineSafely(): Unit = runBlocking {
        val liveDb = File(root, "tamper-live/master.db")
        createGeneratedRoomDatabase(liveDb, 10, DomainId.random(), "tamper-test")
        val vaultDir = File(root, "tamper-vault")
        val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
        val service = backupService(vaultDir, realSqliteSnapshotSource(liveDb), custody)
        val created = assertIs<MasterBackupOutcome.Created>(service.createBackup())
        val approvalId = DomainId.random()
        approvedIds += approvalId
        val approval = MasterRestoreApproval(approvalId, installationId)

        // Case A: Tampered chunk ciphertext mid-archive -> Quarantined or Refused, never Held.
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
                    orgId, companyId, branchId, installationId, 10, MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY,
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

        // Case E: Mid-restore CancellationException -> staged bytes quarantined cleanly, target remains QUARANTINED.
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
        val recovered = assertIs<MasterRestoreOutcome.Held>(service.restore(created.entry.backupId, approval, realTarget))
        assertEquals(created.entry.manifest.snapshotSha256, recovered.restoredSha256)
    }

    @Test
    fun interruptedMigrationBetweenSqliteCommitAndReceiptPublishRecoversThroughProductionCoordinator(): Unit = runBlocking {
        // #206: Schema 7 -> 10 commits SQLite, then process is interrupted BEFORE migration-record.json
        // is published. Coordinator retry for the exact same (backupId, approval) must recover and
        // publish the durable receipt, while mismatched backup/approval or already-receipted targets
        // remain strictly refused with TARGET_OCCUPIED.
        val sourceDb = File(root, "interrupted-mig-v7/master.db")
        createGeneratedRoomDatabase(sourceDb, 7, DomainId.random(), "interrupted-v7")
        val vaultDir = File(root, "interrupted-mig-vault")
        val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
        val service = backupService(vaultDir, realSqliteSnapshotSource(sourceDb), custody)
        val created = assertIs<MasterBackupOutcome.Created>(service.createBackup())
        val otherBackup = assertIs<MasterBackupOutcome.Created>(service.createBackup())

        val approvalId = DomainId.random()
        val otherApprovalId = DomainId.random()
        approvedIds += approvalId
        approvedIds += otherApprovalId
        val approval = MasterRestoreApproval(approvalId, installationId)
        val otherApproval = MasterRestoreApproval(otherApprovalId, installationId)

        val restoreDir = File(root, "interrupted-mig-restore")
        val target = FileMasterRestoreTarget(restoreDir)
        val coordinator = MasterRecordedRestoreMigrationCoordinator(
            service = service,
            anchorResolver = MasterRestoreAnchorResolver(service, custody, scope, installationId),
            targetSchemaVersion = 10,
            clock = { now },
        )

        var crashOnce = true
        val failingRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = restoreDir,
            beforeReceiptPublish = {
                if (crashOnce) {
                    crashOnce = false
                    throw IOException("simulated-crash-after-sqlite-commit-before-receipt")
                }
            },
        )
        val preservedPriorId = DomainId.random()
        var preserveCalls = 0
        val firstAttempt = coordinator.restoreAndMigrate(
            backupId = created.entry.backupId,
            approval = approval,
            target = target,
            migrationRunner = failingRunner,
            preservePriorLiveState = { preserveCalls++; preservedPriorId },
        )
        assertEquals(MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE), firstAttempt)
        assertEquals(1, preserveCalls)

        val candidateDb = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.DATABASE}")
        val candidateHeld = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.HELD}")
        val receiptFile = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}")
        val commitFile = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE}")
        assertTrue(candidateDb.isFile && candidateHeld.isFile && commitFile.isFile)
        assertFalse(receiptFile.exists(), "migration-record.json must not exist after interrupted publish")
        val (migratedVersion, migratedIdentity) = FileMasterStateSnapshot.readSchema(candidateDb)
        assertEquals(10, migratedVersion)
        assertEquals(MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY, migratedIdentity)

        // Mismatched backupId or approvalId MUST still be refused with TARGET_OCCUPIED.
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED),
            coordinator.restoreAndMigrate(otherBackup.entry.backupId, approval, target, JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDir)),
        )
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED),
            coordinator.restoreAndMigrate(created.entry.backupId, otherApproval, target, JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDir)),
        )

        // Swapping in a different Room-10 database with different business data MUST fail closed with
        // INTEGRITY_FAILED and never receive a migration receipt for the approved backup.
        val originalMigratedBytes = candidateDb.readBytes()
        val foreignDb = File(root, "foreign-room10-business-data.db")
        createGeneratedRoomDatabase(
            file = foreignDb,
            schemaVersion = 10,
            committedOperationId = DomainId.random(),
            markerNote = "foreign-different-business-data",
        )
        candidateDb.writeBytes(foreignDb.readBytes())
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.INTEGRITY_FAILED),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = target,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDir),
            ),
        )
        assertFalse(receiptFile.exists(), "Foreign database must never receive a migration receipt")
        // Restore the genuine migrated bytes so we verify exact provenance recovery next.
        candidateDb.writeBytes(originalMigratedBytes)

        // Retry with the exact same (backupId, approval) through the production coordinator recovers cleanly
        // AND preserves the exact preservedPriorBackupId recorded on the first attempt!
        val recovered = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = target,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDir),
                preservePriorLiveState = { preserveCalls++; DomainId.random() },
            ),
        )
        assertEquals(1, preserveCalls, "Recovery must not re-run preservePriorLiveState")
        assertTrue(receiptFile.isFile, "Recovered retry must durably publish migration-record.json")
        assertFalse(commitFile.exists(), "Staged commit provenance file must be cleaned up after receipt publication")
        assertEquals(preservedPriorId.value, recovered.record.preservedPriorBackupId)
        assertEquals(7, recovered.record.fromSchemaVersion)
        assertEquals(10, recovered.record.toSchemaVersion)
        assertEquals(created.entry.manifest.snapshotSha256, recovered.record.restoredSha256BeforeMigration)
        assertEquals(FileMasterStateSnapshot.measure(candidateDb).second, recovered.record.restoredSha256AfterMigration)
        assertEquals(MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY, recovered.record.migratedRoomIdentityHash)
        assertFalse(recovered.record.writerAuthorityGranted)

        // Once receipt is published, another retry MUST fail closed with TARGET_OCCUPIED (never overwrite).
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = target,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDir),
            ),
        )
    }

    @Test
    fun interruptedMigrationBeforeCommitMarkerAndAfterReceiptPublishPreservePriorIdAndRecover(): Unit = runBlocking {
        // #206: Cover BOTH boundary crash windows around .migration-commit.json:
        // Window A: Interruption AFTER HELD install (held.json persisted) and BEFORE .migration-commit.json
        // is published -> retry must preserve the original preservedPriorBackupId from held.json!
        // Window B: Interruption AFTER migration-record.json is published and BEFORE .migration-commit.json
        // is deleted -> retry must verify receipt+marker match, finish cleanup, and return the receipt!
        val sourceDb = File(root, "boundary-mig-v7/master.db")
        createGeneratedRoomDatabase(sourceDb, 7, DomainId.random(), "boundary-v7")
        val vaultDir = File(root, "boundary-mig-vault")
        val custody = JcaAesGcmMasterBackupKeyCustody("os-recovery-key-v1") { key }
        val service = backupService(vaultDir, realSqliteSnapshotSource(sourceDb), custody)
        val created = assertIs<MasterBackupOutcome.Created>(service.createBackup())
        val approvalId = DomainId.random()
        approvedIds += approvalId
        val approval = MasterRestoreApproval(approvalId, installationId)
        val coordinator = MasterRecordedRestoreMigrationCoordinator(
            service = service,
            anchorResolver = MasterRestoreAnchorResolver(service, custody, scope, installationId),
            targetSchemaVersion = 10,
            clock = { now },
        )

        // Window A: fail BEFORE .migration-commit.json is ever created (during initial migrateHeldCandidate).
        val restoreDirA = File(root, "boundary-restore-a")
        val targetA = FileMasterRestoreTarget(restoreDirA)
        val preservedPriorA = DomainId.random()
        var preserveCallsA = 0
        val preCommitFailRunner = object : MasterHeldCandidateMigrationRunner, MasterMigrationPathCheck {
            override fun supportsMigration(fromSchemaVersion: Int, toSchemaVersion: Int): Boolean =
                fromSchemaVersion in 7..10 && toSchemaVersion == 10
            override suspend fun migrateHeldCandidate(
                fromSchemaVersion: Int,
                toSchemaVersion: Int,
                recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
                buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
            ): MasterMigrationExecutionResult {
                throw IOException("simulated-crash-after-held-install-before-commit-marker")
            }
        }
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetA,
                migrationRunner = preCommitFailRunner,
                preservePriorLiveState = { preserveCallsA++; preservedPriorA },
            ),
        )
        assertEquals(1, preserveCallsA)
        val commitFileA = File(restoreDirA, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE}")
        val receiptFileA = File(restoreDirA, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}")
        assertFalse(commitFileA.exists(), "Commit marker must not exist after pre-marker crash")
        assertFalse(receiptFileA.exists(), "Receipt must not exist after pre-marker crash")

        val recoveredA = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetA,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirA),
                preservePriorLiveState = { preserveCallsA++; DomainId.random() },
            ),
        )
        assertEquals(1, preserveCallsA, "Window A retry must not re-run preservePriorLiveState")
        assertEquals(preservedPriorA.value, recoveredA.record.preservedPriorBackupId)
        assertTrue(receiptFileA.isFile && !commitFileA.exists())

        // Window B: fail AFTER migration-record.json is published, right BEFORE deleting .migration-commit.json.
        val restoreDirB = File(root, "boundary-restore-b")
        val targetB = FileMasterRestoreTarget(restoreDirB)
        val preservedPriorB = DomainId.random()
        var preserveCallsB = 0
        var failCleanupOnce = true
        val cleanupFailRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = restoreDirB,
            beforeCommitCleanup = {
                if (failCleanupOnce) {
                    failCleanupOnce = false
                    throw IOException("simulated-failure-deleting-commit-marker-after-receipt")
                }
            },
        )
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetB,
                migrationRunner = cleanupFailRunner,
                preservePriorLiveState = { preserveCallsB++; preservedPriorB },
            ),
        )
        assertEquals(1, preserveCallsB)
        val commitFileB = File(restoreDirB, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE}")
        val receiptFileB = File(restoreDirB, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}")
        assertTrue(receiptFileB.isFile, "Receipt must already exist on disk after post-receipt cleanup failure")
        assertTrue(commitFileB.isFile, "Pending commit marker must still exist on disk")

        // Retry completes cleanup cleanly, returns matching receipt with preservedPriorBackupId, and deletes marker.
        val recoveredB = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetB,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirB),
                preservePriorLiveState = { preserveCallsB++; DomainId.random() },
            ),
        )
        assertEquals(1, preserveCallsB)
        assertEquals(preservedPriorB.value, recoveredB.record.preservedPriorBackupId)
        assertTrue(receiptFileB.isFile && !commitFileB.exists())

        // Once commit marker is gone, subsequent retry MUST refuse with TARGET_OCCUPIED.
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetB,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirB),
            ),
        )

        // Window C: commit marker is unlinked on disk, then trailing parent-dir sync / barrier throws.
        // Because migration-record.json is already durably published and the marker is gone,
        // restoreAndMigrate returns the verified durable receipt instead of trapping retry in TARGET_OCCUPIED.
        val restoreDirC = File(root, "boundary-restore-c")
        val targetC = FileMasterRestoreTarget(restoreDirC)
        val preservedPriorC = DomainId.random()
        var postUnlinkSyncThrew = false
        val postUnlinkFailRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = restoreDirC,
            directorySync = { dir ->
                val receipt = File(dir, JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE)
                val commit = File(dir, JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE)
                if (receipt.isFile && !commit.exists()) {
                    postUnlinkSyncThrew = true
                    throw IOException("simulated-trailing-sync-failure-after-commit-marker-unlink")
                }
                DEFAULT_PLATFORM_DIRECTORY_SYNC.sync(dir)
            },
        )
        val outcomeC = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC,
                migrationRunner = postUnlinkFailRunner,
                preservePriorLiveState = { preservedPriorC },
            ),
        )
        assertTrue(postUnlinkSyncThrew, "Test must exercise trailing sync failure AFTER commit marker unlink")
        assertEquals(preservedPriorC.value, outcomeC.record.preservedPriorBackupId)
        val receiptFileC = File(restoreDirC, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}")
        val commitFileC = File(restoreDirC, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE}")
        assertTrue(receiptFileC.isFile && !commitFileC.exists())

        // Window C2 (#206, #54): Indeterminate commit-marker absence lookup after deletion failure
        // (Files.notExists returns false even though Files.exists would also return false on Windows
        // delete-pending / I/O error) MUST fail closed through the coordinator (STORAGE_UNAVAILABLE),
        // record cleanup-pending, recover to HeldAndRecorded once absence is positively confirmed on
        // retry, and refuse TARGET_OCCUPIED on any subsequent attempt.
        val restoreDirC2 = File(root, "boundary-restore-c2")
        val targetC2 = FileMasterRestoreTarget(restoreDirC2)
        val preservedPriorC2 = DomainId.random()
        var indeterminateCheckHit = false
        val indeterminateCleanupRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = restoreDirC2,
            directorySync = { dir ->
                val receipt = File(dir, JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE)
                val commit = File(dir, JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE)
                if (receipt.isFile && !commit.exists()) {
                    throw IOException("simulated-indeterminate-delete-pending-failure")
                }
                DEFAULT_PLATFORM_DIRECTORY_SYNC.sync(dir)
            },
            confirmFileAbsent = { file ->
                if (file.name == JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE && !file.exists()) {
                    indeterminateCheckHit = true
                    false // Indeterminate lookup: Files.exists == false AND Files.notExists == false
                } else {
                    java.nio.file.Files.notExists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                }
            },
        )
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC2,
                migrationRunner = indeterminateCleanupRunner,
                preservePriorLiveState = { preservedPriorC2 },
            ),
            "Coordinator must fail closed when commit-marker absence is indeterminate",
        )
        assertTrue(indeterminateCheckHit, "Test must exercise indeterminate commit-marker absence check")
        val cleanupPendingC2 = File(
            restoreDirC2,
            "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_CLEANUP_PENDING_FILE}",
        )
        assertTrue(cleanupPendingC2.isFile, "Pending cleanup marker must be persisted after indeterminate failure")

        // Retry while absence is STILL indeterminate continues to fail closed (never returns HeldAndRecorded).
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC2,
                migrationRunner = indeterminateCleanupRunner,
            ),
            "Retry must remain refused while commit-marker absence is still indeterminate",
        )

        // Retry once the OS releases the delete-pending handle and absence is positively confirmed succeeds!
        val recoveredC2 = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC2,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirC2),
            ),
        )
        assertEquals(preservedPriorC2.value, recoveredC2.record.preservedPriorBackupId)
        assertFalse(cleanupPendingC2.exists(), "Pending cleanup marker must be removed once cleanup completes")

        // A subsequent restore against the now-completed directory fails closed with TARGET_OCCUPIED.
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC2,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirC2),
            ),
        )

        // Window C3 (#206, #54): Failure while durably publishing .migration-cleanup-pending BEFORE
        // unlinking .migration-commit.json MUST fail closed (STORAGE_UNAVAILABLE), MUST NOT unlink
        // .migration-commit.json before retry evidence is durable, and MUST recover cleanly via
        // coordinator retry to HeldAndRecorded with preserved prior backup ID.
        val restoreDirC3 = File(root, "boundary-restore-c3")
        val targetC3 = FileMasterRestoreTarget(restoreDirC3)
        val preservedPriorC3 = DomainId.random()
        var markerPublishFailed = false
        var commitCleanupHookReached = false
        val markerPublishFailRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = restoreDirC3,
            directorySync = { dir ->
                val receipt = File(dir, JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE)
                val commit = File(dir, JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE)
                val pending = File(dir, JcaSqliteHeldCandidateMigrationRunner.MIGRATION_CLEANUP_PENDING_FILE)
                if (receipt.isFile && commit.isFile && pending.isFile) {
                    markerPublishFailed = true
                    throw IOException("simulated-cleanup-pending-marker-dir-sync-failure")
                }
                DEFAULT_PLATFORM_DIRECTORY_SYNC.sync(dir)
            },
            beforeCommitCleanup = { commitCleanupHookReached = true },
        )
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC3,
                migrationRunner = markerPublishFailRunner,
                preservePriorLiveState = { preservedPriorC3 },
            ),
            "Coordinator must fail closed when .migration-cleanup-pending publication fails",
        )
        assertTrue(markerPublishFailed, "Test must fail during .migration-cleanup-pending durable publication")
        assertFalse(commitCleanupHookReached, "Commit marker unlink must NOT start before cleanup-pending marker is durable")
        val commitFileC3 = File(
            restoreDirC3,
            "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE}",
        )
        val cleanupPendingC3 = File(
            restoreDirC3,
            "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_CLEANUP_PENDING_FILE}",
        )
        assertTrue(commitFileC3.isFile, "Commit marker must remain intact when cleanup-pending publication fails")

        // Coordinator retry completes durable marker publication, unlinks commit & pending markers, and returns HeldAndRecorded.
        val recoveredC3 = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC3,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirC3),
            ),
        )
        assertEquals(preservedPriorC3.value, recoveredC3.record.preservedPriorBackupId)
        assertFalse(commitFileC3.exists(), "Commit marker must be removed on retry")
        assertFalse(cleanupPendingC3.exists(), "Pending cleanup marker must be removed on retry")
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC3,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirC3),
            ),
        )

        // Window C4 (#206, #54): Crash AFTER .migration-cleanup-pending is durably published and
        // BEFORE .migration-commit.json is unlinked leaves BOTH markers present on disk. On Windows
        // NTFS, retry MUST route through the NTFS write-through move/delete path (NEVER calling
        // POSIX directorySync.sync) and recover cleanly to HeldAndRecorded.
        val restoreDirC4 = File(root, "boundary-restore-c4")
        val targetC4 = FileMasterRestoreTarget(restoreDirC4)
        val preservedPriorC4 = DomainId.random()
        val crashBetweenMarkersRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = restoreDirC4,
            beforeCommitCleanup = {
                throw IOException("simulated-crash-after-cleanup-pending-before-commit-unlink")
            },
        )
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC4,
                migrationRunner = crashBetweenMarkersRunner,
                preservePriorLiveState = { preservedPriorC4 },
            ),
        )
        val receiptFileC4 = File(
            restoreDirC4,
            "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}",
        )
        val commitFileC4 = File(
            restoreDirC4,
            "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE}",
        )
        val cleanupPendingC4 = File(
            restoreDirC4,
            "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_CLEANUP_PENDING_FILE}",
        )
        assertTrue(receiptFileC4.isFile && commitFileC4.isFile && cleanupPendingC4.isFile,
            "All three files (receipt, commit marker, cleanup-pending marker) must exist before retry")

        val ntfsMoves = mutableListOf<Pair<String, Int>>()
        val ntfsDeletedNames = mutableListOf<String>()
        var ntfsOpenPath: java.nio.file.Path? = null
        val ntfsHandle = com.sun.jna.Pointer.createConstant(0x5678L)
        val ntfsMoveImpl = WindowsWriteThroughMove { src, dst, flags ->
            ntfsMoves += dst.fileName.toString() to flags
            java.nio.file.Files.move(
                src,
                dst,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
            1
        }
        val ntfsDeleteImpl = object : WindowsExclusiveDeleteFile {
            override fun openExclusiveDeleteOnClose(
                target: java.nio.file.Path,
                desiredAccess: Int,
                shareMode: Int,
                creationDisposition: Int,
                flagsAndAttributes: Int,
            ): com.sun.jna.Pointer {
                ntfsOpenPath = target
                ntfsDeletedNames += target.fileName.toString()
                return ntfsHandle
            }

            override fun closeHandle(handle: com.sun.jna.Pointer): Int {
                assertEquals(ntfsHandle, handle)
                java.nio.file.Files.delete(checkNotNull(ntfsOpenPath))
                ntfsOpenPath = null
                return 1
            }
        }
        val windowsNtfsRetryRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10WithDurableFileOps(
            restoreDirectory = restoreDirC4,
            directorySync = {
                throw IOException("POSIX directory sync is unsupported on Windows NTFS")
            },
            durableRename = { src, dst, replaceExisting ->
                publishWindowsNtfsWriteThrough(
                    source = src.toPath(),
                    target = dst.toPath(),
                    replaceExisting = replaceExisting,
                    fileStoreType = { "NTFS" },
                    windowsMove = ntfsMoveImpl,
                    windowsLastError = { 0 },
                )
            },
            durableDelete = { target ->
                deleteWindowsNtfsWriteThrough(
                    target = target.toPath(),
                    fileStoreType = { "NTFS" },
                    windowsDelete = ntfsDeleteImpl,
                    windowsMove = ntfsMoveImpl,
                    windowsLastError = { 0 },
                )
            },
        )
        val recoveredC4 = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC4,
                migrationRunner = windowsNtfsRetryRunner,
            ),
        )
        assertEquals(preservedPriorC4.value, recoveredC4.record.preservedPriorBackupId)
        assertTrue(
            ntfsMoves.any { (name, flags) ->
                name == JcaSqliteHeldCandidateMigrationRunner.MIGRATION_CLEANUP_PENDING_FILE &&
                    flags == (WIN_MOVEFILE_WRITE_THROUGH or WIN_MOVEFILE_REPLACE_EXISTING)
            },
            "Existing cleanup-pending marker must be refreshed through Windows NTFS write-through move",
        )
        assertTrue(
            JcaSqliteHeldCandidateMigrationRunner.MIGRATION_COMMIT_FILE in ntfsDeletedNames &&
                JcaSqliteHeldCandidateMigrationRunner.MIGRATION_CLEANUP_PENDING_FILE in ntfsDeletedNames,
            "Both commit and cleanup-pending markers must be removed via Windows NTFS exclusive delete",
        )
        assertFalse(commitFileC4.exists(), "Commit marker must be absent after Windows NTFS retry")
        assertFalse(cleanupPendingC4.exists(), "Cleanup-pending marker must be absent after Windows NTFS retry")
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetC4,
                migrationRunner = windowsNtfsRetryRunner,
            ),
        )

        // Window D: Upgrade compatibility for an interrupted PR #500 restore whose v1 held.json
        // omitted the preservedPriorBackupId JSON key while .migration-commit.json carries a non-null prior ID.
        val restoreDirD = File(root, "boundary-restore-d")
        val targetD = FileMasterRestoreTarget(restoreDirD)
        val preservedPriorD = DomainId.random()
        val interruptBeforeReceiptD = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = restoreDirD,
            beforeReceiptPublish = { throw IOException("simulated-crash-before-receipt-on-pr500") },
        )
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetD,
                migrationRunner = interruptBeforeReceiptD,
                preservePriorLiveState = { preservedPriorD },
            ),
        )
        val heldFileD = File(restoreDirD, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.HELD}")
        val legacyHeldText = heldFileD.readText()
            .replace(Regex(",\\s*\"preservedPriorBackupId\"\\s*:\\s*\"[^\"]+\""), "")
        assertFalse(legacyHeldText.contains("preservedPriorBackupId"), "Legacy PR #500 held.json omits preservedPriorBackupId key")
        heldFileD.writeText(legacyHeldText)
        val recoveredD = assertIs<MasterRecordedRestoreOutcome.HeldAndRecorded>(
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetD,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirD),
            ),
        )
        assertEquals(preservedPriorD.value, recoveredD.record.preservedPriorBackupId)

        // Contrast with new-format held.json explicitly declaring "preservedPriorBackupId": null:
        // a commit marker carrying a forged non-null prior ID MUST still fail closed (INTEGRITY_FAILED).
        val restoreDirE = File(root, "boundary-restore-e")
        val targetE = FileMasterRestoreTarget(restoreDirE)
        val preservedPriorE = DomainId.random()
        val interruptBeforeReceiptE = JcaSqliteHeldCandidateMigrationRunner.forRoom10(
            restoreDirectory = restoreDirE,
            beforeReceiptPublish = { throw IOException("simulated-crash-before-receipt-new-format") },
        )
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetE,
                migrationRunner = interruptBeforeReceiptE,
                preservePriorLiveState = { preservedPriorE },
            ),
        )
        val heldFileE = File(restoreDirE, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.HELD}")
        val nullExplicitHeldText = heldFileE.readText()
            .replace("\"${preservedPriorE.value}\"", "null")
        assertTrue(nullExplicitHeldText.contains("\"preservedPriorBackupId\":null"))
        heldFileE.writeText(nullExplicitHeldText)
        assertEquals(
            MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.INTEGRITY_FAILED),
            coordinator.restoreAndMigrate(
                backupId = created.entry.backupId,
                approval = approval,
                target = targetE,
                migrationRunner = JcaSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirE),
            ),
        )
    }

    @Test
    fun windowsNtfsWriteThroughPublicationMovesAtomicallyAndRefusesNonNtfsOrFailedMove() {
        // #54 / #36: Verify qualified Windows NTFS publication primitive uses MOVEFILE_WRITE_THROUGH,
        // fails closed when MoveFileExW returns 0, and refuses unjournaled non-NTFS filesystems.
        val winDir = File(root, "win-ntfs-pub").apply { mkdirs() }
        val srcNoReplace = File(winDir, ".archive.partial").apply { writeText("payload-1") }
        val dstNoReplace = File(winDir, "archive.ukmsb")
        val recordedFlags = mutableListOf<Int>()

        // Use a real non-POSIX Path wrapper? Here we exercise publishDurablePath's Windows NTFS branch
        // via a non-POSIX filesystem check (ZipFS) AND direct Windows NTFS branch flags verification.
        val nonPosixZip = File(root, "win-nonposix.zip")
        java.util.zip.ZipOutputStream(nonPosixZip.outputStream()).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("dir/"))
            zos.closeEntry()
        }
        java.nio.file.FileSystems.newFileSystem(
            java.net.URI.create("jar:${nonPosixZip.toURI()}"),
            emptyMap<String, Any>(),
        ).use { zipFs ->
            val zipDir = zipFs.getPath("/dir")
            val zipSrc = zipDir.resolve(".part")
            val zipDst = zipDir.resolve("final.ukmsb")
            java.nio.file.Files.writeString(zipSrc, "zip-bytes")
            // Non-POSIX non-default FS must ALWAYS fail closed even if isWindowsOs=true.
            assertFailsWith<IOException> {
                publishDurablePath(
                    source = zipSrc,
                    target = zipDst,
                    replaceExisting = false,
                    directorySync = DEFAULT_PLATFORM_DIRECTORY_SYNC,
                    usingDefaultDirectorySync = true,
                    isWindowsOs = true,
                    fileStoreType = { "NTFS" },
                )
            }
        }

        // On Linux default FS, POSIX branch runs first; simulate Windows NTFS explicitly by wrapping
        // a Path whose FileSystem reports no "posix" view while delegating to default FS semantics,
        // or directly test the Windows NTFS helper via a custom non-POSIX default-checked helper:
        publishWindowsNtfsWriteThrough(
            source = srcNoReplace.toPath(),
            target = dstNoReplace.toPath(),
            replaceExisting = false,
            fileStoreType = { "NTFS" },
            windowsMove = { s, t, flags ->
                recordedFlags += flags
                java.nio.file.Files.move(s, t, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                1
            },
            windowsLastError = { 0 },
        )
        assertTrue(dstNoReplace.isFile && !srcNoReplace.exists())
        assertEquals(listOf(WIN_MOVEFILE_WRITE_THROUGH), recordedFlags)

        // Replace-existing sets both MOVEFILE_WRITE_THROUGH and MOVEFILE_REPLACE_EXISTING.
        val srcReplace = File(winDir, ".migration.partial").apply { writeText("receipt-v2") }
        val dstReplace = File(winDir, "migration-record.json").apply { writeText("receipt-v1") }
        publishWindowsNtfsWriteThrough(
            source = srcReplace.toPath(),
            target = dstReplace.toPath(),
            replaceExisting = true,
            fileStoreType = { "NTFS" },
            windowsMove = { s, t, flags ->
                recordedFlags += flags
                java.nio.file.Files.move(
                    s,
                    t,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
                1
            },
            windowsLastError = { 0 },
        )
        assertEquals("receipt-v2", dstReplace.readText())
        assertEquals(WIN_MOVEFILE_WRITE_THROUGH or WIN_MOVEFILE_REPLACE_EXISTING, recordedFlags.last())

        // MoveFileExW returning 0 fails closed with IOException.
        val srcFail = File(winDir, ".fail.partial").apply { writeText("fail") }
        val dstFail = File(winDir, "fail.ukmsb")
        val moveErr = assertFailsWith<IOException> {
            publishWindowsNtfsWriteThrough(
                source = srcFail.toPath(),
                target = dstFail.toPath(),
                replaceExisting = false,
                fileStoreType = { "NTFS" },
                windowsMove = { _, _, _ -> 0 },
                windowsLastError = { 5 }, // ERROR_ACCESS_DENIED
            )
        }
        assertTrue(moveErr.message.orEmpty().contains("error=5"))

        // Non-NTFS Windows drive (e.g., FAT32) fails closed without invoking MoveFileExW.
        var calledOnFat32 = false
        val fatErr = assertFailsWith<IOException> {
            publishWindowsNtfsWriteThrough(
                source = srcFail.toPath(),
                target = dstFail.toPath(),
                replaceExisting = false,
                fileStoreType = { "FAT32" },
                windowsMove = { _, _, _ -> calledOnFat32 = true; 1 },
                windowsLastError = { 0 },
            )
        }
        assertFalse(calledOnFat32)
        assertTrue(fatErr.message.orEmpty().contains("FAT32"))

        // Windows NTFS durable deletion opens the file with DELETE + dwShareMode=0 (exclusive) +
        // FILE_FLAG_DELETE_ON_CLOSE | FILE_FLAG_WRITE_THROUGH, closes the handle, verifies the path
        // is actually absent (refusing delete-pending handles), AND runs the NTFS journal barrier.
        val delTarget = File(winDir, "retained-old.ukmsb").apply { writeText("old-archive") }
        val deleteOps = mutableListOf<String>()
        val fakeHandle = com.sun.jna.Pointer.createConstant(0x1234L)
        val expectedDeleteFlags = WIN_FILE_ATTRIBUTE_NORMAL or WIN_FILE_FLAG_WRITE_THROUGH or WIN_FILE_FLAG_DELETE_ON_CLOSE
        deleteWindowsNtfsWriteThrough(
            target = delTarget.toPath(),
            fileStoreType = { "NTFS" },
            windowsDelete = object : WindowsExclusiveDeleteFile {
                override fun openExclusiveDeleteOnClose(
                    target: java.nio.file.Path,
                    desiredAccess: Int,
                    shareMode: Int,
                    creationDisposition: Int,
                    flagsAndAttributes: Int,
                ): com.sun.jna.Pointer {
                    assertEquals(WIN_DELETE_ACCESS, desiredAccess)
                    assertEquals(WIN_SHARE_EXCLUSIVE, shareMode)
                    assertEquals(WIN_OPEN_EXISTING, creationDisposition)
                    assertEquals(expectedDeleteFlags, flagsAndAttributes)
                    deleteOps += "CreateFileW:${target.fileName}:share=$shareMode"
                    return fakeHandle
                }

                override fun closeHandle(handle: com.sun.jna.Pointer): Int {
                    assertEquals(fakeHandle, handle)
                    deleteOps += "CloseHandle"
                    java.nio.file.Files.delete(delTarget.toPath())
                    return 1
                }
            },
            windowsMove = { s, t, flags ->
                deleteOps += "MoveFileExW:${flags}"
                java.nio.file.Files.move(
                    s,
                    t,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
                1
            },
            windowsLastError = { 0 },
        )
        assertFalse(delTarget.exists())
        assertEquals(
            listOf(
                "CreateFileW:retained-old.ukmsb:share=0",
                "CloseHandle",
                "MoveFileExW:${WIN_MOVEFILE_WRITE_THROUGH or WIN_MOVEFILE_REPLACE_EXISTING}",
            ),
            deleteOps,
        )

        // Sharing violation (INVALID_HANDLE_VALUE / ERROR_SHARING_VIOLATION=32) fails closed before barrier.
        val delFailTarget = File(winDir, "locked.ukmsb").apply { writeText("locked") }
        val shareErr = assertFailsWith<IOException> {
            deleteWindowsNtfsWriteThrough(
                target = delFailTarget.toPath(),
                fileStoreType = { "NTFS" },
                windowsDelete = object : WindowsExclusiveDeleteFile {
                    override fun openExclusiveDeleteOnClose(
                        target: java.nio.file.Path,
                        desiredAccess: Int,
                        shareMode: Int,
                        creationDisposition: Int,
                        flagsAndAttributes: Int,
                    ): com.sun.jna.Pointer = WIN_INVALID_HANDLE_VALUE
                    override fun closeHandle(handle: com.sun.jna.Pointer): Int = error("CloseHandle must not run on INVALID_HANDLE_VALUE")
                },
                windowsMove = { _, _, _ -> error("Barrier must not run after exclusive open failure") },
                windowsLastError = { 32 },
            )
        }
        assertTrue(shareErr.message.orEmpty().contains("error=32"))
        assertTrue(delFailTarget.isFile)

        // CloseHandle returning 0 fails closed before barrier.
        val closeFailTarget = File(winDir, "close-fail.ukmsb").apply { writeText("cf") }
        val closeErr = assertFailsWith<IOException> {
            deleteWindowsNtfsWriteThrough(
                target = closeFailTarget.toPath(),
                fileStoreType = { "NTFS" },
                windowsDelete = object : WindowsExclusiveDeleteFile {
                    override fun openExclusiveDeleteOnClose(
                        target: java.nio.file.Path,
                        desiredAccess: Int,
                        shareMode: Int,
                        creationDisposition: Int,
                        flagsAndAttributes: Int,
                    ): com.sun.jna.Pointer = fakeHandle
                    override fun closeHandle(handle: com.sun.jna.Pointer): Int = 0
                },
                windowsMove = { _, _, _ -> error("Barrier must not run after CloseHandle failure") },
                windowsLastError = { 6 },
            )
        }
        assertTrue(closeErr.message.orEmpty().contains("error=6"))

        // If target still exists after CloseHandle (delete-pending / unremoved), fail closed before barrier!
        val stillPresentTarget = File(winDir, "still-present.ukmsb").apply { writeText("sp") }
        assertFailsWith<IOException> {
            deleteWindowsNtfsWriteThrough(
                target = stillPresentTarget.toPath(),
                fileStoreType = { "NTFS" },
                windowsDelete = object : WindowsExclusiveDeleteFile {
                    override fun openExclusiveDeleteOnClose(
                        target: java.nio.file.Path,
                        desiredAccess: Int,
                        shareMode: Int,
                        creationDisposition: Int,
                        flagsAndAttributes: Int,
                    ): com.sun.jna.Pointer = fakeHandle
                    override fun closeHandle(handle: com.sun.jna.Pointer): Int = 1 // deliberately does NOT remove file
                },
                windowsMove = { _, _, _ -> error("Barrier must not run if file still exists") },
                windowsLastError = { 0 },
            )
        }
        assertTrue(stillPresentTarget.isFile)

        // Post-close check where existence is indeterminate (Files.notExists returns false even though
        // Files.exists would also return false on an I/O/permission error) fails closed BEFORE barrier (#54).
        val indeterminateTarget = File(winDir, "indeterminate.ukmsb").apply { writeText("indet") }
        assertFailsWith<IOException> {
            deleteWindowsNtfsWriteThrough(
                target = indeterminateTarget.toPath(),
                fileStoreType = { "NTFS" },
                windowsDelete = object : WindowsExclusiveDeleteFile {
                    override fun openExclusiveDeleteOnClose(
                        target: java.nio.file.Path,
                        desiredAccess: Int,
                        shareMode: Int,
                        creationDisposition: Int,
                        flagsAndAttributes: Int,
                    ): com.sun.jna.Pointer = fakeHandle
                    override fun closeHandle(handle: com.sun.jna.Pointer): Int {
                        java.nio.file.Files.delete(indeterminateTarget.toPath())
                        return 1
                    }
                },
                windowsMove = { _, _, _ -> error("Barrier must not run when absence is indeterminate") },
                windowsLastError = { 0 },
                confirmAbsent = { false },
            )
        }

        // Failed barrier fails closed with IOException.
        val barrierFailTarget = File(winDir, "barrier-fail.ukmsb").apply { writeText("b") }
        val barrierErr = assertFailsWith<IOException> {
            deleteWindowsNtfsWriteThrough(
                target = barrierFailTarget.toPath(),
                fileStoreType = { "NTFS" },
                windowsDelete = object : WindowsExclusiveDeleteFile {
                    override fun openExclusiveDeleteOnClose(
                        target: java.nio.file.Path,
                        desiredAccess: Int,
                        shareMode: Int,
                        creationDisposition: Int,
                        flagsAndAttributes: Int,
                    ): com.sun.jna.Pointer = fakeHandle
                    override fun closeHandle(handle: com.sun.jna.Pointer): Int {
                        java.nio.file.Files.delete(barrierFailTarget.toPath())
                        return 1
                    }
                },
                windowsMove = { _, _, _ -> 0 },
                windowsLastError = { 19 },
            )
        }
        assertTrue(barrierErr.message.orEmpty().contains("error=19"))

        // Non-NTFS deletion fails closed without touching the target file.
        val fatDelTarget = File(winDir, "fat32.ukmsb").apply { writeText("keep") }
        assertFailsWith<IOException> {
            deleteWindowsNtfsWriteThrough(
                target = fatDelTarget.toPath(),
                fileStoreType = { "FAT32" },
                windowsDelete = object : WindowsExclusiveDeleteFile {
                    override fun openExclusiveDeleteOnClose(
                        target: java.nio.file.Path,
                        desiredAccess: Int,
                        shareMode: Int,
                        creationDisposition: Int,
                        flagsAndAttributes: Int,
                    ): com.sun.jna.Pointer = error("Must not delete on FAT32")
                    override fun closeHandle(handle: com.sun.jna.Pointer): Int = error("Must not close on FAT32")
                },
                windowsMove = { _, _, _ -> error("Must not barrier on FAT32") },
                windowsLastError = { 0 },
            )
        }
        assertTrue(fatDelTarget.isFile)
    }
}
