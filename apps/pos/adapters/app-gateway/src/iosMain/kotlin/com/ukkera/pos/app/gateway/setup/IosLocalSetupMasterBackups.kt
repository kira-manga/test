@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.database.CompactedArchiveSegmentV1
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.recovery.store.IosFileMasterBackupVault
import com.ukkera.pos.recovery.store.IosFileMasterRestoreTarget
import com.ukkera.pos.recovery.store.IosFileMasterStateSnapshot
import com.ukkera.pos.recovery.store.IosSqliteHeldCandidateMigrationRunner
import com.ukkera.pos.recovery.store.MasterBackupKeyCustody
import com.ukkera.pos.recovery.store.MasterBackupVault
import com.ukkera.pos.recovery.store.MasterHeldCandidateMigrationRunner
import com.ukkera.pos.recovery.store.MasterRestoreTarget
import com.ukkera.pos.recovery.store.MasterStateBackupConfiguration
import com.ukkera.pos.recovery.store.MasterStateCaptureFacts
import com.ukkera.pos.recovery.store.MasterStateSnapshot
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.posix.EINTR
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
import platform.posix.read
import platform.posix.readdir
import platform.posix.rename
import platform.posix.stat
import platform.posix.unlink
import platform.posix.write

/**
 * iOS native Master full-state encrypted backup, verified restore, and 90-day compacted archive
 * custody. All directories are `0700` and marked `NSURLIsExcludedFromBackupKey` (verified fail-closed)
 * so private branch archives never enter iCloud/iTunes backup; the restore directory is strictly
 * separate from live DB.
 */
public class IosLocalSetupMasterBackups(
    override val keys: MasterBackupKeyCustody,
    archiveDirectoryPath: String,
    private val captureDirectoryPath: String,
    restoreDirectoryPath: String,
    override val configuration: MasterStateBackupConfiguration = MasterStateBackupConfiguration(),
) : LocalSetupMasterBackups {
    override val vault: MasterBackupVault = IosFileMasterBackupVault(archiveDirectoryPath)
    override val restoreTarget: MasterRestoreTarget = IosFileMasterRestoreTarget(restoreDirectoryPath)
    override val migrationRunner: MasterHeldCandidateMigrationRunner =
        IosSqliteHeldCandidateMigrationRunner.forRoom10(restoreDirectoryPath)
    override val compactedArchives: LocalCompactedArchiveCustody =
        IosFileCompactedArchiveCustody("$archiveDirectoryPath/compacted-segments")

    init {
        val normRestore = restoreDirectoryPath.trimEnd('/')
        val normArchive = archiveDirectoryPath.trimEnd('/')
        val normCapture = captureDirectoryPath.trimEnd('/')
        require(normRestore.startsWith("/") && normArchive.startsWith("/") && normCapture.startsWith("/"))
        require(normRestore != normArchive && normRestore != normCapture)
    }

    override suspend fun capture(master: LocalSetupMaster): MasterStateSnapshot {
        val snapshotPath = withContext(Dispatchers.IO) {
            ensureIosPrivateDir(captureDirectoryPath)
            // Leftover copies from an interrupted capture are private, never reused.
            listDirEntries(captureDirectoryPath)
                .filter { it.startsWith(PREFIX) }
                .forEach { unlink("$captureDirectoryPath/$it") }
            "$captureDirectoryPath/$PREFIX${DomainId.random().value}.db"
        }
        try {
            val captured = checkNotNull(master.captureFullStateSnapshot(snapshotPath)) {
                "iOS Master snapshot capture unavailable"
            }
            withContext(Dispatchers.IO) {
                check(chmod(snapshotPath, (S_IRUSR or S_IWUSR).toUShort()) == 0) {
                    "Failed to set 0600 permissions on captured iOS Master snapshot (errno=$errno)"
                }
                excludeFromBackup(snapshotPath)
            }
            val (schema, identity) = IosFileMasterStateSnapshot.readSchema(snapshotPath)
            check(schema == captured.schemaVersion && identity == captured.roomIdentityHash)
            val (bytes, sha256) = IosFileMasterStateSnapshot.measure(snapshotPath)
            return IosFileMasterStateSnapshot(
                snapshotPath,
                MasterStateCaptureFacts(
                    organizationId = captured.scope.organizationId,
                    companyId = captured.scope.companyId,
                    branchId = captured.scope.branchId,
                    installationId = captured.installationId,
                    schemaVersion = captured.schemaVersion,
                    roomIdentityHash = captured.roomIdentityHash,
                    historyGeneration = captured.historyGeneration,
                    historyRecordDigest = captured.historyRecordDigest.value,
                    snapshotBytes = bytes,
                    snapshotSha256 = sha256,
                ),
            )
        } catch (failure: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) { unlink(snapshotPath) }
            throw failure
        }
    }

    override fun toString(): String = "IosLocalSetupMasterBackups([REDACTED])"

    private companion object { const val PREFIX = "capture-" }
}

/**
 * Atomic, fsynced iOS file store for sealed [CompactedArchiveSegmentV1] artifacts (#730 / Decision #6),
 * marked `NSURLIsExcludedFromBackupKey` (fail-closed, before rename) and verified via
 * [CompactedArchiveSegmentV1.verifyAndDecompress] before advancing [highestArchivedSequence].
 */
public class IosFileCompactedArchiveCustody(
    private val directoryPath: String,
) : LocalCompactedArchiveCustody {
    private val json: Json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    override suspend fun persist(installationId: DomainId, segment: CompactedArchiveSegmentV1): Boolean =
        withContext(Dispatchers.IO) {
            try {
                segment.verifyAndDecompress()
                ensureIosPrivateDir(directoryPath)
                val name = "seg-${installationId.value}-${segment.authority.epoch.value}-${segment.firstSequence}-${segment.lastSequence}.json"
                val targetPath = "$directoryPath/$name"
                val tmpPath = "$directoryPath/.tmp-$name-${DomainId.random().value}"
                val encoded = json.encodeToString(CompactedArchiveSegmentV1.serializer(), segment).encodeToByteArray()
                val fd = openWithEintr(tmpPath, O_WRONLY or O_CREAT or O_EXCL or O_NOFOLLOW, S_IRUSR or S_IWUSR)
                if (fd < 0) {
                    PosDiag.warn(
                        component = "ios.setup.compacted_archive",
                        event = "persist_open_temp_failed",
                        fields = mapOf("file" to name, "errno" to errno.toString()),
                    )
                    return@withContext false
                }
                var fdClosed = false
                try {
                    var written = 0
                    encoded.usePinned { pinned ->
                        while (written < encoded.size) {
                            val n = write(fd, pinned.addressOf(written), (encoded.size - written).toULong())
                            if (n < 0L) {
                                if (errno == EINTR) continue
                                error("write failed (errno=$errno)")
                            }
                            check(n > 0L)
                            written += n.toInt()
                        }
                    }
                    check(fsync(fd) == 0)
                    fdClosed = true
                    check(close(fd) == 0)
                    excludeFromBackup(tmpPath)
                    check(rename(tmpPath, targetPath) == 0)
                    syncDir(directoryPath)
                    true
                } catch (cancelled: CancellationException) {
                    if (!fdClosed) {
                        fdClosed = true
                        close(fd)
                    }
                    unlink(tmpPath)
                    throw cancelled
                } catch (failure: Throwable) {
                    if (!fdClosed) {
                        fdClosed = true
                        close(fd)
                    }
                    unlink(tmpPath)
                    PosDiag.warn(
                        component = "ios.setup.compacted_archive",
                        event = "persist_write_failed",
                        fields = mapOf("file" to name),
                        error = failure,
                    )
                    false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                PosDiag.warn(
                    component = "ios.setup.compacted_archive",
                    event = "persist_failed",
                    error = failure,
                )
                false
            }
        }

    override suspend fun highestArchivedSequence(installationId: DomainId, authorityEpoch: Long): Long? =
        withContext(Dispatchers.IO) {
            if (!isDir(directoryPath)) return@withContext null
            val prefix = "seg-${installationId.value}-$authorityEpoch-"
            var highest: Long? = null
            for (name in listDirEntries(directoryPath)) {
                if (!name.startsWith(prefix) || !name.endsWith(".json")) continue
                val full = "$directoryPath/$name"
                if (!isRegularFile(full)) continue
                val segment = try {
                    val text = readSmallText(full)
                    val decoded = json.decodeFromString(CompactedArchiveSegmentV1.serializer(), text)
                    decoded.verifyAndDecompress()
                    decoded
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    PosDiag.warn(
                        component = "ios.setup.compacted_archive",
                        event = "segment_verify_failed",
                        fields = mapOf("file" to name),
                        error = failure,
                    )
                    null
                } ?: continue
                if (segment.authority.epoch.value == authorityEpoch) {
                    if (highest == null || segment.lastSequence > highest!!) {
                        highest = segment.lastSequence
                    }
                }
            }
            highest
        }
}

private fun excludeFromBackup(path: String) = memScoped {
    val err = alloc<ObjCObjectVar<NSError?>>()
    check(
        NSURL.fileURLWithPath(path).setResourceValue(
            NSNumber(bool = true),
            forKey = NSURLIsExcludedFromBackupKey,
            error = err.ptr,
        ),
    ) { "Failed to set NSURLIsExcludedFromBackupKey: ${err.value?.localizedDescription ?: "unknown error"}" }
}

private fun ensureIosPrivateDir(path: String) {
    if (!pathExists(path)) {
        val trimmed = path.trimEnd('/')
        val idx = trimmed.lastIndexOf('/')
        if (idx > 0) {
            val parent = trimmed.substring(0, idx)
            if (!pathExists(parent)) ensureIosPrivateDir(parent)
        }
        val rc = mkdir(path, (S_IRUSR or S_IWUSR or S_IXUSR).toUShort())
        check(rc == 0 || isDir(path))
    }
    check(isDir(path))
    check(chmod(path, (S_IRUSR or S_IWUSR or S_IXUSR).toUShort()) == 0) {
        "Failed to set 0700 permissions on directory (errno=$errno)"
    }
    excludeFromBackup(path)
}

private fun openWithEintr(path: String, flags: Int, mode: Int = 0): Int {
    while (true) {
        val fd = if (mode != 0) open(path, flags, mode) else open(path, flags)
        if (fd >= 0 || errno != EINTR) return fd
    }
}

private fun syncDir(path: String) {
    val fd = openWithEintr(path, O_RDONLY or O_NOFOLLOW or O_DIRECTORY)
    check(fd >= 0) { "Failed to open directory for fsync (errno=$errno)" }
    try {
        check(fsync(fd) == 0) { "Directory fsync failed (errno=$errno)" }
    } finally {
        check(close(fd) == 0) { "Directory close failed (errno=$errno)" }
    }
}

private fun listDirEntries(path: String): List<String> {
    val d = opendir(path) ?: return emptyList()
    val out = mutableListOf<String>()
    try {
        while (true) {
            val e = readdir(d) ?: break
            val n = e.pointed.d_name.toKString()
            if (n != "." && n != "..") out += n
        }
    } finally {
        closedir(d)
    }
    return out
}

private fun pathExists(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0
}

private fun isDir(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0 && (st.st_mode.toInt() and S_IFMT) == S_IFDIR
}

private fun isRegularFile(path: String): Boolean = memScoped {
    val st = alloc<stat>()
    lstat(path, st.ptr) == 0 && (st.st_mode.toInt() and S_IFMT) == S_IFREG
}

private fun readSmallText(path: String): String {
    val fd = openWithEintr(path, O_RDONLY or O_NOFOLLOW)
    check(fd >= 0) { "Failed to open compacted segment (errno=$errno)" }
    return try {
        val size = memScoped {
            val st = alloc<stat>()
            check(fstat(fd, st.ptr) == 0) { "fstat failed (errno=$errno)" }
            check((st.st_mode.toInt() and S_IFMT) == S_IFREG) { "Not a regular file" }
            st.st_size
        }
        check(size in 1L..(16L * 1024L * 1024L))
        val buf = ByteArray(size.toInt())
        var done = 0
        buf.usePinned { pinned ->
            while (done < buf.size) {
                val n = read(fd, pinned.addressOf(done), (buf.size - done).toULong())
                if (n < 0L) {
                    if (errno == EINTR) continue
                    error("read failed (errno=$errno)")
                }
                check(n > 0L)
                done += n.toInt()
            }
        }
        buf.decodeToString(throwOnInvalidSequence = true)
    } finally {
        close(fd)
    }
}
