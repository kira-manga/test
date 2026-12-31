package com.ukkera.pos.recovery.store

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Genuine snapshot-bound recovery key and history anchor (#54, #205).
 * Binds one exact authenticated backup manifest to its branch scope, installation,
 * recovery key custody ID, schema identity, and native history cut.
 */
@Serializable
public data class MasterRestoreSnapshotAnchorV1(
    public val version: Int,
    public val backupId: String,
    public val organizationId: String,
    public val companyId: String,
    public val branchId: String,
    public val installationId: String,
    public val keyId: String,
    public val manifestSha256: String,
    public val snapshotSha256: String,
    public val schemaVersion: Int,
    public val roomIdentityHash: String,
    public val historyGeneration: Long,
    public val historyRecordDigest: String,
    public val anchorDigestSha256: String,
) {
    init {
        require(version == 1)
        DomainId(backupId); DomainId(organizationId); DomainId(companyId); DomainId(branchId); DomainId(installationId)
        require(keyId.isNotBlank() && keyId.length <= 128)
        require(isSha256(manifestSha256) && isSha256(snapshotSha256) && isSha256(historyRecordDigest) && isSha256(anchorDigestSha256))
        require(schemaVersion > 0 && historyGeneration >= 0)
        require(roomIdentityHash.length == 32 && roomIdentityHash.all(::lowerHexChar))
    }

    public fun matchesScope(scope: BranchScope): Boolean =
        organizationId == scope.organizationId.value &&
            companyId == scope.companyId.value &&
            branchId == scope.branchId.value

    public companion object {
        public fun fromEntry(entry: MasterBackupEntry): MasterRestoreSnapshotAnchorV1 {
            val m = entry.manifest
            val canonical = listOf(
                "ukkera.restore-anchor/v1",
                m.backupId,
                m.organizationId,
                m.companyId,
                m.branchId,
                m.installationId,
                m.keyId,
                entry.manifestSha256,
                m.snapshotSha256,
                m.schemaVersion.toString(),
                m.roomIdentityHash,
                m.historyGeneration.toString(),
                m.historyRecordDigest,
            ).joinToString("|")
            val digest = MasterBackupSha256.hex(canonical.encodeToByteArray())
            return MasterRestoreSnapshotAnchorV1(
                version = 1,
                backupId = m.backupId,
                organizationId = m.organizationId,
                companyId = m.companyId,
                branchId = m.branchId,
                installationId = m.installationId,
                keyId = m.keyId,
                manifestSha256 = entry.manifestSha256,
                snapshotSha256 = m.snapshotSha256,
                schemaVersion = m.schemaVersion,
                roomIdentityHash = m.roomIdentityHash,
                historyGeneration = m.historyGeneration,
                historyRecordDigest = m.historyRecordDigest,
                anchorDigestSha256 = digest,
            )
        }
    }
}

public sealed interface MasterRestoreAnchorAcquisitionOutcome {
    public data class Acquired(public val anchor: MasterRestoreSnapshotAnchorV1) : MasterRestoreAnchorAcquisitionOutcome
    public data class Refused(public val reason: MasterRestoreRefusal) : MasterRestoreAnchorAcquisitionOutcome
}

/**
 * Acquires and validates genuine snapshot-bound recovery key custody and history anchors (#54, #205).
 * Refuses cross-branch, wrong-installation, wrong-key, or tampered backups before any restore staging.
 */
public class MasterRestoreAnchorResolver(
    private val service: MasterStateBackupService,
    private val custody: MasterBackupKeyCustody,
    private val expectedScope: BranchScope,
    private val expectedInstallationId: DomainId,
) {
    public suspend fun acquire(backupId: DomainId): MasterRestoreAnchorAcquisitionOutcome {
        val verified = when (val result = service.verifyBackup(backupId)) {
            is MasterBackupVerification.Verified -> result.entry
            is MasterBackupVerification.Refused -> {
                val reason = when (result.failure) {
                    MasterBackupFailure.AUTHENTICATION_FAILED, MasterBackupFailure.KEY_UNAVAILABLE ->
                        MasterRestoreRefusal.AUTHENTICATION_FAILED
                    MasterBackupFailure.STORAGE_UNAVAILABLE -> MasterRestoreRefusal.STORAGE_UNAVAILABLE
                    else -> MasterRestoreRefusal.ARCHIVE_INVALID
                }
                return MasterRestoreAnchorAcquisitionOutcome.Refused(reason)
            }
        }
        val anchor = MasterRestoreSnapshotAnchorV1.fromEntry(verified)
        if (!anchor.matchesScope(expectedScope) || anchor.installationId != expectedInstallationId.value) {
            return MasterRestoreAnchorAcquisitionOutcome.Refused(MasterRestoreRefusal.APPROVAL_REQUIRED)
        }
        if (anchor.keyId != custody.keyId) {
            return MasterRestoreAnchorAcquisitionOutcome.Refused(MasterRestoreRefusal.AUTHENTICATION_FAILED)
        }
        return MasterRestoreAnchorAcquisitionOutcome.Acquired(anchor)
    }
}

/**
 * Immutable recorded restore + compatible migration record (#54, #206).
 * Always stays HELD_NOT_ADMITTED with writerAuthorityGranted=false.
 */
@Serializable
public data class MasterRestoreMigrationRecordV1(
    public val version: Int,
    public val state: String,
    public val writerAuthorityGranted: Boolean,
    public val sourceBackupId: String,
    public val preservedPriorBackupId: String?,
    public val approvalId: String,
    public val anchorDigestSha256: String,
    public val fromSchemaVersion: Int,
    public val toSchemaVersion: Int,
    public val restoredSha256BeforeMigration: String,
    public val restoredSha256AfterMigration: String,
    public val migratedRoomIdentityHash: String,
    public val recordedAtEpochMillis: Long,
) {
    init {
        require(version == 1)
        require(state == "HELD_NOT_ADMITTED" && !writerAuthorityGranted) {
            "Restored/migrated state never grants writer authority"
        }
        DomainId(sourceBackupId)
        preservedPriorBackupId?.let { DomainId(it) }
        DomainId(approvalId)
        require(isSha256(anchorDigestSha256) && isSha256(restoredSha256BeforeMigration) && isSha256(restoredSha256AfterMigration))
        require(fromSchemaVersion in 1..toSchemaVersion)
        require(migratedRoomIdentityHash.length == 32 && migratedRoomIdentityHash.all(::lowerHexChar))
    }
}

public data class MasterMigrationExecutionResult(
    public val targetSchemaVersion: Int,
    public val migratedSha256: String,
    public val migratedRoomIdentityHash: String,
)

/** Structured fail-closed exception raised when a HELD candidate migration cannot be proven safe. */
public class MasterRestoreMigrationException(
    public val reason: MasterRestoreRefusal,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Optional preflight check implemented by runners that define an explicit set of schema transitions. */
public interface MasterMigrationPathCheck {
    public fun supportsMigration(fromSchemaVersion: Int, toSchemaVersion: Int): Boolean
}

/** Optional target inspection for recovering an interrupted migration receipt publication (#206). */
public interface MasterHeldCandidateReceiptInspector {
    /**
     * Returns raw `held.json` bytes ONLY when the target contains an exact unreceipted HELD
     * candidate (`candidate/master.db` + `candidate/held.json`, no published `migration-record.json`,
     * and no unrecognized top-level files). Returns null for any other occupied layout.
     */
    public suspend fun readUnreceiptedHeldCandidateRecord(): ByteArray?
}

/** Optional runner seam for resuming an interrupted migration before/after SQLite commit (#206). */
public interface MasterHeldCandidateMigrationReceiptRecovery {
    public suspend fun recoverInterruptedMigrationReceipt(
        expectedSourceBackupId: DomainId,
        expectedApprovalId: DomainId,
        expectedAnchorDigestSha256: String,
        expectedRestoredSha256BeforeMigration: String,
        expectedPreservedPriorBackupId: String?,
        enforcePreservedPriorBackupId: Boolean = true,
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordReader: (ByteArray) -> MasterRestoreMigrationRecordV1,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): MasterRestoreMigrationRecordV1
}

/** Platform-owned SQLite migration runner operating strictly on the HELD candidate directory. */
public fun interface MasterHeldCandidateMigrationRunner {
    public suspend fun migrateHeldCandidate(
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): MasterMigrationExecutionResult
}

public sealed interface MasterRecordedRestoreOutcome {
    public data class HeldAndRecorded(
        public val anchor: MasterRestoreSnapshotAnchorV1,
        public val record: MasterRestoreMigrationRecordV1,
    ) : MasterRecordedRestoreOutcome

    public data class Refused(public val reason: MasterRestoreRefusal) : MasterRecordedRestoreOutcome
    public data class Quarantined(public val reason: MasterRestoreRefusal) : MasterRecordedRestoreOutcome
}

/**
 * Coordinates genuine anchor acquisition (#205), prior-state preservation, encrypted restore (#36),
 * and recorded compatible schema-7..N migration (#206) into a HELD_NOT_ADMITTED candidate.
 */
public class MasterRecordedRestoreMigrationCoordinator(
    private val service: MasterStateBackupService,
    private val anchorResolver: MasterRestoreAnchorResolver,
    private val targetSchemaVersion: Int,
    private val supportedSourceSchemas: Set<Int> = setOf(7, 8, 9, 10),
    private val clock: () -> Long,
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = false; isLenient = false }

    public suspend fun restoreAndMigrate(
        backupId: DomainId,
        approval: MasterRestoreApproval,
        target: MasterRestoreTarget,
        migrationRunner: MasterHeldCandidateMigrationRunner,
        preservePriorLiveState: (suspend () -> DomainId?)? = null,
    ): MasterRecordedRestoreOutcome {
        val occupied = target.condition() == MasterRestoreTargetCondition.OCCUPIED
        if (occupied) {
            return recoverInterruptedMigrationIfMatching(
                backupId = backupId,
                approval = approval,
                target = target,
                migrationRunner = migrationRunner,
            )
        }
        val anchor = when (val acq = anchorResolver.acquire(backupId)) {
            is MasterRestoreAnchorAcquisitionOutcome.Acquired -> acq.anchor
            is MasterRestoreAnchorAcquisitionOutcome.Refused -> return MasterRecordedRestoreOutcome.Refused(acq.reason)
        }
        if (anchor.schemaVersion !in supportedSourceSchemas || anchor.schemaVersion > targetSchemaVersion) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.SCHEMA_UNSUPPORTED)
        }
        if (migrationRunner is MasterMigrationPathCheck &&
            !migrationRunner.supportsMigration(anchor.schemaVersion, targetSchemaVersion)
        ) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.SCHEMA_UNSUPPORTED)
        }
        val preservedPriorId = preservePriorLiveState?.invoke()
        val restored = when (val outcome = service.restore(backupId, approval, target, preservedPriorBackupId = preservedPriorId)) {
            is MasterRestoreOutcome.Held -> outcome
            is MasterRestoreOutcome.Refused -> return MasterRecordedRestoreOutcome.Refused(outcome.reason)
            is MasterRestoreOutcome.Quarantined -> return MasterRecordedRestoreOutcome.Quarantined(outcome.reason)
        }
        lateinit var recorded: MasterRestoreMigrationRecordV1
        try {
            migrationRunner.migrateHeldCandidate(
                fromSchemaVersion = anchor.schemaVersion,
                toSchemaVersion = targetSchemaVersion,
                recordWriter = { rec -> json.encodeToString(MasterRestoreMigrationRecordV1.serializer(), rec).encodeToByteArray() },
                buildRecord = { migrated ->
                    MasterRestoreMigrationRecordV1(
                        version = 1,
                        state = "HELD_NOT_ADMITTED",
                        writerAuthorityGranted = false,
                        sourceBackupId = backupId.value,
                        preservedPriorBackupId = preservedPriorId?.value,
                        approvalId = approval.approvalId.value,
                        anchorDigestSha256 = anchor.anchorDigestSha256,
                        fromSchemaVersion = anchor.schemaVersion,
                        toSchemaVersion = migrated.targetSchemaVersion,
                        restoredSha256BeforeMigration = restored.restoredSha256,
                        restoredSha256AfterMigration = migrated.migratedSha256,
                        migratedRoomIdentityHash = migrated.migratedRoomIdentityHash,
                        recordedAtEpochMillis = clock(),
                    ).also { recorded = it }
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (migrationFailure: MasterRestoreMigrationException) {
            return MasterRecordedRestoreOutcome.Refused(migrationFailure.reason)
        } catch (_: Exception) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE)
        }
        return MasterRecordedRestoreOutcome.HeldAndRecorded(anchor, recorded)
    }

    private suspend fun recoverInterruptedMigrationIfMatching(
        backupId: DomainId,
        approval: MasterRestoreApproval,
        target: MasterRestoreTarget,
        migrationRunner: MasterHeldCandidateMigrationRunner,
    ): MasterRecordedRestoreOutcome {
        val inspector = target as? MasterHeldCandidateReceiptInspector
            ?: return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED)
        val recoveryRunner = migrationRunner as? MasterHeldCandidateMigrationReceiptRecovery
            ?: return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED)
        val heldBytes = try {
            inspector.readUnreceiptedHeldCandidateRecord()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED)
        val (held, heldDeclaresPreservedPriorField) = try {
            val text = heldBytes.decodeToString(throwOnInvalidSequence = true)
            val parsedObj = json.parseToJsonElement(text).jsonObject
            val decoded = json.decodeFromString(MasterRestoreHeldRecordV1.serializer(), text)
            decoded to ("preservedPriorBackupId" in parsedObj)
        } catch (_: Exception) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED)
        }
        if (held.version != 1 || held.state != "HELD_NOT_ADMITTED" ||
            held.backupId != backupId.value || held.approvalId != approval.approvalId.value ||
            held.installationId != approval.installationId.value
        ) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED)
        }
        val approvedEntry = service.verifyApprovedArchiveForRecovery(backupId, approval)
            ?: return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.APPROVAL_REQUIRED)
        val manifest = approvedEntry.manifest
        if (held.manifestSha256 != approvedEntry.manifestSha256 ||
            held.installationId != manifest.installationId ||
            held.restoredSha256 != manifest.snapshotSha256 ||
            held.historyGeneration != manifest.historyGeneration ||
            held.historyRecordDigest != manifest.historyRecordDigest
        ) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.TARGET_OCCUPIED)
        }
        val anchor = when (val acq = anchorResolver.acquire(backupId)) {
            is MasterRestoreAnchorAcquisitionOutcome.Acquired -> acq.anchor
            is MasterRestoreAnchorAcquisitionOutcome.Refused -> return MasterRecordedRestoreOutcome.Refused(acq.reason)
        }
        if (anchor.manifestSha256 != approvedEntry.manifestSha256 ||
            anchor.snapshotSha256 != manifest.snapshotSha256 ||
            anchor.schemaVersion !in supportedSourceSchemas ||
            anchor.schemaVersion > targetSchemaVersion
        ) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.SCHEMA_UNSUPPORTED)
        }
        if (migrationRunner is MasterMigrationPathCheck &&
            !migrationRunner.supportsMigration(anchor.schemaVersion, targetSchemaVersion)
        ) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.SCHEMA_UNSUPPORTED)
        }
        val recorded: MasterRestoreMigrationRecordV1 = try {
            recoveryRunner.recoverInterruptedMigrationReceipt(
                expectedSourceBackupId = backupId,
                expectedApprovalId = approval.approvalId,
                expectedAnchorDigestSha256 = anchor.anchorDigestSha256,
                expectedRestoredSha256BeforeMigration = held.restoredSha256,
                expectedPreservedPriorBackupId = held.preservedPriorBackupId,
                enforcePreservedPriorBackupId = heldDeclaresPreservedPriorField,
                fromSchemaVersion = anchor.schemaVersion,
                toSchemaVersion = targetSchemaVersion,
                recordReader = { bytes ->
                    val text = bytes.decodeToString(throwOnInvalidSequence = true)
                    json.decodeFromString(MasterRestoreMigrationRecordV1.serializer(), text)
                },
                recordWriter = { rec -> json.encodeToString(MasterRestoreMigrationRecordV1.serializer(), rec).encodeToByteArray() },
                buildRecord = { migrated ->
                    MasterRestoreMigrationRecordV1(
                        version = 1,
                        state = "HELD_NOT_ADMITTED",
                        writerAuthorityGranted = false,
                        sourceBackupId = backupId.value,
                        preservedPriorBackupId = held.preservedPriorBackupId,
                        approvalId = approval.approvalId.value,
                        anchorDigestSha256 = anchor.anchorDigestSha256,
                        fromSchemaVersion = anchor.schemaVersion,
                        toSchemaVersion = migrated.targetSchemaVersion,
                        restoredSha256BeforeMigration = held.restoredSha256,
                        restoredSha256AfterMigration = migrated.migratedSha256,
                        migratedRoomIdentityHash = migrated.migratedRoomIdentityHash,
                        recordedAtEpochMillis = clock(),
                    )
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (migrationFailure: MasterRestoreMigrationException) {
            return MasterRecordedRestoreOutcome.Refused(migrationFailure.reason)
        } catch (_: Exception) {
            return MasterRecordedRestoreOutcome.Refused(MasterRestoreRefusal.STORAGE_UNAVAILABLE)
        }
        return MasterRecordedRestoreOutcome.HeldAndRecorded(anchor, recorded)
    }
}

/** Optional independent encrypted standby mode (#36, #192). */
@Serializable
public enum class MasterStandbyMode {
    DISABLED_NO_STANDBY,
    INDEPENDENT_ENCRYPTED_STANDBY,
}

/** Explicit coverage, recovery-point, lag, and non-writer status for optional standby (#192). */
@Serializable
public data class MasterStandbyCoverageReport(
    public val mode: MasterStandbyMode,
    public val standbyEnabled: Boolean,
    public val installationId: String?,
    public val standbyKeyId: String?,
    public val replicatedArchiveCount: Int,
    public val recoveryPointSequence: Long?,
    public val recoveryPointBackupId: String?,
    public val recoveryPointEpochMillis: Long?,
    public val lagMillis: Long?,
    public val verifiedChainHeadSha256: String?,
    public val chainIntact: Boolean,
    public val writerAuthorityGranted: Boolean,
) {
    init {
        require(!writerAuthorityGranted) { "Independent standby copy never grants writer authority" }
    }
}

public sealed interface MasterStandbySyncOutcome {
    public data object DisabledNoStandby : MasterStandbySyncOutcome
    public data class Synced(
        public val replicatedBackupIds: List<DomainId>,
        public val report: MasterStandbyCoverageReport,
    ) : MasterStandbySyncOutcome
    public data class Failed(public val failure: MasterBackupFailure) : MasterStandbySyncOutcome
}

/**
 * Replicates verified encrypted Master archives to an optional independent standby vault (#36, #192).
 * - Explicitly supports [MasterStandbyMode.DISABLED_NO_STANDBY] (zero error, clear coverage status).
 * - Copies authenticated encrypted archive bytes + durable chain head without cloning live writer keys
 *   or decrypting/exposing live database state to an active writer.
 * - Independently verifies every replicated archive and chain head on the standby vault.
 */
public class MasterEncryptedStandbyCoordinator(
    public val mode: MasterStandbyMode,
    private val primaryVault: MasterBackupVault,
    private val standbyVault: MasterBackupVault?,
    private val standbyCustody: MasterBackupKeyCustody?,
    private val supportedRestoreSchemas: Set<Int> = setOf(7, 8, 9, 10),
    private val clock: () -> Long,
) {
    private val standbyVerifier: MasterStateBackupService? =
        if (mode == MasterStandbyMode.INDEPENDENT_ENCRYPTED_STANDBY && standbyVault != null && standbyCustody != null) {
            MasterStateBackupService(
                configuration = MasterStateBackupConfiguration(supportedRestoreSchemas = supportedRestoreSchemas),
                source = null,
                custody = standbyCustody,
                vault = standbyVault,
                authority = { _, _, _ -> false },
                clock = clock,
            )
        } else null

    public suspend fun replicateVerifiedArchives(): MasterStandbySyncOutcome {
        if (mode == MasterStandbyMode.DISABLED_NO_STANDBY) return MasterStandbySyncOutcome.DisabledNoStandby
        val dst = standbyVault ?: return MasterStandbySyncOutcome.Failed(MasterBackupFailure.STORAGE_UNAVAILABLE)
        val verifier = standbyVerifier ?: return MasterStandbySyncOutcome.Failed(MasterBackupFailure.KEY_UNAVAILABLE)

        val primaryIds = primaryVault.archiveIds()
        val existingStandbyIds = dst.archiveIds().toSet()
        val copied = mutableListOf<DomainId>()
        for (id in primaryIds) {
            if (id in existingStandbyIds) continue
            currentCoroutineContext().ensureActive()
            val reader = primaryVault.open(id)
            val writer = try {
                dst.create(id)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) { runCatching { reader.close() } }
                throw cancelled
            } catch (_: Exception) {
                withContext(NonCancellable) { runCatching { reader.close() } }
                return MasterStandbySyncOutcome.Failed(MasterBackupFailure.STORAGE_UNAVAILABLE)
            }
            var published = false
            try {
                while (!reader.atEnd()) {
                    currentCoroutineContext().ensureActive()
                    val chunk = readUpTo(reader, 64 * 1024)
                    if (chunk.isNotEmpty()) writer.append(chunk)
                }
                writer.publish()
                published = true
            } catch (cancelled: CancellationException) {
                if (!published) withContext(NonCancellable) { runCatching { writer.abort() } }
                throw cancelled
            } catch (_: Exception) {
                if (!published) withContext(NonCancellable) { runCatching { writer.abort() } }
                return MasterStandbySyncOutcome.Failed(MasterBackupFailure.STORAGE_UNAVAILABLE)
            } finally {
                withContext(NonCancellable) { runCatching { reader.close() } }
            }
            when (val check = verifier.verifyBackup(id)) {
                is MasterBackupVerification.Verified -> copied += id
                is MasterBackupVerification.Refused -> {
                    withContext(NonCancellable) { runCatching { dst.delete(id) } }
                    return MasterStandbySyncOutcome.Failed(check.failure)
                }
            }
        }
        val primaryHead = primaryVault.readChainHead()
        if (primaryHead != null) {
            val standbyHead = dst.readChainHead()
            if (standbyHead == null || !standbyHead.contentEquals(primaryHead)) {
                dst.writeChainHead(primaryHead)
            }
        }
        val report = coverageReport()
        if (!report.chainIntact) return MasterStandbySyncOutcome.Failed(MasterBackupFailure.CHAIN_BROKEN)
        return MasterStandbySyncOutcome.Synced(copied, report)
    }

    public suspend fun coverageReport(): MasterStandbyCoverageReport {
        if (mode == MasterStandbyMode.DISABLED_NO_STANDBY) {
            return MasterStandbyCoverageReport(
                mode = MasterStandbyMode.DISABLED_NO_STANDBY,
                standbyEnabled = false,
                installationId = null,
                standbyKeyId = null,
                replicatedArchiveCount = 0,
                recoveryPointSequence = null,
                recoveryPointBackupId = null,
                recoveryPointEpochMillis = null,
                lagMillis = null,
                verifiedChainHeadSha256 = null,
                chainIntact = true,
                writerAuthorityGranted = false,
            )
        }
        val verifier = standbyVerifier ?: return MasterStandbyCoverageReport(
            mode = mode,
            standbyEnabled = true,
            installationId = null,
            standbyKeyId = standbyCustody?.keyId,
            replicatedArchiveCount = 0,
            recoveryPointSequence = null,
            recoveryPointBackupId = null,
            recoveryPointEpochMillis = null,
            lagMillis = null,
            verifiedChainHeadSha256 = null,
            chainIntact = false,
            writerAuthorityGranted = false,
        )
        val chain = verifier.verifyChain()
        val newest = chain.entries.lastOrNull()
        val now = clock()
        return MasterStandbyCoverageReport(
            mode = mode,
            standbyEnabled = true,
            installationId = newest?.installationId?.value,
            standbyKeyId = standbyCustody?.keyId,
            replicatedArchiveCount = chain.entries.size,
            recoveryPointSequence = newest?.sequence,
            recoveryPointBackupId = newest?.backupId?.value,
            recoveryPointEpochMillis = newest?.createdAtEpochMillis,
            lagMillis = newest?.let { (now - it.createdAtEpochMillis).coerceAtLeast(0L) },
            verifiedChainHeadSha256 = newest?.manifestSha256,
            chainIntact = chain.intact,
            writerAuthorityGranted = false,
        )
    }

    private suspend fun readUpTo(reader: MasterBackupArchiveReader, maxBytes: Int): ByteArray {
        if (maxBytes <= 0) return ByteArray(0)
        var buffer = ByteArray(minOf(maxBytes, 4096))
        var size = 0
        // Copy in bounded slices without assuming length beyond atEnd().
        var step = minOf(maxBytes, 4096)
        while (size < maxBytes && !reader.atEnd()) {
            currentCoroutineContext().ensureActive()
            val remaining = maxBytes - size
            val want = minOf(step, remaining)
            val slice = try {
                reader.readExactly(want)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (shortRead: IllegalStateException) {
                if (want == 1 || reader.atEnd()) throw shortRead
                step = (want / 2).coerceAtLeast(1)
                continue
            }
            val needed = size + slice.size
            if (needed > buffer.size) {
                var nextCap = buffer.size
                while (nextCap < needed) {
                    nextCap = minOf(maxBytes, (nextCap * 2).coerceAtLeast(4096))
                }
                buffer = buffer.copyOf(nextCap)
            }
            slice.copyInto(buffer, destinationOffset = size)
            size = needed
        }
        return if (size == buffer.size) buffer else buffer.copyOf(size)
    }
}
