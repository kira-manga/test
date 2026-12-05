package com.ukkera.pos.app.gateway.setup

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.app.setup.LocalSetupMasterBackupOutcome
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalMasterStateCapture
import com.ukkera.pos.database.LocalOriginalInstallationSetup
import com.ukkera.pos.recovery.store.FileMasterRestoreTarget
import com.ukkera.pos.recovery.store.FileMasterStateSnapshot
import com.ukkera.pos.recovery.store.JcaAesGcmMasterBackupKeyCustody
import com.ukkera.pos.recovery.store.JcaSqliteHeldCandidateMigrationRunner
import com.ukkera.pos.recovery.store.MasterBackupOutcome
import com.ukkera.pos.recovery.store.MasterBackupTrigger
import com.ukkera.pos.recovery.store.MasterRestoreMigrationRecordV1
import com.ukkera.pos.recovery.store.MasterRestoreRefusal
import com.ukkera.pos.recovery.store.MasterRoomSchemaMigrationRegistry
import com.ukkera.pos.recovery.store.MasterStateBackupService
import com.ukkera.pos.recovery.store.MasterStateSnapshotSource
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalBranchInstallationDefinitionV2
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalMasterLifecycleAction
import com.ukkera.pos.security.LocalMasterLifecycleIntent
import com.ukkera.pos.security.LocalMasterLifecycleRequest
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.NativeHistoryOwnedSqlV2
import com.ukkera.pos.security.NativeHistoryTableV2
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Production composition tests for #54 and #206 exercising [JcaLocalSetupMasterBackups] (the
 * default Android and desktop backup composition) wired through [LocalSetupCoordinator.restoreMasterBackup]
 * on real generated Room 10 and Room 7 Master databases.
 */
class JcaLocalSetupMasterBackupsProductionTest {
    private val root = Files.createTempDirectory("ukkera-setup-backup-prod-54-206").toFile()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @AfterTest fun cleanup() { root.deleteRecursively() }

    private fun coordinates(): SelfOwnedAllocationCoordinatesV1 = SelfOwnedAllocationCoordinatesV1(
        allocationId = DomainId.random(),
        scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random()),
        installationId = DomainId.random(),
        assignmentId = DomainId.random(),
        deviceId = DomainId.random(),
        storageInstanceId = DomainId.random(),
        storageKeyId = DomainId.random(),
        pepperKeyId = DomainId.random(),
        targetSigningKeyId = DomainId.random(),
        firstActorId = DomainId.random(),
    )

    private fun schemaExportFile(version: Int): File {
        val candidates = listOf(
            File("../../core/database/schemas/com.ukkera.pos.database.MasterRoomDatabase/$version.json"),
            File("apps/pos/core/database/schemas/com.ukkera.pos.database.MasterRoomDatabase/$version.json"),
        )
        return candidates.map { it.canonicalFile }.firstOrNull { it.isFile }
            ?: error("Unable to locate MasterRoomDatabase schema export $version.json")
    }

    private fun createGeneratedRoomDatabase(
        file: File,
        schemaVersion: Int,
        scope: BranchScope,
        committedOperationId: DomainId,
        note: String,
    ) {
        val schemaJson = Json.parseToJsonElement(schemaExportFile(schemaVersion).readText()).jsonObject
        val databaseObj = schemaJson.getValue("database").jsonObject
        val entities = databaseObj.getValue("entities").jsonArray
        val setupQueries = databaseObj.getValue("setupQueries").jsonArray
        val scopeKey = "${scope.organizationId.value}/${scope.companyId.value}/${scope.branchId.value}"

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
                exec(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", tableName))
                entity["indices"]?.jsonArray?.forEach { idxEl ->
                    exec(idxEl.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", tableName))
                }
            }
            for (q in setupQueries) exec(q.jsonPrimitive.content)
            val payloadBytes = "committed-order-$note".encodeToByteArray()
            conn.prepare(
                "INSERT INTO branch_authority(scope, assignmentId, deviceId, epoch, revision, sequence, journalHash, writable, recoveryJson) " +
                    "VALUES (?, ?, ?, 1, 1, 1, ?, 1, ?)",
            ).use { st ->
                st.bindText(1, scopeKey)
                st.bindText(2, DomainId.random().value)
                st.bindText(3, DomainId.random().value)
                st.bindText(4, sha256("j-$note".encodeToByteArray()).value)
                st.bindText(5, """{"note":"$note"}""")
                st.step()
            }
            conn.prepare(
                "INSERT INTO operation_result(scope, operationId, actorId, command, commandVersion, digest, outcome, result, resultHash, sequence, epoch, committedAt, authenticationId, policyRevision) " +
                    "VALUES (?, ?, ?, 'sale.commit', 1, ?, 'COMMITTED', ?, ?, 1, 1, '2026-12-03T00:00:00Z', ?, 1)",
            ).use { st ->
                st.bindText(1, scopeKey)
                st.bindText(2, committedOperationId.value)
                st.bindText(3, DomainId.random().value)
                st.bindText(4, sha256("d-$note".encodeToByteArray()).value)
                st.bindBlob(5, payloadBytes)
                st.bindText(6, sha256(payloadBytes).value)
                st.bindText(7, DomainId.random().value)
                st.step()
            }
            for ((_, guard) in NativeHistoryOwnedSqlV2.persistentGuards) {
                if (guard.table in createdTables) exec(requireNotNull(guard.sql))
            }
            exec("PRAGMA user_version = $schemaVersion")
        }
    }

    private fun seedBackupInProductionVault(
        backups: JcaLocalSetupMasterBackups,
        coords: SelfOwnedAllocationCoordinatesV1,
        sourceDb: File,
    ): DomainId = runBlocking {
        val (schemaVersion, roomIdentity) = FileMasterStateSnapshot.readSchema(sourceDb)
        val master = object : LocalSetupMaster {
            override val mode: StateFlow<LocalMasterLifecycleMode> = MutableStateFlow(LocalMasterLifecycleMode.OPERATIONAL)
            override suspend fun permitsFirstClientEnrollment(): Boolean = false
            override suspend fun prepareOriginalDefinition(account: LocalAccountProvisioning, authorityEpoch: Revision): LocalBranchInstallationSnapshotV2 = error("unused")
            override suspend fun installOriginal(definition: LocalBranchInstallationDefinitionV2, headLogin: String, headSecret: CharArray, employeePassword: CharArray): LocalMasterInstallationOutcome = error("unused")
            override suspend fun resumeOriginalAcknowledgement(): LocalMasterInstallationOutcome = error("unused")
            override suspend fun readOriginalSetup(): LocalOriginalInstallationSetup = error("unused")
            override suspend fun captureFullStateSnapshot(destinationPath: String): LocalMasterStateCapture {
                sourceDb.copyTo(File(destinationPath), overwrite = true)
                return LocalMasterStateCapture(
                    scope = coords.scope,
                    installationId = coords.installationId,
                    schemaVersion = schemaVersion,
                    roomIdentityHash = roomIdentity,
                    historyGeneration = 1L,
                    historyRecordDigest = sha256("hist-1".encodeToByteArray()),
                )
            }
            override fun denyNewWork() = Unit
            override suspend fun quiesceAndClose(): Boolean = true
        }
        val service = MasterStateBackupService(
            configuration = backups.configuration,
            source = MasterStateSnapshotSource { backups.capture(master) },
            custody = backups.keys,
            vault = backups.vault,
            authority = { _, _, _ -> false },
        )
        assertIs<MasterBackupOutcome.Created>(service.createBackup(MasterBackupTrigger.ON_DEMAND)).entry.backupId
    }

    private fun runCoordinatorRestore(
        backups: JcaLocalSetupMasterBackups,
        coords: SelfOwnedAllocationCoordinatesV1,
        backupId: DomainId,
    ): LocalSetupCoordinator {
        val launchStorage = object : LocalMasterLaunchStorage {
            private var bytes: ByteArray? = null
            override fun read(): ByteArray? = bytes?.copyOf()
            override fun replaceAndForce(bytes: ByteArray) { this.bytes = bytes.copyOf() }
        }
        val launchRecord = LocalMasterLaunchRecord(launchStorage)
        val stopIntentStorage = object : LocalMasterLifecycleIntentStorage {
            private var bytes: ByteArray? = null
            override fun read(): ByteArray? = bytes?.copyOf()
            override fun readInterruptedWrite(): ByteArray? = null
            override fun commitRecovered(bytes: ByteArray) { this.bytes = bytes.copyOf() }
            override fun replaceAndForce(bytes: ByteArray) { this.bytes = bytes.copyOf() }
            override fun clearAndForce() { this.bytes = null }
        }
        val stopBindingStore = LocalMasterLifecycleIntentStore(stopIntentStorage)
        stopBindingStore.retain(
            LocalMasterLifecycleIntent.create(
                coords,
                LocalMasterLifecycleRequest(DomainId.random(), LocalMasterLifecycleAction.STOP),
            ),
        )
        launchRecord.retainStop()

        val services = object : LocalSetupNativeServices {
            override val masterBackups: LocalSetupMasterBackups = backups
            override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult =
                LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult =
                SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult =
                LocalSetupMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
            override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
                LocalMasterInstallationReceiptOpenResult.Unresolved
            override suspend fun connectClient(master: LocalSetupMaster, action: com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction): LocalSetupClient? = null
            override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean = false
            override fun publishClient(owner: Any, client: LocalSetupClient) = Unit
            override fun withdrawClient(owner: Any) = Unit
        }
        val execution = object : LocalSetupExecution {
            override val dispatcher = Dispatchers.Unconfined
            override fun elapsedMillis(): Long = 0L
            override fun startWatching(tick: () -> Unit) = Unit
            override fun stopWatching() = Unit
        }
        val noopIntents = object : LocalSetupIntentStorage {
            override fun names(): List<String> = emptyList()
            override fun read(name: String): ByteArray = error("unused")
            override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) = error("unused")
            override fun verify() = Unit
        }
        val coordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(noopIntents),
            launchRecord = launchRecord,
            execution = execution,
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
            stopBindingIntents = stopBindingStore,
        )
        coordinator.reopenRetainedMaster()
        assertEquals(LocalSetupPhase.CHOOSE_ROUTE, coordinator.state.value.phase)
        coordinator.restoreMasterBackup(backupId)
        val deadline = System.currentTimeMillis() + 10_000L
        while (coordinator.state.value.work != null && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        return coordinator
    }

    @Test
    fun productionDefaultJcaBackupsRestoreCurrentRoom10BackupThroughCoordinator() {
        val coords = coordinates()
        val committedOpId = DomainId.random()
        val liveDbV10 = File(root, "prod-r10/live.db")
        createGeneratedRoomDatabase(liveDbV10, 10, coords.scope, committedOpId, "prod-room10")

        val restoreDir = File(root, "prod-r10/restore")
        val backups = JcaLocalSetupMasterBackups(
            keys = JcaAesGcmMasterBackupKeyCustody("prod-key-v1") { key },
            archiveDirectory = File(root, "prod-r10/archives"),
            captureDirectory = File(root, "prod-r10/capture"),
            restoreDirectory = restoreDir,
        )
        val backupId = seedBackupInProductionVault(backups, coords, liveDbV10)
        val coordinator = runCoordinatorRestore(backups, coords, backupId)
        try {
            val view = assertNotNull(coordinator.state.value.masterBackups)
            assertEquals(LocalSetupMasterBackupOutcome.RESTORE_HELD, view.outcome, "Expected RESTORE_HELD, got ${view.outcome} (${view.reason})")
            assertEquals(backupId, view.outcomeBackupId)

            val candidateDb = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.DATABASE}")
            val heldJson = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.HELD}")
            val migrationJson = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}")
            assertTrue(candidateDb.isFile)
            assertTrue(heldJson.isFile)
            assertTrue(migrationJson.isFile)
            val record = Json.decodeFromString(MasterRestoreMigrationRecordV1.serializer(), migrationJson.readText())
            assertEquals("HELD_NOT_ADMITTED", record.state)
            assertFalse(record.writerAuthorityGranted)
            assertEquals(10, record.fromSchemaVersion)
            assertEquals(10, record.toSchemaVersion)
            assertEquals(MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY, record.migratedRoomIdentityHash)

            BundledSQLiteDriver().open(candidateDb.absolutePath, SQLITE_OPEN_READONLY).use { conn ->
                val payload = conn.prepare("SELECT result FROM operation_result WHERE operationId = ?").use { st ->
                    st.bindText(1, committedOpId.value)
                    assertTrue(st.step())
                    st.getBlob(0).decodeToString()
                }
                assertEquals("committed-order-prod-room10", payload)
            }
        } finally {
            coordinator.requestRetirement(intentional = false)
        }
    }

    @Test
    fun productionCoordinatorMigratesGeneratedRoom7BackupToRoom10AndRecordsReceipt() {
        val coords = coordinates()
        val committedOpId = DomainId.random()
        val liveDbV7 = File(root, "prod-r7/live.db")
        createGeneratedRoomDatabase(liveDbV7, 7, coords.scope, committedOpId, "prod-room7-to-10")

        val restoreDir = File(root, "prod-r7/restore")
        val backups = JcaLocalSetupMasterBackups(
            keys = JcaAesGcmMasterBackupKeyCustody("prod-key-v1") { key },
            archiveDirectory = File(root, "prod-r7/archives"),
            captureDirectory = File(root, "prod-r7/capture"),
            restoreDirectory = restoreDir,
        )
        val backupId = seedBackupInProductionVault(backups, coords, liveDbV7)
        val coordinator = runCoordinatorRestore(backups, coords, backupId)
        try {
            val view = assertNotNull(coordinator.state.value.masterBackups)
            assertEquals(LocalSetupMasterBackupOutcome.RESTORE_HELD, view.outcome, "Expected RESTORE_HELD, got ${view.outcome} (${view.reason})")

            val candidateDb = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${FileMasterRestoreTarget.DATABASE}")
            val migrationJson = File(restoreDir, "${FileMasterRestoreTarget.CANDIDATE}/${JcaSqliteHeldCandidateMigrationRunner.MIGRATION_RECORD_FILE}")
            assertTrue(migrationJson.isFile)
            val record = Json.decodeFromString(MasterRestoreMigrationRecordV1.serializer(), migrationJson.readText())
            assertEquals(7, record.fromSchemaVersion)
            assertEquals(10, record.toSchemaVersion)
            assertFalse(record.writerAuthorityGranted)
            assertEquals(MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY, record.migratedRoomIdentityHash)

            BundledSQLiteDriver().open(candidateDb.absolutePath, SQLITE_OPEN_READONLY).use { conn ->
                assertEquals("ok", conn.prepare("PRAGMA integrity_check").use { it.step(); it.getText(0) })
                assertEquals(10L, conn.prepare("PRAGMA main.user_version").use { it.step(); it.getLong(0) })
                assertEquals(
                    MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY,
                    conn.prepare("SELECT identity_hash FROM room_master_table WHERE id=42").use { it.step(); it.getText(0) },
                )
                val tables = buildSet {
                    conn.prepare("SELECT name FROM main.sqlite_master WHERE type='table'").use { st ->
                        while (st.step()) add(st.getText(0))
                    }
                }
                for (table in NativeHistoryTableV2.entries) {
                    assertTrue(table.sqlName in tables, "Missing table ${table.sqlName}")
                }
                val payload = conn.prepare("SELECT result FROM operation_result WHERE operationId = ?").use { st ->
                    st.bindText(1, committedOpId.value)
                    assertTrue(st.step())
                    st.getBlob(0).decodeToString()
                }
                assertEquals("committed-order-prod-room7-to-10", payload)
            }
        } finally {
            coordinator.requestRetirement(intentional = false)
        }
    }

    @Test
    fun productionCoordinatorRefusesCrossBranchBackupBeforeStaging() {
        val backupCoords = coordinates()
        val otherBranchCoords = coordinates()
        val liveDb = File(root, "prod-cross/live.db")
        createGeneratedRoomDatabase(liveDb, 10, backupCoords.scope, DomainId.random(), "cross-branch")

        val restoreDir = File(root, "prod-cross/restore")
        val backups = JcaLocalSetupMasterBackups(
            keys = JcaAesGcmMasterBackupKeyCustody("prod-key-v1") { key },
            archiveDirectory = File(root, "prod-cross/archives"),
            captureDirectory = File(root, "prod-cross/capture"),
            restoreDirectory = restoreDir,
        )
        val backupId = seedBackupInProductionVault(backups, backupCoords, liveDb)
        val coordinator = runCoordinatorRestore(backups, otherBranchCoords, backupId)
        try {
            val view = assertNotNull(coordinator.state.value.masterBackups)
            assertEquals(LocalSetupMasterBackupOutcome.RESTORE_REFUSED, view.outcome)
            assertEquals(MasterRestoreRefusal.APPROVAL_REQUIRED.name, view.reason)
            assertFalse(File(restoreDir, FileMasterRestoreTarget.CANDIDATE).exists())
        } finally {
            coordinator.requestRetirement(intentional = false)
        }
    }
}
