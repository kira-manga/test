@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.NativeHistoryOwnedSqlV2
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2
import com.ukkera.pos.security.NativeHistoryTableV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_DIRECTORY
import platform.posix.O_EXCL
import platform.posix.O_NOFOLLOW
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.S_IRUSR
import platform.posix.S_IWUSR
import platform.posix.S_IXUSR
import platform.posix.chmod
import platform.posix.close
import platform.posix.closedir
import platform.posix.errno
import platform.posix.fstat
import platform.posix.fsync
import platform.posix.lstat
import platform.posix.mkdir
import platform.posix.open
import platform.posix.opendir
import platform.posix.pread
import platform.posix.read
import platform.posix.readdir
import platform.posix.rename
import platform.posix.rmdir
import platform.posix.stat
import platform.posix.unlink
import platform.posix.write

/**
 * iOS Keychain + Apple CryptoKit AES-256-GCM key custody for Master full-state backups.
 * Wraps a non-exportable [IosSelfOwnedStorageKey] using its bounded 4 MiB backup-chunk API;
 * missing or locked keys fail closed.
 */
public class IosKeychainMasterBackupKeyCustody(
    override val keyId: String,
    private val key: IosSelfOwnedStorageKey,
) : MasterBackupKeyCustody {
    override suspend fun seal(aad: ByteArray, plaintext: ByteArray): ByteArray = iosIo {
        key.sealBackupChunk(plaintext = plaintext, aad = aad)
    }

    override suspend fun open(aad: ByteArray, sealed: ByteArray): ByteArray = iosIo {
        key.openBackupChunk(envelope = sealed, aad = aad)
    }

    public fun close() {
        key.close()
    }

    override fun toString(): String = "IosKeychainMasterBackupKeyCustody([REDACTED])"

    public companion object {
        public fun openOrCreate(
            namespace: SelfOwnedIosCompositionNamespaceV1,
            purpose: String,
            keyIdFilePath: String,
            appIdGroup: String?,
        ): IosKeychainMasterBackupKeyCustody {
            val existingId = readKeyIdIfPresent(keyIdFilePath)
            val (keyId, storageKey) = if (existingId != null) {
                existingId to IosSelfOwnedStorageKey.reopenExistingOnly(
                    composition = namespace,
                    purpose = purpose,
                    keyId = existingId,
                    appIdGroup = appIdGroup,
                )
            } else {
                val createdId = DomainId.random()
                val createdKey = IosSelfOwnedStorageKey.createNew(
                    composition = namespace,
                    purpose = purpose,
                    keyId = createdId,
                    appIdGroup = appIdGroup,
                )
                try {
                    val parent = parentPath(keyIdFilePath)
                    ensureIosPrivateDirectory(parent)
                    writeIosPrivateFileAtomic(keyIdFilePath, createdId.value.encodeToByteArray(), replaceExisting = false)
                } catch (failure: Throwable) {
                    createdKey.close()
                    throw failure
                }
                createdId to createdKey
            }
            return IosKeychainMasterBackupKeyCustody("ios-keychain:${keyId.value}", storageKey)
        }

        private fun readKeyIdIfPresent(path: String): DomainId? {
            if (!iosPathExists(path)) return null
            val text = readIosFileBytes(path, 128).decodeToString(throwOnInvalidSequence = true).trim()
            return DomainId(text)
        }
    }
}

/**
 * Private iOS archive directory with `0700` permissions, verified `NSURLIsExcludedFromBackupKey`,
 * atomic `rename` + parent-directory `fsync` publication, and append-only chain-head files.
 */
public class IosFileMasterBackupVault(
    private val directoryPath: String,
) : MasterBackupVault {
    init { require(directoryPath.startsWith("/")) { "Backup directory must be absolute" } }

    private fun ensure(): String {
        ensureIosPrivateDirectory(directoryPath)
        return directoryPath
    }

    override suspend fun archiveIds(): List<DomainId> = iosIo {
        listIosDirectoryNames(ensure())
            .filter { it.endsWith(SUFFIX) }
            .mapNotNull { name -> runCatching { DomainId(name.removeSuffix(SUFFIX)) }.getOrNull() }
            .sortedBy { it.value }
    }

    override suspend fun create(backupId: DomainId): MasterBackupArchiveWriter = iosIo {
        val dir = ensure()
        val partialPath = "$dir/.${backupId.value}.partial"
        val targetPath = "$dir/${backupId.value}$SUFFIX"
        check(!iosPathExists(partialPath) && !iosPathExists(targetPath))
        val fd = openNoFollowCreateExclusive(partialPath)
        try {
            excludeIosPathFromBackup(partialPath)
        } catch (failure: Throwable) {
            close(fd)
            unlink(partialPath)
            throw failure
        }
        object : MasterBackupArchiveWriter {
            private var fdClosed = false
            private var published = false

            private fun closeFdChecked() {
                if (!fdClosed) {
                    fdClosed = true
                    check(close(fd) == 0) { "close failed on partial archive (errno=$errno)" }
                }
            }

            private fun closeFdBestEffort() {
                if (!fdClosed) {
                    fdClosed = true
                    close(fd)
                }
            }

            override suspend fun append(bytes: ByteArray) = iosIo {
                check(!fdClosed && !published)
                writeAllToFd(fd, bytes)
            }

            override suspend fun publish() = iosIo {
                check(!fdClosed && !published)
                try {
                    check(fsync(fd) == 0) { "fsync failed on partial archive (errno=$errno)" }
                    closeFdChecked()
                    check(!iosPathExists(targetPath)) { "Backup archive already exists" }
                    excludeIosPathFromBackup(partialPath)
                    check(rename(partialPath, targetPath) == 0) { "Atomic rename failed for backup archive (errno=$errno)" }
                    syncIosDirectory(dir)
                    published = true
                } catch (failure: Throwable) {
                    closeFdBestEffort()
                    throw failure
                }
            }

            override suspend fun abort() = iosIo {
                closeFdBestEffort()
                if (!published && iosPathExists(partialPath)) {
                    unlink(partialPath)
                }
                Unit
            }
        }
    }

    override suspend fun open(backupId: DomainId): MasterBackupArchiveReader = iosIo {
        val path = "${ensure()}/${backupId.value}$SUFFIX"
        val (fd, totalLength) = openRegularFileReadOnly(path)
        object : MasterBackupArchiveReader {
            private var offset = 0L
            private var closed = false
            override suspend fun readExactly(count: Int): ByteArray = iosIo {
                require(count >= 0)
                check(!closed)
                check(totalLength - offset >= count.toLong()) { "Truncated archive" }
                if (count == 0) return@iosIo ByteArray(0)
                val out = ByteArray(count)
                preadAllFromFd(fd, out, offset)
                offset += count.toLong()
                out
            }
            override suspend fun atEnd(): Boolean = iosIo { !closed && offset == totalLength }
            override suspend fun close() = iosIo {
                if (!closed) {
                    closed = true
                    close(fd)
                }
            }
        }
    }

    override suspend fun delete(backupId: DomainId): Unit = iosIo {
        val dir = ensure()
        val path = "$dir/${backupId.value}$SUFFIX"
        if (iosPathExists(path)) {
            check(unlink(path) == 0) { "Failed to delete backup archive (errno=$errno)" }
            syncIosDirectory(dir)
        }
    }

    override suspend fun readChainHead(): ByteArray? = iosIo {
        val heads = headFiles()
        heads.lastOrNull()?.let { (_, path) ->
            val len = iosFileSize(path)
            check(len in 1L..MAX_HEAD)
            readIosFileBytes(path, MAX_HEAD)
        }
    }

    override suspend fun writeChainHead(bytes: ByteArray): Unit = iosIo {
        require(bytes.size in 1..MAX_HEAD)
        val dir = ensure()
        val heads = headFiles()
        val next = (heads.lastOrNull()?.first ?: 0L) + 1L
        val targetPath = "$dir/$HEAD_PREFIX${next.toString().padStart(19, '0')}"
        writeIosPrivateFileAtomic(targetPath, bytes, replaceExisting = false)
        heads.dropLast(1).forEach { (_, oldPath) ->
            if (unlink(oldPath) != 0) {
                check(errno == ENOENT) { "Failed to remove superseded chain head (errno=$errno)" }
            }
        }
        syncIosDirectory(dir)
    }

    private fun headFiles(): List<Pair<Long, String>> {
        val dir = ensure()
        return listIosDirectoryNames(dir)
            .filter { it.startsWith(HEAD_PREFIX) }
            .mapNotNull { name ->
                val full = "$dir/$name"
                if (!iosIsRegularFile(full)) null
                else name.removePrefix(HEAD_PREFIX).toLongOrNull()?.let { it to full }
            }
            .sortedBy { it.first }
    }

    override fun toString(): String = "IosFileMasterBackupVault([REDACTED])"

    private companion object {
        const val SUFFIX = ".ukmsb"
        const val HEAD_PREFIX = "chain-head."
        const val MAX_HEAD = 4096
    }
}

/** Private consistent SQLite snapshot captured from an operational iOS Master. */
public class IosFileMasterStateSnapshot(
    private val filePath: String,
    override val facts: MasterStateCaptureFacts,
) : MasterStateSnapshot {
    override suspend fun read(offset: Long, max: Int): ByteArray = iosIo {
        require(offset >= 0L && max >= 0)
        val (fd, total) = openRegularFileReadOnly(filePath)
        try {
            val toRead = minOf(max.toLong(), total - offset).toInt().coerceAtLeast(0)
            if (toRead == 0) return@iosIo ByteArray(0)
            val out = ByteArray(toRead)
            preadAllFromFd(fd, out, offset)
            out
        } finally {
            close(fd)
        }
    }

    override suspend fun discard(): Unit = iosIo {
        if (iosPathExists(filePath)) {
            check(unlink(filePath) == 0) { "Failed to discard temporary snapshot (errno=$errno)" }
        }
    }

    override fun toString(): String = "IosFileMasterStateSnapshot([REDACTED])"

    public companion object {
        public suspend fun measure(filePath: String): Pair<Long, String> = iosIo {
            val hasher = MasterBackupSha256()
            var total = 0L
            val (fd, _) = openRegularFileReadOnly(filePath)
            try {
                val buf = ByteArray(64 * 1024)
                buf.usePinned { pinned ->
                    while (true) {
                        val n = read(fd, pinned.addressOf(0), buf.size.toULong())
                        if (n < 0L) {
                            if (errno == EINTR) continue
                            error("Read error measuring snapshot (errno=$errno)")
                        }
                        if (n == 0L) break
                        hasher.update(buf, 0, n.toInt())
                        total += n
                    }
                }
            } finally {
                close(fd)
            }
            total to hasher.digestHex()
        }

        public suspend fun readSchema(filePath: String): Pair<Int, String> = iosIo {
            openIosImmutableReadOnly(filePath).use { conn ->
                conn.iosScalarLong("PRAGMA main.user_version").toInt() to
                    conn.iosScalarText("SELECT identity_hash FROM room_master_table WHERE id=42")
            }
        }
    }
}

/**
 * Isolated iOS restore directory (`candidate/`, `quarantine/`, `.stage-<id>`), separate from the
 * live Master Room database and marked with verified `NSURLIsExcludedFromBackupKey`.
 */
public class IosFileMasterRestoreTarget(
    private val directoryPath: String,
) : MasterRestoreTarget, MasterHeldCandidateReceiptInspector {
    init { require(directoryPath.startsWith("/")) { "Restore directory must be absolute" } }

    override suspend fun condition(): MasterRestoreTargetCondition = iosIo { inspectCondition() }

    override suspend fun readUnreceiptedHeldCandidateRecord(): ByteArray? = iosIo {
        if (!iosIsDirectory(directoryPath)) return@iosIo null
        val names = listIosDirectoryNames(directoryPath)
        val recognizedTop = names.all { name ->
            iosIsDirectory("$directoryPath/$name") && (name == CANDIDATE || name == QUARANTINE)
        }
        if (!recognizedTop) return@iosIo null
        val candidateDir = "$directoryPath/$CANDIDATE"
        if (!iosIsDirectory(candidateDir)) return@iosIo null
        val dbPath = "$candidateDir/$DATABASE"
        val heldPath = "$candidateDir/$HELD"
        val receiptPath = "$candidateDir/$MIGRATION_RECORD_FILE"
        if (!iosIsRegularFile(dbPath) || !iosIsRegularFile(heldPath) || iosPathExists(receiptPath)) {
            return@iosIo null
        }
        val size = iosFileSize(heldPath)
        if (size !in 1L..MAX_HELD_RECORD_BYTES) return@iosIo null
        readIosFileBytes(heldPath, MAX_HELD_RECORD_BYTES.toInt())
    }

    override suspend fun abandonedStageIds(): List<String> = iosIo {
        if (!iosIsDirectory(directoryPath)) return@iosIo emptyList()
        listIosDirectoryNames(directoryPath)
            .filter { it.startsWith(STAGE_PREFIX) && iosIsDirectory("$directoryPath/$it") }
            .map { it.removePrefix(STAGE_PREFIX) }
            .sorted()
    }

    override suspend fun quarantineAbandonedStages(): List<String> = iosIo {
        if (inspectCondition() != MasterRestoreTargetCondition.ABANDONED_STAGE) return@iosIo emptyList()
        val stages = listIosDirectoryNames(directoryPath)
            .filter { it.startsWith(STAGE_PREFIX) && iosIsDirectory("$directoryPath/$it") }
            .sorted()
        if (stages.isEmpty()) return@iosIo emptyList()
        val quarantineRoot = "$directoryPath/$QUARANTINE"
        ensureIosPrivateDirectory(quarantineRoot)
        val moved = mutableListOf<String>()
        for (stageName in stages) {
            val stagePath = "$directoryPath/$stageName"
            val stageId = stageName.removePrefix(STAGE_PREFIX).ifBlank { "unknown" }
            val refusalPath = "$stagePath/refusal.txt"
            if (!iosPathExists(refusalPath)) {
                writeIosPrivateFileAtomic(
                    refusalPath,
                    (INTERRUPTED_STAGE_MARKER + "\n").encodeToByteArray(),
                    replaceExisting = false,
                )
            }
            var n = 0
            var targetName: String
            var targetPath: String
            do {
                targetName = "$stageId-interrupted-${n++}"
                targetPath = "$quarantineRoot/$targetName"
            } while (iosPathExists(targetPath))
            check(rename(stagePath, targetPath) == 0) { "Failed to quarantine abandoned stage (errno=$errno)" }
            syncIosDirectory(quarantineRoot)
            syncIosDirectory(directoryPath)
            moved += targetName
        }
        moved
    }

    private fun inspectCondition(): MasterRestoreTargetCondition {
        if (!iosPathExists(directoryPath)) return MasterRestoreTargetCondition.FRESH
        if (!iosIsDirectory(directoryPath)) return MasterRestoreTargetCondition.OCCUPIED
        val names = listIosDirectoryNames(directoryPath)
        if (names.isEmpty()) return MasterRestoreTargetCondition.FRESH
        val nameSet = names.toSet()
        if (nameSet == setOf(QUARANTINE) && iosIsDirectory("$directoryPath/$QUARANTINE")) {
            return MasterRestoreTargetCondition.QUARANTINED
        }
        val hasCandidate = CANDIDATE in nameSet
        val onlyQuarantineAndStages = !hasCandidate && names.all { name ->
            (name == QUARANTINE && iosIsDirectory("$directoryPath/$name")) ||
                (name.startsWith(STAGE_PREFIX) && iosIsDirectory("$directoryPath/$name"))
        }
        val hasStage = names.any { it.startsWith(STAGE_PREFIX) && iosIsDirectory("$directoryPath/$it") }
        return if (onlyQuarantineAndStages && hasStage) {
            MasterRestoreTargetCondition.ABANDONED_STAGE
        } else {
            MasterRestoreTargetCondition.OCCUPIED
        }
    }

    override suspend fun beginStage(backupId: DomainId): MasterRestoreStage = iosIo {
        ensureIosPrivateDirectory(directoryPath)
        val stagePath = "$directoryPath/$STAGE_PREFIX${backupId.value}"
        check(!iosPathExists(stagePath))
        ensureIosPrivateDirectory(stagePath)
        val dbPath = "$stagePath/$DATABASE"
        val fd = openNoFollowCreateExclusive(dbPath)
        try {
            excludeIosPathFromBackup(dbPath)
        } catch (failure: Throwable) {
            close(fd)
            unlink(dbPath)
            rmdir(stagePath)
            throw failure
        }
        object : MasterRestoreStage {
            private var fdClosed = false

            private fun closeFdChecked() {
                if (!fdClosed) {
                    fdClosed = true
                    check(close(fd) == 0) { "close failed on restore stage (errno=$errno)" }
                }
            }

            private fun closeFdBestEffort() {
                if (!fdClosed) {
                    fdClosed = true
                    close(fd)
                }
            }

            private fun finishWrite() {
                if (!fdClosed) {
                    try {
                        check(fsync(fd) == 0) { "fsync failed on restore stage (errno=$errno)" }
                        closeFdChecked()
                    } catch (failure: Throwable) {
                        closeFdBestEffort()
                        throw failure
                    }
                }
            }

            override suspend fun append(bytes: ByteArray) = iosIo {
                check(!fdClosed)
                writeAllToFd(fd, bytes)
            }

            override suspend fun observe(): MasterRestoredObservation {
                iosIo { finishWrite() }
                val (bytes, sha) = IosFileMasterStateSnapshot.measure(dbPath)
                return iosIo {
                    var integrity = false
                    var version = -1
                    var identity = ""
                    runCatching {
                        openIosImmutableReadOnly(dbPath).use { conn ->
                            integrity = conn.iosScalarText("PRAGMA integrity_check") == "ok"
                            version = conn.iosScalarLong("PRAGMA main.user_version").toInt()
                            identity = conn.iosScalarText("SELECT identity_hash FROM room_master_table WHERE id=42")
                        }
                    }
                    MasterRestoredObservation(bytes, sha, integrity, version, identity)
                }
            }

            override suspend fun installHeld(heldRecord: ByteArray) = iosIo {
                finishWrite()
                writeIosPrivateFileAtomic("$stagePath/$HELD", heldRecord, replaceExisting = false)
                val candidatePath = "$directoryPath/$CANDIDATE"
                check(!iosPathExists(candidatePath)) { "Held candidate already exists" }
                excludeIosPathFromBackup(stagePath)
                check(rename(stagePath, candidatePath) == 0) { "Failed to promote HELD candidate (errno=$errno)" }
                syncIosDirectory(directoryPath)
            }

            override suspend fun quarantine(reason: MasterRestoreRefusal) = iosIo {
                runCatching { finishWrite() }
                closeFdBestEffort()
                writeIosPrivateFileAtomic("$stagePath/refusal.txt", (reason.name + "\n").encodeToByteArray(), replaceExisting = true)
                val quarantineRoot = "$directoryPath/$QUARANTINE"
                ensureIosPrivateDirectory(quarantineRoot)
                var n = 0
                var targetPath: String
                do {
                    targetPath = "$quarantineRoot/${backupId.value}-${n++}"
                } while (iosPathExists(targetPath))
                check(rename(stagePath, targetPath) == 0) { "Failed to move stage to quarantine (errno=$errno)" }
                syncIosDirectory(quarantineRoot)
                syncIosDirectory(directoryPath)
            }

            override suspend fun abort() = iosIo {
                closeFdBestEffort()
                if (iosIsRegularFile(dbPath) && iosFileSize(dbPath) == 0L) {
                    unlink(dbPath)
                }
                if (iosIsDirectory(stagePath) && listIosDirectoryNames(stagePath).isEmpty()) {
                    rmdir(stagePath)
                }
                syncIosDirectory(directoryPath)
            }
        }
    }

    override fun toString(): String = "IosFileMasterRestoreTarget([REDACTED])"

    public companion object {
        public const val CANDIDATE: String = "candidate"
        public const val DATABASE: String = "master.db"
        public const val HELD: String = "held.json"
        public const val QUARANTINE: String = "quarantine"
        public const val STAGE_PREFIX: String = ".stage-"
        public const val MIGRATION_RECORD_FILE: String = "migration-record.json"
        private const val INTERRUPTED_STAGE_MARKER: String = "INTERRUPTED_STAGE_QUARANTINED"
        private const val MAX_HELD_RECORD_BYTES: Long = 1024L * 1024L
    }
}

/**
 * Room 10 held-candidate verification, interrupted-receipt recovery, and migration runner on iOS.
 * Verifies exact target schema version, Room identity hash, required Room 10 tables/columns/indices,
 * owned runtime-history guard triggers, `PRAGMA trusted_schema=OFF`, `PRAGMA integrity_check=ok`,
 * `PRAGMA foreign_key_check` empty, and publishes `migration-record.json` atomically.
 * Unsupported legacy schema upgrades fail closed with [MasterRestoreMigrationException].
 */
public class IosSqliteHeldCandidateMigrationRunner(
    private val restoreDirectoryPath: String,
    private val targetSchemaVersion: Int = NativeHistoryPhysicalReadProfileV2.ROOM_SCHEMA_VERSION,
    private val targetRoomIdentityHash: String = ROOM_10_IDENTITY,
) : MasterHeldCandidateMigrationRunner, MasterMigrationPathCheck, MasterHeldCandidateMigrationReceiptRecovery {

    override fun supportsMigration(fromSchemaVersion: Int, toSchemaVersion: Int): Boolean =
        fromSchemaVersion == targetSchemaVersion && toSchemaVersion == targetSchemaVersion

    override suspend fun migrateHeldCandidate(
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): MasterMigrationExecutionResult = iosIo {
        val (result, _) = verifyAndPublishReceipt(
            fromSchemaVersion = fromSchemaVersion,
            toSchemaVersion = toSchemaVersion,
            expectedRestoredSha256BeforeMigration = null,
            validateRecord = {},
            recordWriter = recordWriter,
            buildRecord = buildRecord,
        )
        result
    }

    override suspend fun recoverInterruptedMigrationReceipt(
        expectedSourceBackupId: DomainId,
        expectedApprovalId: DomainId,
        expectedAnchorDigestSha256: String,
        expectedRestoredSha256BeforeMigration: String,
        expectedPreservedPriorBackupId: String?,
        enforcePreservedPriorBackupId: Boolean,
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        recordReader: (ByteArray) -> MasterRestoreMigrationRecordV1,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): MasterRestoreMigrationRecordV1 = iosIo {
        val candidateDir = "$restoreDirectoryPath/${IosFileMasterRestoreTarget.CANDIDATE}"
        val receiptPath = "$candidateDir/${IosFileMasterRestoreTarget.MIGRATION_RECORD_FILE}"
        if (iosPathExists(receiptPath)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.TARGET_OCCUPIED,
                "Migration receipt is already published with no pending commit cleanup",
            )
        }
        val (_, record) = verifyAndPublishReceipt(
            fromSchemaVersion = fromSchemaVersion,
            toSchemaVersion = toSchemaVersion,
            expectedRestoredSha256BeforeMigration = expectedRestoredSha256BeforeMigration,
            validateRecord = { record ->
                val preservedPriorValid = if (enforcePreservedPriorBackupId) {
                    record.preservedPriorBackupId == expectedPreservedPriorBackupId
                } else {
                    record.preservedPriorBackupId == null ||
                        runCatching { DomainId(record.preservedPriorBackupId); true }.getOrDefault(false)
                }
                if (record.version != 1 ||
                    record.state != "HELD_NOT_ADMITTED" ||
                    record.writerAuthorityGranted ||
                    record.sourceBackupId != expectedSourceBackupId.value ||
                    !preservedPriorValid ||
                    record.approvalId != expectedApprovalId.value ||
                    record.anchorDigestSha256 != expectedAnchorDigestSha256 ||
                    record.fromSchemaVersion != fromSchemaVersion ||
                    record.toSchemaVersion != toSchemaVersion ||
                    record.restoredSha256BeforeMigration != expectedRestoredSha256BeforeMigration ||
                    record.migratedRoomIdentityHash != targetRoomIdentityHash
                ) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.INTEGRITY_FAILED,
                        "Recovered migration receipt provenance does not match approved restore",
                    )
                }
            },
            recordWriter = recordWriter,
            buildRecord = buildRecord,
        )
        record
    }

    private suspend fun verifyAndPublishReceipt(
        fromSchemaVersion: Int,
        toSchemaVersion: Int,
        expectedRestoredSha256BeforeMigration: String?,
        validateRecord: (MasterRestoreMigrationRecordV1) -> Unit,
        recordWriter: (MasterRestoreMigrationRecordV1) -> ByteArray,
        buildRecord: (MasterMigrationExecutionResult) -> MasterRestoreMigrationRecordV1,
    ): Pair<MasterMigrationExecutionResult, MasterRestoreMigrationRecordV1> {
        if (!supportsMigration(fromSchemaVersion, toSchemaVersion)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "Unsupported iOS held candidate schema transition $fromSchemaVersion -> $toSchemaVersion",
            )
        }
        val candidateDir = "$restoreDirectoryPath/${IosFileMasterRestoreTarget.CANDIDATE}"
        val dbPath = "$candidateDir/${IosFileMasterRestoreTarget.DATABASE}"
        val heldPath = "$candidateDir/${IosFileMasterRestoreTarget.HELD}"
        if (!iosIsRegularFile(dbPath) || !iosIsRegularFile(heldPath)) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Held candidate files missing",
            )
        }
        val (_, measuredSha256) = IosFileMasterStateSnapshot.measure(dbPath)
        if (expectedRestoredSha256BeforeMigration != null && measuredSha256 != expectedRestoredSha256BeforeMigration) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Held candidate SHA-256 does not match expected pre-migration restore digest",
            )
        }
        openIosImmutableReadOnly(dbPath).use { conn ->
            val integrity = try {
                conn.iosScalarText("PRAGMA integrity_check")
            } catch (failure: Throwable) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "SQLite integrity_check failed",
                    failure,
                )
            }
            val fkRows = try {
                conn.iosHasRows("PRAGMA foreign_key_check")
            } catch (failure: Throwable) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "SQLite foreign_key_check failed",
                    failure,
                )
            }
            if (integrity != "ok" || fkRows) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.INTEGRITY_FAILED,
                    "Held candidate integrity check failed (integrity=$integrity, fk=$fkRows)",
                )
            }
            validateIosRoom10Schema(conn, targetSchemaVersion, targetRoomIdentityHash)
        }
        val result = MasterMigrationExecutionResult(
            targetSchemaVersion = targetSchemaVersion,
            migratedSha256 = measuredSha256,
            migratedRoomIdentityHash = targetRoomIdentityHash,
        )
        val record = buildRecord(result)
        validateRecord(record)
        val encoded = recordWriter(record)
        writeIosPrivateFileAtomic(
            "$candidateDir/${IosFileMasterRestoreTarget.MIGRATION_RECORD_FILE}",
            encoded,
            replaceExisting = false,
        )
        return result to record
    }

    public companion object {
        public const val ROOM_10_IDENTITY: String = "23be03e7b60a5aa0d98e14a54b23cf65"
    }
}

private data class IosObservedSqliteColumn(
    val ordinal: Int,
    val name: String,
    val type: String,
    val notNull: Boolean,
    val pkOrdinal: Int,
)

private data class IosObservedSqliteIndex(
    val name: String,
    val unique: Boolean,
    val columns: List<String>,
)

private fun validateIosRoom10Schema(
    conn: SQLiteConnection,
    targetSchemaVersion: Int,
    targetRoomIdentityHash: String,
) {
    val actualVersion = try {
        conn.iosScalarLong("PRAGMA main.user_version").toInt()
    } catch (failure: Throwable) {
        throw MasterRestoreMigrationException(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            "Unable to read PRAGMA main.user_version",
            failure,
        )
    }
    if (actualVersion != targetSchemaVersion) {
        throw MasterRestoreMigrationException(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            "Expected user_version=$targetSchemaVersion, got $actualVersion",
        )
    }
    val actualIdentity = try {
        conn.iosScalarText("SELECT identity_hash FROM room_master_table WHERE id=42")
    } catch (failure: Throwable) {
        throw MasterRestoreMigrationException(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            "Unable to read room_master_table identity_hash",
            failure,
        )
    }
    if (actualIdentity != targetRoomIdentityHash) {
        throw MasterRestoreMigrationException(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            "Expected Room $targetSchemaVersion identity hash",
        )
    }
    val existingTables = conn.iosSqliteObjects("table").keys
    val requiredTables = NativeHistoryTableV2.entries.map { it.sqlName }.toSet() + "room_master_table"
    if (!existingTables.containsAll(requiredTables)) {
        val missing = (requiredTables - existingTables).sorted()
        throw MasterRestoreMigrationException(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            "Held Room 10 candidate missing required tables: $missing",
        )
    }
    for (table in NativeHistoryTableV2.entries) {
        val actualColumns = conn.iosTableColumns(table.sqlName)
        val expectedColumns = NativeHistoryPhysicalReadProfileV2.columns(table)
        if (actualColumns.size != expectedColumns.size) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                "Column count mismatch on ${table.sqlName}: ${actualColumns.size} != ${expectedColumns.size}",
            )
        }
        for ((ordinal, pair) in expectedColumns.zip(actualColumns).withIndex()) {
            val (want, got) = pair
            val expectedPk = table.keyColumns.indexOf(want.name) + 1
            if (got.ordinal != ordinal ||
                got.name != want.name ||
                got.type.uppercase() != want.type.name ||
                got.notNull == want.nullable ||
                got.pkOrdinal != expectedPk
            ) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Column definition mismatch on ${table.sqlName}.${want.name}",
                )
            }
        }
        val expectedIndices = NativeHistoryPhysicalReadProfileV2.indices(table)
        if (expectedIndices.isNotEmpty()) {
            val actualIndices = conn.iosTableIndices(table.sqlName)
            for (expectedIndex in expectedIndices) {
                val actualIndex = actualIndices[expectedIndex.name]
                    ?: throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                        "Missing index ${expectedIndex.name} on ${table.sqlName}",
                    )
                if (actualIndex.unique != expectedIndex.unique || actualIndex.columns != expectedIndex.columns) {
                    throw MasterRestoreMigrationException(
                        MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                        "Index mismatch ${expectedIndex.name} on ${table.sqlName}",
                    )
                }
            }
        }
    }
    if (conn.iosHasSqliteObject("trigger", "__rh_guard_1_update")) {
        val triggers = conn.iosSqliteObjects("trigger")
        for ((name, expectedGuard) in NativeHistoryOwnedSqlV2.persistentGuards) {
            val actual = triggers[name]
                ?: throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Missing owned runtime-history guard trigger $name",
                )
            if (actual.first != expectedGuard.table ||
                NativeHistoryOwnedSqlV2.normalized(actual.second) != NativeHistoryOwnedSqlV2.normalized(expectedGuard.sql)
            ) {
                throw MasterRestoreMigrationException(
                    MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
                    "Owned runtime-history guard trigger mismatch for $name",
                )
            }
        }
        if (conn.iosScalarLong("SELECT count(*) FROM `runtime_history_write_frame_v2`") != 0L ||
            conn.iosScalarLong("SELECT count(*) FROM `runtime_history_capture_v2`") != 0L
        ) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Restored candidate contains an uncommitted runtime history write frame",
            )
        }
    }
}

private const val SQLITE_OPEN_URI_FLAG: Int = 0x00000040

private fun iosImmutableReadOnlyUri(path: String): String = buildString(path.length + 24) {
    append("file:")
    if (!path.startsWith("/")) append('/')
    for (ch in path) {
        when (ch) {
            '%' -> append("%25")
            '?' -> append("%3F")
            '#' -> append("%23")
            else -> append(ch)
        }
    }
    append("?immutable=1")
}

private fun openIosImmutableReadOnly(filePath: String): SQLiteConnection {
    val conn = BundledSQLiteDriver().open(
        iosImmutableReadOnlyUri(filePath),
        SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW or SQLITE_OPEN_URI_FLAG,
    )
    return try {
        conn.iosExec("PRAGMA trusted_schema=OFF")
        conn
    } catch (failure: Throwable) {
        runCatching { conn.close() }
        throw failure
    }
}

private suspend inline fun <T> iosIo(crossinline block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

internal fun excludeIosPathFromBackup(path: String) = memScoped {
    val url = NSURL.fileURLWithPath(path)
    val err = alloc<ObjCObjectVar<NSError?>>()
    check(url.setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = err.ptr)) {
        "Failed to set NSURLIsExcludedFromBackupKey: ${err.value?.localizedDescription ?: "unknown error"}"
    }
    applyIosBackupFileProtection(path)
}

internal expect val iosBackupPhysicalDeviceTarget: Boolean

internal fun applyIosBackupFileProtection(path: String) = memScoped {
    val expected = checkNotNull(NSFileProtectionCompleteUntilFirstUserAuthentication) {
        "NSFileProtectionCompleteUntilFirstUserAuthentication unavailable"
    }
    val key = checkNotNull(NSFileProtectionKey) { "NSFileProtectionKey unavailable" }
    val err = alloc<ObjCObjectVar<NSError?>>()
    val assigned = NSFileManager.defaultManager.setAttributes(
        attributes = mapOf<Any?, Any?>(key to expected),
        ofItemAtPath = path,
        error = err.ptr,
    )
    if (iosBackupPhysicalDeviceTarget) {
        check(assigned) {
            "Failed to set NSFileProtectionCompleteUntilFirstUserAuthentication: ${err.value?.localizedDescription ?: "unknown error"}"
        }
        val observedErr = alloc<ObjCObjectVar<NSError?>>()
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = observedErr.ptr)
        val observed = attrs?.get(key) as? String
        check(observed == expected) {
            "iOS backup file protection missing or mismatched: expected=$expected observed=${observed ?: "absent"}"
        }
    }
}

internal fun ensureIosPrivateDirectory(path: String) {
    if (!iosPathExists(path)) {
        val parent = parentPath(path)
        if (parent.isNotEmpty() && parent != path && !iosPathExists(parent)) {
            ensureIosPrivateDirectory(parent)
        }
        val rc = mkdir(path, (S_IRUSR or S_IWUSR or S_IXUSR).toUShort())
        check(rc == 0 || iosIsDirectory(path)) { "Failed to create private directory (errno=$errno)" }
    }
    check(iosIsDirectory(path)) { "Expected private directory at path" }
    check(chmod(path, (S_IRUSR or S_IWUSR or S_IXUSR).toUShort()) == 0) {
        "Failed to restrict private directory permissions (errno=$errno)"
    }
    excludeIosPathFromBackup(path)
}

internal fun writeIosPrivateFileAtomic(path: String, bytes: ByteArray, replaceExisting: Boolean) {
    val dir = parentPath(path)
    ensureIosPrivateDirectory(dir)
    if (!replaceExisting) check(!iosPathExists(path)) { "Target file already exists" }
    val tmpPath = "$dir/.tmp-${DomainId.random().value}"
    val fd = openNoFollowCreateExclusive(tmpPath)
    var fdClosed = false
    try {
        writeAllToFd(fd, bytes)
        check(fsync(fd) == 0) { "fsync failed on temporary file (errno=$errno)" }
        fdClosed = true
        check(close(fd) == 0) { "close failed on temporary file (errno=$errno)" }
        excludeIosPathFromBackup(tmpPath)
        if (!replaceExisting) check(!iosPathExists(path)) { "Target file appeared before rename" }
        check(rename(tmpPath, path) == 0) { "Atomic rename failed (errno=$errno)" }
        syncIosDirectory(dir)
    } catch (failure: Throwable) {
        if (!fdClosed) {
            fdClosed = true
            close(fd)
        }
        unlink(tmpPath)
        throw failure
    }
}

internal fun syncIosDirectory(dirPath: String) {
    val fd = openWithEintrRetry(dirPath, O_RDONLY or O_NOFOLLOW or O_DIRECTORY)
    check(fd >= 0) { "Failed to open directory for fsync (errno=$errno)" }
    try {
        check(fsync(fd) == 0) { "Directory fsync failed (errno=$errno)" }
    } finally {
        check(close(fd) == 0) { "Directory close failed (errno=$errno)" }
    }
}

private fun openWithEintrRetry(path: String, flags: Int, mode: Int = 0): Int {
    while (true) {
        val fd = if (mode != 0) open(path, flags, mode) else open(path, flags)
        if (fd >= 0 || errno != EINTR) return fd
    }
}

private fun openNoFollowCreateExclusive(path: String): Int {
    val fd = openWithEintrRetry(
        path,
        O_WRONLY or O_CREAT or O_EXCL or O_NOFOLLOW,
        S_IRUSR or S_IWUSR,
    )
    check(fd >= 0) { "Failed to create private file (errno=$errno)" }
    return fd
}

private fun openRegularFileReadOnly(path: String): Pair<Int, Long> {
    val fd = openWithEintrRetry(path, O_RDONLY or O_NOFOLLOW)
    check(fd >= 0) { "Failed to open file read-only (errno=$errno)" }
    return try {
        val size = memScoped {
            val st = alloc<stat>()
            check(fstat(fd, st.ptr) == 0) { "fstat failed (errno=$errno)" }
            check((st.st_mode.toInt() and S_IFMT) == S_IFREG) { "Path is not a regular file" }
            st.st_size
        }
        fd to size
    } catch (failure: Throwable) {
        close(fd)
        throw failure
    }
}

internal fun writeAllToFd(fd: Int, bytes: ByteArray) {
    if (bytes.isEmpty()) return
    var written = 0
    bytes.usePinned { pinned ->
        while (written < bytes.size) {
            val n = write(fd, pinned.addressOf(written), (bytes.size - written).toULong())
            if (n < 0L) {
                if (errno == EINTR) continue
                error("Write failed (errno=$errno)")
            }
            check(n > 0L) { "Zero-byte write (errno=$errno)" }
            written += n.toInt()
        }
    }
}

private fun preadAllFromFd(fd: Int, out: ByteArray, startOffset: Long) {
    var done = 0
    out.usePinned { pinned ->
        while (done < out.size) {
            val n = pread(fd, pinned.addressOf(done), (out.size - done).toULong(), startOffset + done)
            if (n < 0L) {
                if (errno == EINTR) continue
                error("pread failed (errno=$errno)")
            }
            check(n > 0L) { "Unexpected EOF during pread" }
            done += n.toInt()
        }
    }
}

internal fun readIosFileBytes(path: String, maxBytes: Int): ByteArray {
    val (fd, size) = openRegularFileReadOnly(path)
    try {
        check(size in 0L..maxBytes.toLong()) { "File size out of bounds ($size)" }
        if (size == 0L) return ByteArray(0)
        val out = ByteArray(size.toInt())
        var done = 0
        out.usePinned { pinned ->
            while (done < out.size) {
                val n = read(fd, pinned.addressOf(done), (out.size - done).toULong())
                if (n < 0L) {
                    if (errno == EINTR) continue
                    error("Read failed (errno=$errno)")
                }
                check(n > 0L) { "Unexpected EOF reading file" }
                done += n.toInt()
            }
        }
        return out
    } finally {
        close(fd)
    }
}

internal fun listIosDirectoryNames(dirPath: String): List<String> {
    val dir = opendir(dirPath) ?: error("Directory unreadable")
    val out = mutableListOf<String>()
    try {
        while (true) {
            val entry = readdir(dir) ?: break
            val name = entry.pointed.d_name.toKString()
            if (name != "." && name != "..") out += name
        }
    } finally {
        closedir(dir)
    }
    return out
}

internal fun iosPathExists(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0
}

internal fun iosIsDirectory(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0 && (st.st_mode.toInt() and S_IFMT) == S_IFDIR
}

internal fun iosIsRegularFile(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0 && (st.st_mode.toInt() and S_IFMT) == S_IFREG
}

internal fun iosFileSize(path: String): Long = memScoped {
    val st = alloc<stat>()
    check(lstat(path, st.ptr) == 0) { "stat failed (errno=$errno)" }
    check((st.st_mode.toInt() and S_IFMT) == S_IFREG) { "Path is not a regular file" }
    st.st_size
}

internal fun parentPath(path: String): String {
    val trimmed = path.trimEnd('/')
    val idx = trimmed.lastIndexOf('/')
    return if (idx <= 0) "/" else trimmed.substring(0, idx)
}

private fun SQLiteConnection.iosExec(sql: String) {
    prepare(sql).use { stmt -> stmt.step() }
}

private fun SQLiteConnection.iosScalarLong(sql: String): Long =
    prepare(sql).use { stmt ->
        check(stmt.step()) { "Expected row for $sql" }
        stmt.getLong(0)
    }

private fun SQLiteConnection.iosScalarText(sql: String): String =
    prepare(sql).use { stmt ->
        check(stmt.step()) { "Expected row for $sql" }
        stmt.getText(0)
    }

private fun SQLiteConnection.iosHasRows(sql: String): Boolean =
    prepare(sql).use { stmt -> stmt.step() }

private fun SQLiteConnection.iosHasSqliteObject(type: String, name: String): Boolean =
    prepare("SELECT 1 FROM main.sqlite_master WHERE type = ? AND name = ?").use { stmt ->
        stmt.bindText(1, type)
        stmt.bindText(2, name)
        stmt.step()
    }

private fun SQLiteConnection.iosSqliteObjects(type: String): Map<String, Pair<String, String?>> = buildMap {
    prepare("SELECT name, tbl_name, sql FROM main.sqlite_master WHERE type = ?").use { stmt ->
        stmt.bindText(1, type)
        while (stmt.step()) {
            val name = stmt.getText(0)
            val table = stmt.getText(1)
            val sql = if (stmt.isNull(2)) null else stmt.getText(2)
            put(name, table to sql)
        }
    }
}

private fun SQLiteConnection.iosTableColumns(tableName: String): List<IosObservedSqliteColumn> = buildList {
    val quoted = "`" + tableName.replace("`", "``") + "`"
    prepare("PRAGMA table_xinfo($quoted)").use { stmt ->
        while (stmt.step()) {
            if (stmt.getLong(6) != 0L) continue
            add(
                IosObservedSqliteColumn(
                    ordinal = stmt.getLong(0).toInt(),
                    name = stmt.getText(1),
                    type = stmt.getText(2),
                    notNull = stmt.getLong(3) != 0L,
                    pkOrdinal = stmt.getLong(5).toInt(),
                ),
            )
        }
    }
}

private fun SQLiteConnection.iosTableIndices(tableName: String): Map<String, IosObservedSqliteIndex> {
    val quoted = "`" + tableName.replace("`", "``") + "`"
    val raw = buildList {
        prepare("PRAGMA index_list($quoted)").use { stmt ->
            while (stmt.step()) {
                add(stmt.getText(1) to (stmt.getLong(2) != 0L))
            }
        }
    }
    return buildMap {
        for ((indexName, unique) in raw) {
            val quotedIdx = "`" + indexName.replace("`", "``") + "`"
            val cols = buildList {
                prepare("PRAGMA index_info($quotedIdx)").use { stmt ->
                    while (stmt.step()) {
                        if (!stmt.isNull(2)) add(stmt.getText(2))
                    }
                }
            }
            put(indexName, IosObservedSqliteIndex(indexName, unique, cols))
        }
    }
}
