package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import com.ukkera.pos.types.DomainId
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * AES-256-GCM custody over a platform-held [SecretKey]. On Android the key is a non-exportable
 * Android Keystore key; the cipher generates every IV (randomized encryption is required).
 * Sealed layout: ivLength(1) | iv | ciphertext+tag. Never generates or replaces a key.
 */
public class JcaAesGcmMasterBackupKeyCustody(
    override val keyId: String,
    private val key: () -> SecretKey,
) : MasterBackupKeyCustody {
    override suspend fun seal(aad: ByteArray, plaintext: ByteArray): ByteArray =
        withContext(Dispatchers.Default) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(aad)
            val sealed = cipher.doFinal(plaintext)
            val iv = cipher.iv
            check(iv.size in 12..16)
            byteArrayOf(iv.size.toByte()) + iv + sealed
        }

    override suspend fun open(aad: ByteArray, sealed: ByteArray): ByteArray =
        withContext(Dispatchers.Default) {
            require(sealed.size > 1 + 12 + 16)
            val ivSize = sealed[0].toInt()
            require(ivSize in 12..16 && sealed.size > 1 + ivSize + 16)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 1, ivSize))
            cipher.updateAAD(aad)
            cipher.doFinal(sealed, 1 + ivSize, sealed.size - 1 - ivSize)
        }

    override fun toString(): String = "JcaAesGcmMasterBackupKeyCustody([REDACTED])"
}

/**
 * Private archive directory of the Master installation. Archives are published by atomic rename
 * of a fully forced partial file to a name that does not yet exist; chain heads are append-only
 * numbered files (never rewritten in place). Unknown entries are retained, never deleted.
 */
public class FileMasterBackupVault(
    private val directory: File,
    private val directorySync: DirectorySync = DEFAULT_PLATFORM_DIRECTORY_SYNC,
) : MasterBackupVault {
    init { require(directory.isAbsolute) }
    private val usingDefaultDirectorySync: Boolean = directorySync === DEFAULT_PLATFORM_DIRECTORY_SYNC

    private fun ensure(): File {
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) error("Backup directory unavailable")
        restrictToOwner(directory)
        return directory
    }

    private val delegate = CommonFileMasterBackupVault(
        object : BackupVaultFileOps {
            override suspend fun <T> runIo(block: () -> T): T = io(block)

            override fun listEntryNames(): List<String> =
                ensure().list()?.toList() ?: error("Backup directory unreadable")

            override fun listRegularFileNames(): List<String> =
                (ensure().listFiles() ?: error("Backup directory unreadable"))
                    .filter { it.isFile }
                    .map { it.name }

            override fun regularFileSize(name: String): Long = File(ensure(), name).length()

            override fun readRegularFileBytes(name: String, maxBytes: Int): ByteArray =
                readFileBytesBounded(File(ensure(), name), maxBytes)

            override fun createArchiveWriter(backupId: DomainId, suffix: String): MasterBackupArchiveWriter {
                val partial = File(ensure(), ".${backupId.value}.partial")
                check(!partial.exists() && !File(directory, backupId.value + suffix).exists())
                val output = openPrivateOutputStream(partial)
                return object : MasterBackupArchiveWriter {
                    private var done = false
                    override suspend fun append(bytes: ByteArray) = io { check(!done); output.write(bytes) }
                    override suspend fun publish() = io {
                        check(!done); done = true
                        try {
                            output.flush()
                            output.fd.sync()
                        } finally {
                            output.close()
                        }
                        val target = File(directory, backupId.value + suffix)
                        publishDurableRename(
                            source = partial,
                            target = target,
                            replaceExisting = false,
                            directorySync = directorySync,
                            usingDefaultDirectorySync = usingDefaultDirectorySync,
                        )
                    }
                    override suspend fun abort() = io {
                        if (!done) { done = true; runCatching { output.close() } }
                        if (partial.exists()) partial.delete()
                        Unit
                    }
                }
            }

            override fun openArchiveReader(backupId: DomainId, suffix: String): MasterBackupArchiveReader {
                val file = RandomAccessFile(File(ensure(), backupId.value + suffix), "r")
                return object : MasterBackupArchiveReader {
                    override suspend fun readExactly(count: Int): ByteArray = io {
                        require(count >= 0)
                        check(file.length() - file.filePointer >= count) { "Truncated archive" }
                        ByteArray(count).also { file.readFully(it) }
                    }
                    override suspend fun atEnd(): Boolean = io { file.filePointer == file.length() }
                    override suspend fun close() = io { file.close() }
                }
            }

            override fun deleteArchive(backupId: DomainId, suffix: String) {
                deleteDurableFile(
                    target = File(ensure(), backupId.value + suffix),
                    directorySync = directorySync,
                    usingDefaultDirectorySync = usingDefaultDirectorySync,
                )
            }

            override fun writeChainHeadAtomic(targetName: String, bytes: ByteArray) {
                val partial = File(ensure(), ".head.partial")
                if (partial.exists()) check(partial.delete())
                try {
                    openPrivateOutputStream(partial).use { it.write(bytes); it.flush(); it.fd.sync() }
                    publishDurableRename(
                        source = partial,
                        target = File(directory, targetName),
                        replaceExisting = false,
                        directorySync = directorySync,
                        usingDefaultDirectorySync = usingDefaultDirectorySync,
                    )
                } catch (failure: Throwable) {
                    runCatching { if (partial.exists()) partial.delete() }
                    throw failure
                }
            }

            override fun deleteSupersededChainHeads(names: List<String>) {
                for (name in names) {
                    File(directory, name).delete()
                }
            }
        },
    )

    override suspend fun archiveIds(): List<DomainId> = delegate.archiveIds()
    override suspend fun create(backupId: DomainId): MasterBackupArchiveWriter = delegate.create(backupId)
    override suspend fun open(backupId: DomainId): MasterBackupArchiveReader = delegate.open(backupId)
    override suspend fun delete(backupId: DomainId): Unit = delegate.delete(backupId)
    override suspend fun readChainHead(): ByteArray? = delegate.readChainHead()
    override suspend fun writeChainHead(bytes: ByteArray): Unit = delegate.writeChainHead(bytes)

    override fun toString(): String = "FileMasterBackupVault([REDACTED])"
}

/** A private consistent snapshot file produced by the Master's own serialized capture. */
public class FileMasterStateSnapshot(
    private val file: File,
    override val facts: MasterStateCaptureFacts,
) : MasterStateSnapshot {
    override suspend fun read(offset: Long, max: Int): ByteArray = io {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(offset)
            val size = minOf(max.toLong(), raf.length() - offset).toInt().coerceAtLeast(0)
            ByteArray(size).also { raf.readFully(it) }
        }
    }
    override suspend fun discard(): Unit = io { if (file.exists()) check(file.delete()) }
    override fun toString(): String = "FileMasterStateSnapshot([REDACTED])"

    public companion object {
        /** Native observations of a just-captured snapshot file: size and SHA-256. */
        public suspend fun measure(file: File): Pair<Long, String> = io {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read); total += read
                }
            }
            total to digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }

        /** Room identity hash and user_version read from the captured snapshot itself. */
        public suspend fun readSchema(file: File): Pair<Int, String> = io {
            openSqliteImmutableReadOnly(file.absolutePath).use { connection ->
                connection.queryLong("PRAGMA main.user_version").toInt() to
                    connection.queryText("SELECT identity_hash FROM room_master_table WHERE id=42")
            }
        }
    }
}

/**
 * Fresh/quarantined restore directory. The live Master database is never a target: this
 * directory must be separate from it. Layout: `candidate/master.db` + `candidate/held.json`
 * (HELD, never admitted), `quarantine/<id>-<n>/` for refused bytes, `.stage-<id>` while staging.
 */
public class FileMasterRestoreTarget(
    private val directory: File,
    private val directorySync: DirectorySync = DEFAULT_PLATFORM_DIRECTORY_SYNC,
) : MasterRestoreTarget, MasterHeldCandidateReceiptInspector {
    init { require(directory.isAbsolute) }
    private val usingDefaultDirectorySync: Boolean = directorySync === DEFAULT_PLATFORM_DIRECTORY_SYNC

    private fun resolve(vararg segments: String): File =
        segments.fold(directory) { acc, seg -> File(acc, seg) }

    private fun resolveList(segments: List<String>): File =
        segments.fold(directory) { acc, seg -> File(acc, seg) }

    private val delegate = CommonFileMasterRestoreTarget(
        ops = object : RestoreTargetFileOps {
            override suspend fun <T> runIo(block: () -> T): T = io(block)
            override fun rootExists(): Boolean = directory.exists()
            override fun rootIsDirectory(): Boolean = directory.isDirectory
            override fun listRootEntryNames(): List<String>? = directory.list()?.toList()
            override fun childExists(vararg segments: String): Boolean = resolve(*segments).exists()
            override fun childIsDirectory(vararg segments: String): Boolean = resolve(*segments).isDirectory
            override fun childIsRegularFile(vararg segments: String): Boolean = resolve(*segments).isFile
            override fun confirmChildAbsentNoFollow(vararg segments: String): Boolean =
                confirmFileAbsentNoFollow(resolve(*segments))
            override fun childFileSize(vararg segments: String): Long = resolve(*segments).length()
            override fun readChildBytes(maxBytes: Int, vararg segments: String): ByteArray =
                readFileBytesBounded(resolve(*segments), maxBytes)

            override fun ensurePrivateDirectory(vararg segments: String) {
                val target = resolve(*segments)
                if (!target.isDirectory) {
                    val created = if (segments.isEmpty()) target.mkdirs() || target.isDirectory else target.mkdir()
                    check(created)
                }
                restrictToOwner(target)
            }

            override fun writeChildAtomic(bytes: ByteArray, replaceExisting: Boolean, vararg segments: String) {
                val target = resolve(*segments)
                val parent = target.parentFile ?: error("Missing parent directory")
                val partial = File(parent, ".${target.name}.partial")
                if (partial.exists()) check(partial.delete())
                try {
                    openPrivateOutputStream(partial).use { it.write(bytes); it.flush(); it.fd.sync() }
                    publishDurableRename(
                        source = partial,
                        target = target,
                        replaceExisting = replaceExisting,
                        directorySync = directorySync,
                        usingDefaultDirectorySync = usingDefaultDirectorySync,
                    )
                } catch (failure: Throwable) {
                    runCatching { if (partial.exists()) partial.delete() }
                    throw failure
                }
            }

            override fun durableRename(
                sourceSegments: List<String>,
                targetSegments: List<String>,
                replaceExisting: Boolean,
            ) {
                publishDurableRename(
                    source = resolveList(sourceSegments),
                    target = resolveList(targetSegments),
                    replaceExisting = replaceExisting,
                    directorySync = directorySync,
                    usingDefaultDirectorySync = usingDefaultDirectorySync,
                )
            }

            override fun openStageWriter(stageName: String, dbName: String): RestoreStageWriter {
                val stage = File(directory, stageName)
                check(!stage.exists() && stage.mkdir())
                restrictToOwner(stage)
                val output = openPrivateOutputStream(File(stage, dbName))
                return object : RestoreStageWriter {
                    private var closed = false
                    override fun write(bytes: ByteArray) {
                        check(!closed)
                        output.write(bytes)
                    }
                    override fun syncAndClose() {
                        if (!closed) {
                            closed = true
                            try {
                                output.flush()
                                output.fd.sync()
                            } finally {
                                output.close()
                            }
                        }
                    }
                    override fun closeBestEffort() {
                        if (!closed) {
                            closed = true
                            runCatching { output.close() }
                        }
                    }
                }
            }

            override suspend fun measureStageDatabase(stageName: String, dbName: String): Pair<Long, String> =
                FileMasterStateSnapshot.measure(File(File(directory, stageName), dbName))

            override fun openStageDatabaseImmutableReadOnly(stageName: String, dbName: String): SQLiteConnection =
                openSqliteImmutableReadOnly(File(File(directory, stageName), dbName).absolutePath)

            override fun abortStage(stageName: String, dbName: String) {
                val stage = File(directory, stageName)
                val database = File(stage, dbName)
                if (database.exists() && database.length() == 0L) database.delete()
                if ((stage.list() ?: emptyArray()).isEmpty()) stage.delete()
            }
        },
        interruptedStageMarker = INTERRUPTED_STAGE_MARKER,
        maxHeldRecordBytes = MAX_HELD_RECORD_BYTES,
    )

    override suspend fun condition(): MasterRestoreTargetCondition = delegate.condition()
    override suspend fun readUnreceiptedHeldCandidateRecord(): ByteArray? = delegate.readUnreceiptedHeldCandidateRecord()
    override suspend fun abandonedStageIds(): List<String> = delegate.abandonedStageIds()
    override suspend fun quarantineAbandonedStages(): List<String> = delegate.quarantineAbandonedStages()
    override suspend fun beginStage(backupId: DomainId): MasterRestoreStage = delegate.beginStage(backupId)

    override fun toString(): String = "FileMasterRestoreTarget([REDACTED])"

    public companion object {
        public const val CANDIDATE: String = CommonFileMasterRestoreTarget.CANDIDATE
        public const val QUARANTINE: String = CommonFileMasterRestoreTarget.QUARANTINE
        public const val DATABASE: String = CommonFileMasterRestoreTarget.DATABASE
        public const val HELD: String = CommonFileMasterRestoreTarget.HELD
        public const val STAGE_PREFIX: String = CommonFileMasterRestoreTarget.STAGE_PREFIX
        public const val INTERRUPTED_STAGE_MARKER: String = "INTERRUPTED_STAGE"
        private const val MAX_HELD_RECORD_BYTES: Long = 16_384L
    }
}

private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

/** Best-effort owner-only permission on POSIX; the platform base directory already is owner-only. */
private fun restrictToOwner(file: File) {
    file.setReadable(false, false); file.setReadable(true, true)
    file.setWritable(false, false); file.setWritable(true, true)
    if (file.isDirectory) { file.setExecutable(false, false); file.setExecutable(true, true) }
}

/**
 * Creates a brand-new private file with owner-only `0600` permissions before any bytes are written
 * (avoiding the umask creation TOCTOU window on POSIX), with graceful fallback on non-POSIX or
 * pre-API-26 Android hosts.
 */
private fun openPrivateOutputStream(file: File): FileOutputStream {
    try {
        val perms = PosixFilePermissions.fromString("rw-------")
        Files.createFile(file.toPath(), PosixFilePermissions.asFileAttribute(perms))
    } catch (_: UnsupportedOperationException) {
        // Windows / non-POSIX filesystem; fall back to FileOutputStream + restrictToOwner below.
    } catch (_: LinkageError) {
        // Android API 24-25 without java.nio.file; fall back to FileOutputStream + restrictToOwner below.
    }
    return FileOutputStream(file).also { restrictToOwner(file) }
}
