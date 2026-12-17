@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.ukkera.pos.app.gateway.setup

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import androidx.sqlite.execSQL
import com.ukkera.pos.database.CompactedArchiveSegmentV1
import com.ukkera.pos.database.DeterministicBlockCodecV1
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LocalMasterStateCapture
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.store.IosFileMasterRestoreTarget
import com.ukkera.pos.recovery.store.IosKeychainMasterBackupKeyCustody
import com.ukkera.pos.recovery.store.IosSqliteHeldCandidateMigrationRunner
import com.ukkera.pos.recovery.store.MasterBackupOutcome
import com.ukkera.pos.recovery.store.MasterMigrationExecutionResult
import com.ukkera.pos.recovery.store.MasterRestoreApproval
import com.ukkera.pos.recovery.store.MasterRestoreAuthority
import com.ukkera.pos.recovery.store.MasterRestoreMigrationException
import com.ukkera.pos.recovery.store.MasterRestoreMigrationRecordV1
import com.ukkera.pos.recovery.store.MasterRestoreOutcome
import com.ukkera.pos.recovery.store.MasterRestoreRefusal
import com.ukkera.pos.recovery.store.MasterRestoreTargetCondition
import com.ukkera.pos.recovery.store.MasterStateBackupConfiguration
import com.ukkera.pos.recovery.store.MasterStateBackupService
import com.ukkera.pos.recovery.store.MasterStateSnapshotSource
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2
import com.ukkera.pos.security.NativeHistoryTableV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey

class IosMasterBackupsAndCompactionNativeTest {
    private fun assertExcludedFromBackup(path: String) = memScoped {
        val url = NSURL.fileURLWithPath(path)
        val valueVar = alloc<ObjCObjectVar<Any?>>()
        val err = alloc<ObjCObjectVar<NSError?>>()
        assertTrue(
            url.getResourceValue(valueVar.ptr, forKey = NSURLIsExcludedFromBackupKey, error = err.ptr),
            "Failed to read NSURLIsExcludedFromBackupKey on $path: ${err.value?.localizedDescription}",
        )
        assertEquals(
            true,
            (valueVar.value as? NSNumber)?.boolValue,
            "Expected NSURLIsExcludedFromBackupKey=true on $path",
        )
    }

    private fun createSyntheticRoom10Database(path: String, room10Identity: String, extraPayloadBytes: Int) {
        BundledSQLiteDriver().open(path, SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE).use { conn ->
            conn.execSQL("PRAGMA user_version = 10")
            conn.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            conn.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '$room10Identity')")
            // Populate every required Room 10 history table, column, and index verified by validateIosRoom10Schema.
            for (table in NativeHistoryTableV2.entries) {
                val cols = NativeHistoryPhysicalReadProfileV2.columns(table)
                val pk = table.keyColumns
                val colDefs = cols.joinToString(", ") { c ->
                    val notNull = if (c.nullable) "" else " NOT NULL"
                    val inlinePk = if (pk.size == 1 && pk[0] == c.name) " PRIMARY KEY" else ""
                    "`${c.name}` ${c.type.name}$notNull$inlinePk"
                }
                val compositePk = if (pk.size > 1) {
                    ", PRIMARY KEY(" + pk.joinToString(", ") { "`$it`" } + ")"
                } else ""
                conn.execSQL("CREATE TABLE IF NOT EXISTS `${table.sqlName}` ($colDefs$compositePk)")
                for (index in NativeHistoryPhysicalReadProfileV2.indices(table)) {
                    val unique = if (index.unique) "UNIQUE " else ""
                    val idxCols = index.columns.joinToString(", ") { "`$it`" }
                    conn.execSQL("CREATE ${unique}INDEX IF NOT EXISTS `${index.name}` ON `${table.sqlName}` ($idxCols)")
                }
            }
            if (extraPayloadBytes > 0) {
                conn.execSQL("CREATE TABLE IF NOT EXISTS synthetic_bulk (id INTEGER PRIMARY KEY, chunk TEXT NOT NULL)")
                val chunk = "A".repeat(16 * 1024)
                val rows = (extraPayloadBytes / chunk.length).coerceAtLeast(1)
                for (i in 1..rows) {
                    conn.execSQL("INSERT INTO synthetic_bulk (id, chunk) VALUES ($i, '$chunk')")
                }
            }
        }
    }

    @Test
    fun iosMasterBackupsMultiChunkKeyLossMigrationRecoveryAndCompactedArchiveCustody() = runBlocking {
        val base = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-backup-test-${DomainId.random().value}"
        val slot = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.TRAINING, LocalTrainingCompositionSlot.TRAINING_2)
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val installationId = DomainId.random()
        val room10Identity = IosSqliteHeldCandidateMigrationRunner.ROOM_10_IDENTITY
        val historyDigest = PayloadDigest(sha256("ios-test-history-${installationId.value}".encodeToByteArray()).value)

        val keys = IosKeychainMasterBackupKeyCustody.openOrCreate(
            namespace = slot,
            purpose = "ios-backup-test-${DomainId.random().value.take(10)}",
            keyIdFilePath = "$base/backup-key.id",
            appIdGroup = null,
        )
        val wrongKeys = IosKeychainMasterBackupKeyCustody.openOrCreate(
            namespace = slot,
            purpose = "ios-backup-wrong-${DomainId.random().value.take(10)}",
            keyIdFilePath = "$base/wrong-key.id",
            appIdGroup = null,
        )
        try {
            // Use default 1 MiB chunk configuration and a >400 KiB snapshot (>256 KiB!) to prove
            // the 4 MiB backup-chunk API works cleanly while IosSelfOwnedStorageKey.seal stays 256 KiB.
            val backups = IosLocalSetupMasterBackups(
                keys = keys,
                archiveDirectoryPath = "$base/archives",
                captureDirectoryPath = "$base/capture",
                restoreDirectoryPath = "$base/restore",
                configuration = MasterStateBackupConfiguration(chunkBytes = 1024 * 1024),
            )
            val syntheticMaster = object : LocalSetupMaster {
                override val mode: StateFlow<LocalMasterLifecycleMode> =
                    MutableStateFlow(LocalMasterLifecycleMode.OPERATIONAL)
                override suspend fun permitsFirstClientEnrollment(): Boolean = false
                override suspend fun prepareOriginalDefinition(
                    account: com.ukkera.pos.security.LocalAccountProvisioning,
                    authorityEpoch: Revision,
                ) = error("unused")
                override suspend fun installOriginal(
                    definition: com.ukkera.pos.security.LocalBranchInstallationDefinitionV2,
                    headLogin: String,
                    headSecret: CharArray,
                    employeePassword: CharArray,
                ) = error("unused")
                override suspend fun resumeOriginalAcknowledgement() = error("unused")
                override suspend fun readOriginalSetup() = error("unused")
                override fun denyNewWork() = Unit
                override suspend fun quiesceAndClose(): Boolean = true
                override suspend fun captureFullStateSnapshot(destinationPath: String): LocalMasterStateCapture {
                    createSyntheticRoom10Database(destinationPath, room10Identity, extraPayloadBytes = 420 * 1024)
                    return LocalMasterStateCapture(
                        scope = scope,
                        installationId = installationId,
                        schemaVersion = 10,
                        roomIdentityHash = room10Identity,
                        historyGeneration = 4L,
                        historyRecordDigest = historyDigest,
                    )
                }
            }

            val approvalId = DomainId.random()
            val nowEpochMillis = 1_765_000_000_000L
            val service = MasterStateBackupService(
                configuration = backups.configuration,
                source = MasterStateSnapshotSource { backups.capture(syntheticMaster) },
                custody = backups.keys,
                vault = backups.vault,
                authority = MasterRestoreAuthority { approval, _, inst ->
                    approval.approvalId == approvalId && inst == installationId
                },
                clock = { nowEpochMillis },
            )

            // 1. Create encrypted >256 KiB backup, verify intact chain, and assert backup exclusion.
            val created = assertIs<MasterBackupOutcome.Created>(service.createBackup())
            assertEquals(10, created.entry.schemaVersion)
            assertTrue(created.entry.snapshotBytes > 256L * 1024L, "Expected >256 KiB snapshot")
            assertExcludedFromBackup("$base/archives")
            assertExcludedFromBackup("$base/archives/${created.entry.backupId.value}.ukmsb")
            val verified = service.verifyChain()
            assertTrue(verified.intact, "Encrypted iOS backup chain must verify intact")
            assertEquals(1, verified.entries.size)

            // 2. Key-loss / mismatched key MUST fail closed during chain verification.
            val wrongService = MasterStateBackupService(
                configuration = backups.configuration,
                source = MasterStateSnapshotSource { backups.capture(syntheticMaster) },
                custody = wrongKeys,
                vault = backups.vault,
                authority = MasterRestoreAuthority { _, _, _ -> false },
                clock = { nowEpochMillis },
            )
            assertFalse(wrongService.verifyChain().intact, "Wrong Keychain key must fail chain verification")

            // 3. Restore target ABANDONED_STAGE -> QUARANTINED -> FRESH/restore transitions.
            val restoreTarget = assertIs<IosFileMasterRestoreTarget>(backups.restoreTarget)
            assertEquals(MasterRestoreTargetCondition.FRESH, restoreTarget.condition())
            val abandonedStage = restoreTarget.beginStage(DomainId.random())
            abandonedStage.append("partial".encodeToByteArray())
            // Leave stage non-empty -> abort must NOT delete non-empty stage.
            abandonedStage.abort()
            assertEquals(MasterRestoreTargetCondition.ABANDONED_STAGE, restoreTarget.condition())
            val moved = restoreTarget.quarantineAbandonedStages()
            assertEquals(1, moved.size)
            assertEquals(MasterRestoreTargetCondition.QUARANTINED, restoreTarget.condition())

            // 4. Verified restore into isolated restore target produces HELD candidate (never live).
            val restored = assertIs<MasterRestoreOutcome.Held>(
                service.restore(
                    backupId = created.entry.backupId,
                    approval = MasterRestoreApproval(approvalId, installationId),
                    target = restoreTarget,
                ),
            )
            assertEquals(created.entry.backupId, restored.backupId)
            assertEquals(installationId, restored.installationId)
            assertEquals(MasterRestoreTargetCondition.OCCUPIED, restoreTarget.condition())
            assertNotNull(restoreTarget.readUnreceiptedHeldCandidateRecord())
            assertExcludedFromBackup("$base/restore/${IosFileMasterRestoreTarget.CANDIDATE}")

            // 5. Interrupted migration receipt recovery validates Room 10 schema & publishes migration-record.json.
            val runner = assertIs<IosSqliteHeldCandidateMigrationRunner>(backups.migrationRunner)
            assertFalse(runner.supportsMigration(9, 10))
            assertTrue(runner.supportsMigration(10, 10))
            val unsupportedEx = assertFailsWith<MasterRestoreMigrationException> {
                runner.migrateHeldCandidate(
                    fromSchemaVersion = 9,
                    toSchemaVersion = 10,
                    recordWriter = { ByteArray(0) },
                    buildRecord = { error("should not build") },
                )
            }
            assertEquals(MasterRestoreRefusal.SCHEMA_UNSUPPORTED, unsupportedEx.reason)

            val json = Json { encodeDefaults = true; ignoreUnknownKeys = false }
            val anchorDigest = sha256("anchor-${created.entry.backupId.value}".encodeToByteArray()).value
            val recoveredRecord = runner.recoverInterruptedMigrationReceipt(
                expectedSourceBackupId = created.entry.backupId,
                expectedApprovalId = approvalId,
                expectedAnchorDigestSha256 = anchorDigest,
                expectedRestoredSha256BeforeMigration = restored.restoredSha256,
                expectedPreservedPriorBackupId = null,
                enforcePreservedPriorBackupId = true,
                fromSchemaVersion = 10,
                toSchemaVersion = 10,
                recordReader = { bytes -> json.decodeFromString(MasterRestoreMigrationRecordV1.serializer(), bytes.decodeToString()) },
                recordWriter = { rec -> json.encodeToString(MasterRestoreMigrationRecordV1.serializer(), rec).encodeToByteArray() },
                buildRecord = { exec: MasterMigrationExecutionResult ->
                    MasterRestoreMigrationRecordV1(
                        version = 1,
                        state = "HELD_NOT_ADMITTED",
                        writerAuthorityGranted = false,
                        sourceBackupId = created.entry.backupId.value,
                        preservedPriorBackupId = null,
                        approvalId = approvalId.value,
                        anchorDigestSha256 = anchorDigest,
                        fromSchemaVersion = 10,
                        toSchemaVersion = exec.targetSchemaVersion,
                        restoredSha256BeforeMigration = restored.restoredSha256,
                        restoredSha256AfterMigration = exec.migratedSha256,
                        migratedRoomIdentityHash = exec.migratedRoomIdentityHash,
                        recordedAtEpochMillis = nowEpochMillis,
                    )
                },
            )
            assertEquals(restored.restoredSha256, recoveredRecord.restoredSha256AfterMigration)
            assertEquals(null, restoreTarget.readUnreceiptedHeldCandidateRecord())

            // Re-running recovery once receipt is published must fail closed with TARGET_OCCUPIED.
            val occupiedEx = assertFailsWith<MasterRestoreMigrationException> {
                runner.recoverInterruptedMigrationReceipt(
                    expectedSourceBackupId = created.entry.backupId,
                    expectedApprovalId = approvalId,
                    expectedAnchorDigestSha256 = anchorDigest,
                    expectedRestoredSha256BeforeMigration = restored.restoredSha256,
                    expectedPreservedPriorBackupId = null,
                    enforcePreservedPriorBackupId = true,
                    fromSchemaVersion = 10,
                    toSchemaVersion = 10,
                    recordReader = { bytes -> json.decodeFromString(MasterRestoreMigrationRecordV1.serializer(), bytes.decodeToString()) },
                    recordWriter = { rec -> json.encodeToString(MasterRestoreMigrationRecordV1.serializer(), rec).encodeToByteArray() },
                    buildRecord = { error("should not rebuild") },
                )
            }
            assertEquals(MasterRestoreRefusal.TARGET_OCCUPIED, occupiedEx.reason)

            // 6. Compacted archive custody persists, verifies, marks backup-excluded, and tracks highestArchivedSequence.
            val custody = assertNotNull(backups.compactedArchives)
            val authority = AuthorityIdentity(DomainId.random(), DomainId.random(), Revision(1L))
            val rawPayload = """[{"seq":1},{"seq":50}]""".encodeToByteArray()
            val compressed = DeterministicBlockCodecV1.compress(rawPayload)
            val compressedHex = compressed.joinToString("") { byte ->
                val v = byte.toInt() and 0xff
                val hi = "0123456789abcdef"[v ushr 4]
                val lo = "0123456789abcdef"[v and 0x0f]
                "$hi$lo"
            }
            val segment = CompactedArchiveSegmentV1(
                scope = "${scope.organizationId.value}/${scope.companyId.value}/${scope.branchId.value}",
                authority = authority,
                firstSequence = 1L,
                lastSequence = 50L,
                firstPreviousJournalHash = "0".repeat(64),
                lastJournalHash = sha256("ios-seg-tail".encodeToByteArray()).value,
                rawPayloadBytes = rawPayload.size,
                compressedPayloadHex = compressedHex,
                rawPayloadSha256 = sha256(rawPayload).value,
                compressedPayloadSha256 = sha256(compressed).value,
                tombstones = emptyList(),
                fragmentRowCount = 0,
            )
            assertTrue(custody.persist(installationId, segment))
            assertEquals(50L, custody.highestArchivedSequence(installationId, 1L))
            assertExcludedFromBackup("$base/archives/compacted-segments")
        } finally {
            keys.close()
            wrongKeys.close()
            NSFileManager.defaultManager.removeItemAtPath(base, error = null)
        }
    }

    @Test
    fun iosLocalSetupNativeServicesExposesCompositionIsolatedMasterBackups() {
        val base = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-backup-svc-${DomainId.random().value}"
        val expected = com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2(
            bundleIdentifier = "com.ukkera.pos.local",
            appIdGroup = "TEAM123456.com.ukkera.pos.local",
        )
        val liveSlot = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.LIVE, null)
        val trainingSlot = SelfOwnedIosCompositionNamespaceV1(LocalSetupCompositionMode.TRAINING, LocalTrainingCompositionSlot.TRAINING_1)
        try {
            val liveServices = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = liveSlot,
                expectedTarget = expected,
                containerBase = base,
            )
            val trainingServices = IosLocalSetupNativeServices.forSimulatorFixture(
                composition = trainingSlot,
                expectedTarget = expected,
                containerBase = base,
            )
            val liveBackups = assertIs<IosLocalSetupMasterBackups>(assertNotNull(liveServices.masterBackups))
            val trainingBackups = assertIs<IosLocalSetupMasterBackups>(assertNotNull(trainingServices.masterBackups))
            assertTrue(liveBackups.keys.keyId != trainingBackups.keys.keyId, "LIVE and TRAINING backup keys must be isolated")
            assertExcludedFromBackup("$base/master-backups-${liveSlot.directoryLabel}")
            assertExcludedFromBackup("$base/master-backups-${trainingSlot.directoryLabel}")
            (liveBackups.keys as IosKeychainMasterBackupKeyCustody).close()
            (trainingBackups.keys as IosKeychainMasterBackupKeyCustody).close()
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(base, error = null)
        }
    }
}
