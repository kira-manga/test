package com.ukkera.pos.security

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.android.files.AndroidNativeFiles
import java.io.File
import java.io.FileDescriptor
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Separate disposable DATA resources, retained by the original native reader before open.
 * Every operation uses that reader's P2 work and original guards. Nothing here issues an
 * authorization, serializes a proof, changes the original database, or exposes a SQL loan.
 */
internal class AndroidSelfOwnedHistoryWorkspace(
    private val source: AndroidSelfOwnedHistoryReadStorage,
    private val work: AndroidOwnedInstallationWork,
    private val environment: AndroidSelfOwnedEnvironment,
    private val original: OriginalNativeHistorySnapshot,
) : SelfOwnedNativeHistoryWorkspaceController , SelfOwnedHistoryWorkspaceStore {
    private enum class State { NEW, OPENING, OPEN, CLOSING, CLOSED, UNKNOWN }
    private var state = State.NEW
    private var directory: File? = null
    private var directoryCreated = false
    private var directoryRemoved = false
    private var parentStamp: Stamp? = null
    private var directoryStamp: Stamp? = null
    private var databaseStamp: Stamp? = null
    private var parentDescriptor: OwnedDescriptor? = null
    private var directoryDescriptor: OwnedDescriptor? = null
    private var databaseDescriptor: OwnedDescriptor? = null
    private val descriptors = mutableListOf<OwnedDescriptor>()
    private val statements = mutableListOf<OwnedStatement>()
    private var connection: SQLiteConnection? = null
    private var connectionCloseStarted = false
    private var encryptionKey: SecretKey? = null
    private var indexKey: SecretKey? = null
    private var workspaceHmac: Mac? = null
    private var workspaceId: ByteArray? = null
    private var noncePrefix: ByteArray? = null
    private var keyTokenPrefix: ByteArray? = null
    private var aadPrefix: ByteArray? = null
    private var exactStmt: OwnedStatement? = null
    private var floorStmt: OwnedStatement? = null
    private var orderRangeStmt: OwnedStatement? = null
    private var chunksStmt: OwnedStatement? = null
    private var existsStmt: OwnedStatement? = null
    private var insertRecordStmt: OwnedStatement? = null
    private var insertChunkStmt: OwnedStatement? = null
    private var metadataByIdStmt: OwnedStatement? = null
    private var nextNonce = 0L
    private var lastRecordId = 0L
    private val cursors = mutableSetOf<SelfOwnedNativeHistoryDataCursor>()

    override val actuallyClosedNative: Boolean get() = state == State.CLOSED

    override fun openNative() {
        known(state == State.NEW)
        state = State.OPENING
        try {
            source.requireWorkspaceNative(original)
            val random = SecureRandom()
            workspaceId = ByteArray(16).also(random::nextBytes)
            noncePrefix = ByteArray(4).also(random::nextBytes)
            keyTokenPrefix = selfOwnedEncode("history-data-index/v1", 2048) {
                id(original.lifetimeId); string(original.recordDigest.value); field(requireNotNull(workspaceId))
            }
            aadPrefix = selfOwnedEncode("history-data-chunk/v1", 1024) {
                id(original.lifetimeId); string(original.recordDigest.value); field(requireNotNull(workspaceId))
            }
            encryptionKey = KeyGenerator.getInstance("AES").apply { init(256, random) }.generateKey()
            val indexBytes = ByteArray(32).also(random::nextBytes)
            try { indexKey = SecretKeySpec(indexBytes, "HmacSHA256") } finally { indexBytes.fill(0) }
            workspaceHmac = Mac.getInstance("HmacSHA256").apply { init(requireNotNull(indexKey)) }

            val parent = environment.noBackupDirectory
            val observedParent = stamp(Os.lstat(parent.path))
            requireDirectory(observedParent, owned = false)
            known(observedParent.uid == environment.uid)
            parentStamp = observedParent
            parentDescriptor = openDirectory(parent, observedParent)
            // The fixed reserved prefix and native random suffix are never caller-selected.
            // Only a directory CREATED by this exact retained owner can later be removed.
            val name = DIRECTORY_PREFIX + requireNotNull(workspaceId).joinToString("") {
                (it.toInt() and 255).toString(16).padStart(2, '0')
            }
            val scratch = File(parent, name)
            directory = scratch
            known(lstatOrNull(scratch) == null)
            Os.mkdir(scratch.path, DIRECTORY_MODE)
            directoryCreated = true
            val observed = stamp(Os.lstat(scratch.path))
            requireDirectory(observed, owned = true)
            known(observed.device == observedParent.device)
            directoryStamp = observed
            directoryDescriptor = openDirectory(scratch, observed)
            known(androidOwnedDirectoryNames(scratch, 0, work).isEmpty())

            val database = File(scratch, DATABASE_NAME)
            databaseDescriptor = openDescriptor(database,
                OsConstants.O_RDWR or OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_NOFOLLOW,
                FILE_MODE)
            Os.fchmod(requireNotNull(databaseDescriptor).fd, FILE_MODE)
            val file = stamp(Os.fstat(requireNotNull(databaseDescriptor).fd))
            requireFile(file)
            known(file.sameIdentity(stamp(Os.lstat(database.path))))
            databaseStamp = file
            val driver = BundledSQLiteDriver()
            known(!driver.hasConnectionPool)
            connection = driver.open(database.path, SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW)
            checkFootprint(active = true)
            // Disposable per-read scratch workspace is never reopened after crash; keep rollback
            // journal in memory and avoid fsync/journal-file create/unlink churn per batch.
            known(scalarText("PRAGMA journal_mode=MEMORY") == "memory")
            execute("PRAGMA synchronous=OFF")
            known(scalarLong("PRAGMA synchronous") == 0L)
            known(scalarText("PRAGMA locking_mode=EXCLUSIVE") == "exclusive")
            execute("PRAGMA temp_store=MEMORY")
            known(scalarLong("PRAGMA temp_store") == 2L)
            execute("PRAGMA cache_size=-16384")
            known(scalarLong("PRAGMA cache_size") == -16384L)
            known(scalarLong("PRAGMA mmap_size=0") == 0L)
            known(scalarLong("PRAGMA mmap_size") == 0L)
            execute("PRAGMA foreign_keys=ON")
            known(scalarLong("PRAGMA foreign_keys") == 1L)
            verifyOnlyScratchMain(database.path)
            execute("CREATE TABLE records (record_id INTEGER PRIMARY KEY, partition INTEGER NOT NULL, " +
                "key_token BLOB NOT NULL CHECK(length(key_token)=32), sequence INTEGER NOT NULL CHECK(sequence>=0), " +
                "ordinal INTEGER NOT NULL CHECK(ordinal>=0), payload_size INTEGER NOT NULL CHECK(payload_size BETWEEN 0 AND 5242880), " +
                "key_size INTEGER NOT NULL CHECK(key_size BETWEEN 0 AND 1024), key_envelope BLOB NOT NULL)")
            execute("CREATE UNIQUE INDEX record_key ON records(partition,key_token,sequence,ordinal)")
            execute("CREATE INDEX record_order ON records(partition,sequence,ordinal,key_token)")
            // Keep the ordered key index separate from large encrypted payloads.
            // Seeking a key can then avoid reading unrelated overflow pages.
            execute("CREATE TABLE chunks (record_id INTEGER NOT NULL REFERENCES records(record_id), " +
                "ordinal INTEGER NOT NULL CHECK(ordinal>=0), envelope BLOB NOT NULL, " +
                "PRIMARY KEY(record_id,ordinal))")
            exactStmt = prepareReusable(EXACT_SQL)
            floorStmt = prepareReusable(FLOOR_SQL)
            orderRangeStmt = prepareReusable(ORDER_RANGE_SQL)
            chunksStmt = prepareReusable(SELECT_CHUNKS_SQL)
            existsStmt = prepareReusable(EXISTS_SQL)
            insertRecordStmt = prepareReusable(INSERT_RECORD_SQL)
            insertChunkStmt = prepareReusable(INSERT_CHUNK_SQL)
            metadataByIdStmt = prepareReusable(METADATA_BY_ID_SQL)
            state = State.OPEN
            guard()
        } catch (failure: Throwable) {
            try { closeNative() } catch (_: Throwable) { work.nativeClosureUnknown() }
            throw failure
        }
    }

    override suspend fun append(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, payload: ByteArray): SelfOwnedNativeHistoryDataRecord = dataWork {
        inputKey(key); input(sequence >= 0 && ordinal >= 0 && payload.size <= MAX_PAYLOAD)
        val ownedKey = key.copyOf()
        val ownedPayload = try { payload.copyOf() } catch (failure: Throwable) { ownedKey.fill(0); throw failure }
        task(clear = { ownedKey.fill(0); ownedPayload.fill(0) }, dispose = { it.clear() }) {
            appendTransaction(dispose = { it.clear() }) {
                appendNative(partition, ownedKey, sequence, ordinal, ownedPayload,
                    requireNotNull(existsStmt), requireNotNull(insertRecordStmt), requireNotNull(insertChunkStmt))
            }
        }
    }

    override suspend fun appendBatch(writes: List<SelfOwnedNativeHistoryDataEntry>): Unit = dataWork {
        val owned = copyNativeHistoryDataEntries(writes)
        task(clear = { owned.forEach { it.clear() } }) {
            appendTransaction {
                val duplicate = requireNotNull(existsStmt)
                val insertRecord = requireNotNull(insertRecordStmt)
                val insertChunk = requireNotNull(insertChunkStmt)
                for (write in owned) {
                    work.requireActive()
                    appendNative(write.partition, write.key, write.sequence, write.ordinal, write.payload,
                        duplicate, insertRecord, insertChunk).clear()
                }
            }
        }
    }

    override suspend fun matchesBatch(expected: List<SelfOwnedNativeHistoryDataEntry>): Boolean = dataWork {
        val owned = copyNativeHistoryDataEntries(expected, SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES)
        task(clear = { owned.forEach { it.clear() } }) {
            val lookupStmt = requireNotNull(exactStmt)
            val chunkStmt = requireNotNull(chunksStmt)
            owned.all { entry ->
                work.requireActive()
                val record = lookup(entry.partition, entry.key, EXACT_SQL, entry.sequence, entry.ordinal,
                    reusable = lookupStmt) ?: return@all false
                try {
                    if (record.payloadBytes != entry.payload.size) return@all false
                    val actual = readVerifiedSingleChunk(record, entry.key.size, reusableChunk = chunkStmt)
                    try { actual.contentEquals(entry.payload) } finally { actual.fill(0) }
                } finally { record.clear() }
            }
        }
    }

    override suspend fun readSmallPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int?, bytes: Int): ByteArray? = dataWork {
        inputKey(key)
        input(sequence >= 0 && (ordinal == null || ordinal >= 0) && bytes in 0..MAX_CHUNK)
        val owned = key.copyOf()
        task(clear = { owned.fill(0) }, dispose = { it?.fill(0) }) {
            val sql = if (ordinal == null) FLOOR_SQL else EXACT_SQL
            val stmt = if (ordinal == null) requireNotNull(floorStmt) else requireNotNull(exactStmt)
            val record = lookup(partition, owned, sql, sequence, ordinal, reusable = stmt) ?: return@task null
            try {
                known(record.payloadBytes == bytes && record.chunkCount == 1)
                readVerifiedSingleChunk(record, owned.size, reusableChunk = requireNotNull(chunksStmt))
            } finally { record.clear() }
        }
    }

    override suspend fun readExactPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, maximumBytes: Int): SelfOwnedNativeHistoryDataPayload? = dataWork {
        inputKey(key)
        input(sequence >= 0L && ordinal >= 0 && maximumBytes in 1..MAX_CHUNK)
        val owned = key.copyOf()
        task(clear = { owned.fill(0) }, dispose = { it?.clear() }) {
            val record = lookup(partition, owned, EXACT_SQL, sequence, ordinal, reusable = requireNotNull(exactStmt))
                ?: return@task null
            try {
                known(record.sequence == sequence && record.ordinal == ordinal)
                selectedPayload(record, owned.size, maximumBytes, reusableChunk = requireNotNull(chunksStmt))
            } finally { record.clear() }
        }
    }

    override suspend fun readExactPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequences: LongArray, ordinals: IntArray, maximumBytes: Int): List<SelfOwnedNativeHistoryDataPayload?> = dataWork {
        inputKey(key)
        input(validNativeHistoryExactPayloads(sequences, ordinals, maximumBytes))
        val ownedKey = key.copyOf()
        val ownedSequences = sequences.copyOf()
        val ownedOrdinals = ordinals.copyOf()
        task(clear = { ownedKey.fill(0); ownedSequences.fill(0L); ownedOrdinals.fill(0) },
            dispose = { values -> values.forEach { it?.clear() } }) {
            input(validNativeHistoryExactPayloads(ownedSequences, ownedOrdinals, maximumBytes))
            val token = keyTokenFor(partition, ownedKey)
            try {
                val lookupStmt = requireNotNull(exactStmt)
                val chunkStmt = requireNotNull(chunksStmt)
                collectNativeHistoryExactPayloads(ownedSequences.size) { index ->
                    work.requireActive()
                    val sequence = ownedSequences[index]
                    val ordinal = ownedOrdinals[index]
                    lookup(partition, ownedKey, EXACT_SQL, sequence, ordinal,
                        reusable = lookupStmt, precomputedToken = token)?.let { record ->
                        try {
                            known(record.sequence == sequence && record.ordinal == ordinal)
                            selectedPayload(record, ownedKey.size, maximumBytes, reusableChunk = chunkStmt)
                        } finally { record.clear() }
                    }
                }
            } finally { token.fill(0) }
        }
    }

    override suspend fun readFloorPayload(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long, maximumBytes: Int): SelfOwnedNativeHistoryDataPayload? = dataWork {
        inputKey(key)
        input(beforeSequenceExclusive > 0L && maximumBytes in 1..MAX_CHUNK * SelfOwnedNativeHistoryWorkspace.MAX_BATCH_CHUNKS)
        val owned = key.copyOf()
        task(clear = { owned.fill(0) }, dispose = { it?.clear() }) {
            val record = lookup(partition, owned, FLOOR_SQL, beforeSequenceExclusive, null,
                reusable = requireNotNull(floorStmt)) ?: return@task null
            try { selectedPayload(record, owned.size, maximumBytes, reusableChunk = requireNotNull(chunksStmt)) }
            finally { record.clear() }
        }
    }

    override suspend fun readFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        cuts: LongArray, maximumBytes: IntArray): List<SelfOwnedNativeHistoryDataPayload?> = dataWork {
        inputKey(key)
        input(validNativeHistoryFloorCuts(cuts, maximumBytes))
        val ownedCuts = cuts.copyOf()
        val ownedLimits = maximumBytes.copyOf()
        val ownedKey = key.copyOf()
        task(clear = { ownedKey.fill(0); ownedCuts.fill(0L); ownedLimits.fill(0) },
            dispose = { values -> values.forEach { it?.clear() } }) {
            input(validNativeHistoryFloorCuts(ownedCuts, ownedLimits))
            val token = keyTokenFor(partition, ownedKey)
            try {
                val lookupStmt = requireNotNull(floorStmt)
                val chunkStmt = requireNotNull(chunksStmt)
                collectNativeHistoryFloorPayloads(ownedCuts, ownedLimits, { cut ->
                    work.requireActive()
                    lookup(partition, ownedKey, FLOOR_SQL, cut, null,
                        reusable = lookupStmt, precomputedToken = token)
                }) { record, limit ->
                    selectedPayload(record, ownedKey.size, limit, reusableChunk = chunkStmt)
                }
            } finally { token.fill(0) }
        }
    }

    override suspend fun readKeyFloorPayloads(partition: SelfOwnedNativeHistoryDataPartition, keys: List<ByteArray>,
        beforeSequenceExclusive: Long, maximumBytes: Int): List<SelfOwnedNativeHistoryDataPayload?> = dataWork {
        input(validNativeHistoryKeyFloors(keys, beforeSequenceExclusive, maximumBytes))
        val owned = keys.map { it.copyOf() }
        task(clear = { owned.forEach { it.fill(0) } }, dispose = { values -> values.forEach { it?.clear() } }) {
            input(validNativeHistoryKeyFloors(owned, beforeSequenceExclusive, maximumBytes))
            val lookupStmt = requireNotNull(floorStmt)
            val chunkStmt = requireNotNull(chunksStmt)
            collectNativeHistoryKeyFloorPayloads(owned) { key ->
                work.requireActive()
                lookup(partition, key, FLOOR_SQL, beforeSequenceExclusive, null,
                    reusable = lookupStmt)?.let { record ->
                    try { selectedPayload(record, key.size, maximumBytes, reusableChunk = chunkStmt) }
                    finally { record.clear() }
                }
            }
        }
    }

    private fun selectedPayload(record: SelfOwnedNativeHistoryDataRecord, keyBytes: Int,
        maximumBytes: Int, reusableChunk: OwnedStatement? = null): SelfOwnedNativeHistoryDataPayload {
        known(record.payloadBytes in 1..maximumBytes)
        // lookup authenticated this exact descriptor and key in this native task.
        val metadata = Metadata(record.recordId, record.partition, record.keyToken, record.sequence,
            record.ordinal, record.payloadBytes, keyBytes)
        val bytes = readChunkRange(metadata, 0, record.chunkCount, reusableChunk)
        return SelfOwnedNativeHistoryDataPayload(record.sequence, record.ordinal, bytes)
    }

    private fun readVerifiedSingleChunk(record: SelfOwnedNativeHistoryDataRecord, keyBytes: Int,
        reusableChunk: OwnedStatement? = null): ByteArray {
        // lookup authenticated this exact descriptor and key in this native task.
        known(record.chunkCount == 1)
        val metadata = Metadata(record.recordId, record.partition, record.keyToken, record.sequence,
            record.ordinal, record.payloadBytes, keyBytes)
        return readChunkRange(metadata, 0, 1, reusableChunk)
    }

    override suspend fun readOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, count: Int, bytes: Int): List<ByteArray>? = dataWork {
        inputKey(key)
        input(validNativeHistorySmallPayloadRun(sequence, firstOrdinal, count, bytes))
        val owned = key.copyOf()
        task(clear = { owned.fill(0) }, dispose = { values -> values?.forEach { it.fill(0) } }) {
            val token = keyTokenFor(partition, owned)
            try {
                val lookupStmt = requireNotNull(exactStmt)
                val chunkStmt = requireNotNull(chunksStmt)
                collectNativeHistorySmallPayloadRun(firstOrdinal, count) { ordinal ->
                    work.requireActive()
                    val record = lookup(partition, owned, EXACT_SQL, sequence, ordinal,
                        reusable = lookupStmt, precomputedToken = token)
                        ?: return@collectNativeHistorySmallPayloadRun null
                    try {
                        known(record.payloadBytes == bytes && record.chunkCount == 1)
                        readVerifiedSingleChunk(record, owned.size, reusableChunk = chunkStmt)
                    } finally { record.clear() }
                }
            } finally { token.fill(0) }
        }
    }

    override suspend fun readOrderedSmallPayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, firstOrdinal: Int, expectedBytes: IntArray): List<ByteArray>? = dataWork {
        inputKey(key)
        input(validNativeHistoryVariableSmallPayloadRun(sequence, firstOrdinal, expectedBytes))
        val owned = key.copyOf()
        val ownedSizes = expectedBytes.copyOf()
        task(clear = { owned.fill(0); ownedSizes.fill(0) }, dispose = { values -> values?.forEach { it.fill(0) } }) {
            input(validNativeHistoryVariableSmallPayloadRun(sequence, firstOrdinal, ownedSizes))
            val token = keyTokenFor(partition, owned)
            try {
                val lookupStmt = requireNotNull(exactStmt)
                val chunkStmt = requireNotNull(chunksStmt)
                collectNativeHistorySmallPayloadRun(firstOrdinal, ownedSizes.size) { ordinal ->
                    work.requireActive()
                    val expectedSize = ownedSizes[ordinal - firstOrdinal]
                    val record = lookup(partition, owned, EXACT_SQL, sequence, ordinal,
                        reusable = lookupStmt, precomputedToken = token)
                        ?: return@collectNativeHistorySmallPayloadRun null
                    try {
                        known(record.payloadBytes == expectedSize && record.chunkCount == 1)
                        readVerifiedSingleChunk(record, owned.size, reusableChunk = chunkStmt)
                    } finally { record.clear() }
                }
            } finally { token.fill(0) }
        }
    }

    override suspend fun readOrderedRangePayloads(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        fromSequence: Long, fromOrdinal: Int, maximumRecords: Int, maximumRecordBytes: Int,
        maximumTotalBytes: Int): List<SelfOwnedNativeHistoryDataPayload> = dataWork {
        inputKey(key)
        input(validNativeHistoryOrderedRangePayloads(fromSequence, fromOrdinal, maximumRecords,
            maximumRecordBytes, maximumTotalBytes))
        val owned = key.copyOf()
        task(clear = { owned.fill(0) }, dispose = { values -> values.forEach { it.clear() } }) {
            val token = keyTokenFor(partition, owned)
            val result = ArrayList<SelfOwnedNativeHistoryDataPayload>()
            var totalBytes = 0L
            var previousSequence = -1L
            var previousOrdinal = -1
            try {
                val rangeStmt = requireNotNull(orderRangeStmt).value
                val chunkStmt = requireNotNull(chunksStmt)
                try {
                    rangeStmt.bindLong(1, partition.tag.toLong())
                    rangeStmt.bindBlob(2, token)
                    rangeStmt.bindLong(3, fromSequence)
                    rangeStmt.bindLong(4, fromOrdinal.toLong())
                    rangeStmt.bindLong(5, maximumRecords.toLong())
                    while (rangeStmt.step()) {
                        work.requireActive()
                        val record = readRecord(rangeStmt, partition, owned, verifiedToken = token)
                        try {
                            known(record.sequence > fromSequence ||
                                (record.sequence == fromSequence && record.ordinal >= fromOrdinal))
                            if (previousSequence >= 0L) {
                                known(record.sequence > previousSequence ||
                                    (record.sequence == previousSequence && record.ordinal > previousOrdinal))
                            }
                            known(record.payloadBytes in 1..maximumRecordBytes && record.chunkCount == 1)
                            if (result.isNotEmpty() && totalBytes + record.payloadBytes > maximumTotalBytes) break
                            val bytes = readVerifiedSingleChunk(record, owned.size, reusableChunk = chunkStmt)
                            result += SelfOwnedNativeHistoryDataPayload(record.sequence, record.ordinal, bytes)
                            totalBytes += bytes.size
                            previousSequence = record.sequence
                            previousOrdinal = record.ordinal
                        } finally { record.clear() }
                    }
                } finally { rangeStmt.reset(); rangeStmt.clearBindings() }
                result
            } catch (failure: Throwable) {
                result.forEach { it.clear() }
                throw failure
            } finally { token.fill(0) }
        }
    }

    private fun <T : Any> appendTransaction(dispose: (T) -> Unit = {}, write: () -> T): T {
        known(!requireNotNull(connection).inTransaction())
        val previousId = lastRecordId
        var value: T? = null
        var committed = false
        try {
            execute("BEGIN IMMEDIATE TRANSACTION")
            known(requireNotNull(connection).inTransaction())
            val result = write().also { value = it }
            execute("COMMIT")
            known(!requireNotNull(connection).inTransaction())
            committed = true
            return result
        } finally {
            if (!committed) {
                value?.let(dispose)
                if (connection?.inTransaction() == true) {
                    try {
                        execute("ROLLBACK")
                        known(!requireNotNull(connection).inTransaction())
                        lastRecordId = previousId
                    } catch (failure: Throwable) { source.denyWorkspaceUseAndRequestClose(); throw failure }
                } else source.denyWorkspaceUseAndRequestClose()
                // The encryption nonce counter is consumed even when the write rolls back.
            }
        }
    }

    private fun appendNative(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int, payload: ByteArray,
        reusableDuplicate: OwnedStatement? = null,
        reusableInsertRecord: OwnedStatement? = null,
        reusableInsertChunk: OwnedStatement? = null): SelfOwnedNativeHistoryDataRecord {
        known(requireNotNull(connection).inTransaction() && lastRecordId < Long.MAX_VALUE)
        val recordId = lastRecordId + 1
        val token = keyTokenFor(partition, key)
        val metadata = Metadata(recordId, partition, token, sequence, ordinal, payload.size, key.size)
        try {
            // Reject duplicates rather than update/replace an immutable record.
            if (reusableDuplicate != null) {
                val stmt = reusableDuplicate.value
                try {
                    stmt.bindLong(1, partition.tag.toLong())
                    stmt.bindBlob(2, token)
                    stmt.bindLong(3, sequence)
                    stmt.bindLong(4, ordinal.toLong())
                    if (stmt.step()) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
                } finally { stmt.reset(); stmt.clearBindings() }
            } else {
                val duplicate = query(EXISTS_SQL, listOf(Number(partition.tag.toLong()), Bytes(token), Number(sequence), Number(ordinal.toLong())))
                try { if (duplicate.value.step()) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT) }
                finally { duplicate.closeActual() }
            }
            val keyEnvelope = encrypt(metadata, KEY_DOMAIN, 0, key, 0, key.size)
            try {
                if (reusableInsertRecord != null) {
                    val stmt = reusableInsertRecord.value
                    try {
                        stmt.bindLong(1, recordId)
                        stmt.bindLong(2, partition.tag.toLong())
                        stmt.bindBlob(3, token)
                        stmt.bindLong(4, sequence)
                        stmt.bindLong(5, ordinal.toLong())
                        stmt.bindLong(6, payload.size.toLong())
                        stmt.bindLong(7, key.size.toLong())
                        stmt.bindBlob(8, keyEnvelope)
                        known(!stmt.step())
                    } finally { stmt.reset(); stmt.clearBindings() }
                } else {
                    val insert = query(INSERT_RECORD_SQL, listOf(Number(recordId), Number(partition.tag.toLong()), Bytes(token),
                        Number(sequence), Number(ordinal.toLong()), Number(payload.size.toLong()), Number(key.size.toLong()), Bytes(keyEnvelope)))
                    try { known(!insert.value.step()) } finally { insert.closeActual() }
                }
            } finally { keyEnvelope.fill(0) }
            var offset = 0
            var chunk = 0
            while (offset < payload.size) {
                work.requireActive()
                val size = minOf(MAX_CHUNK, payload.size - offset)
                val envelope = encrypt(metadata, PAYLOAD_DOMAIN, chunk, payload, offset, size)
                try {
                    if (reusableInsertChunk != null) {
                        val stmt = reusableInsertChunk.value
                        try {
                            stmt.bindLong(1, recordId)
                            stmt.bindLong(2, chunk.toLong())
                            stmt.bindBlob(3, envelope)
                            known(!stmt.step())
                        } finally { stmt.reset(); stmt.clearBindings() }
                    } else {
                        val insert = query(INSERT_CHUNK_SQL,
                            listOf(Number(recordId), Number(chunk.toLong()), Bytes(envelope)))
                        try { known(!insert.value.step()) } finally { insert.closeActual() }
                    }
                } finally { envelope.fill(0) }
                offset += size; chunk++
            }
            lastRecordId = recordId
            return record(metadata, key)
        } finally { token.fill(0) }
    }

    override suspend fun exact(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        sequence: Long, ordinal: Int): SelfOwnedNativeHistoryDataRecord? = dataWork {
        inputKey(key); input(sequence >= 0 && ordinal >= 0)
        val owned = key.copyOf()
        task(clear = { owned.fill(0) }, dispose = { it?.clear() }) {
            lookup(partition, owned, EXACT_SQL, sequence, ordinal, reusable = requireNotNull(exactStmt))
        }
    }

    override suspend fun floor(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray,
        beforeSequenceExclusive: Long): SelfOwnedNativeHistoryDataRecord? = dataWork {
        inputKey(key); input(beforeSequenceExclusive >= 0)
        val owned = key.copyOf()
        task(clear = { owned.fill(0) }, dispose = { it?.clear() }) {
            lookup(partition, owned, FLOOR_SQL, beforeSequenceExclusive, null, reusable = requireNotNull(floorStmt))
        }
    }

    private fun lookup(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray, sql: String,
        sequence: Long, ordinal: Int?, reusable: OwnedStatement? = null,
        precomputedToken: ByteArray? = null): SelfOwnedNativeHistoryDataRecord? {
        val ownedToken = if (precomputedToken == null) keyTokenFor(partition, key) else null
        val token = precomputedToken ?: checkNotNull(ownedToken)
        try {
            if (reusable != null) {
                val stmt = reusable.value
                var value: SelfOwnedNativeHistoryDataRecord? = null
                try {
                    stmt.bindLong(1, partition.tag.toLong())
                    stmt.bindBlob(2, token)
                    stmt.bindLong(3, sequence)
                    if (ordinal != null) stmt.bindLong(4, ordinal.toLong())
                    if (!stmt.step()) return null
                    val found = readRecord(stmt, partition, key, verifiedToken = token)
                    value = found
                    try {
                        known(if (ordinal == null) found.sequence < sequence else found.sequence == sequence && found.ordinal == ordinal)
                        known(!stmt.step()); return found
                    } catch (failure: Throwable) { found.clear(); throw failure }
                } finally {
                    try { stmt.reset(); stmt.clearBindings() }
                    catch (failure: Throwable) { value?.clear(); throw failure }
                }
            }
            val parameters = listOf(Number(partition.tag.toLong()), Bytes(token), Number(sequence)) +
                if (ordinal == null) emptyList() else listOf(Number(ordinal.toLong()))
            val statement = query(sql, parameters)
            var value: SelfOwnedNativeHistoryDataRecord? = null
            try {
                if (!statement.value.step()) return null
                val found = readRecord(statement.value, partition, key, verifiedToken = token)
                value = found
                try {
                    known(if (ordinal == null) found.sequence < sequence else found.sequence == sequence && found.ordinal == ordinal)
                    known(!statement.value.step()); return found
                }
                catch (failure: Throwable) { found.clear(); throw failure }
            } finally {
                try { statement.closeActual() }
                catch (failure: Throwable) { value?.clear(); throw failure }
            }
        } finally { ownedToken?.fill(0) }
    }

    override suspend fun discardDerived(key: ByteArray) {
        inputKey(key)
        val owned = key.copyOf()
        try {
            while (true) {
                val complete = dataWork {
                    val batchKey = owned.copyOf()
                    task(clear = { batchKey.fill(0) }) { discardDerivedBatchNative(batchKey) }
                }
                if (complete) return
            }
        } finally { owned.fill(0) }
    }

    private fun discardDerivedBatchNative(key: ByteArray): Boolean {
        val partition = SelfOwnedNativeHistoryDataPartition.DERIVED
        if (cursors.any { !it.closed && it.partition == partition &&
                (it.exactKey == null || it.exactKey.contentEquals(key)) })
            selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val token = keyTokenFor(partition, key)
        var committed = false
        try {
            execute("BEGIN IMMEDIATE TRANSACTION")
            known(requireNotNull(connection).inTransaction())
            // One authenticated descriptor at a time. No IN-list, temporary row-id estate
            // or unbounded plaintext metadata collection is used for a large sort run.
            // Every batch gets a separately admitted fixed-deadline native operation;
            // progress never refreshes the watchdog inside an unfinished native call.
            var deleted = 0
            var complete = false
            while (deleted < MAX_PAGE) {
                work.requireActive()
                val select = query(SELECT_METADATA + " FROM records INDEXED BY record_key " +
                    "WHERE partition=? AND key_token=? ORDER BY sequence,ordinal LIMIT 1",
                    listOf(Number(partition.tag.toLong()), Bytes(token)))
                val id: Long
                try {
                    if (!select.value.step()) { complete = true; break }
                    val value = readRecord(select.value, partition, key)
                    try { id = value.recordId; known(!select.value.step()) }
                    finally { value.clear() }
                } finally { select.closeActual() }
                val chunks = query("DELETE FROM chunks WHERE record_id=?", listOf(Number(id)))
                try { known(!chunks.value.step()) } finally { chunks.closeActual() }
                val record = query("DELETE FROM records WHERE record_id=? AND partition=? AND key_token=?",
                    listOf(Number(id), Number(partition.tag.toLong()), Bytes(token)))
                try { known(!record.value.step()) } finally { record.closeActual() }
                deleted++
            }
            execute("COMMIT")
            known(!requireNotNull(connection).inTransaction())
            committed = true
            // lastRecordId and nextNonce intentionally survive deletion. Neither a new
            // run nor a failed transaction can reuse a prior authenticated coordinate.
            return complete
        } finally {
            token.fill(0)
            if (!committed && connection?.inTransaction() == true) {
                try { execute("ROLLBACK"); known(!requireNotNull(connection).inTransaction()) }
                catch (failure: Throwable) { source.denyWorkspaceUseAndRequestClose(); throw failure }
            }
        }
    }

    override suspend fun openCursor(partition: SelfOwnedNativeHistoryDataPartition,
        key: ByteArray?): SelfOwnedNativeHistoryDataCursor = dataWork {
        if (key != null) inputKey(key)
        val owned = key?.copyOf()
        task(clear = { owned?.fill(0) }, dispose = { closeCursorNative(it) }) {
            if (cursors.size >= MAX_CURSORS) selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED)
            val copied = owned?.copyOf()
            val keyed = if (copied == null) null else try { keyTokenFor(partition, copied) }
                catch (failure: Throwable) { copied.fill(0); throw failure }
            SelfOwnedNativeHistoryDataCursor(this, partition, lastRecordId, keyed, copied).also { cursors += it }
        }
    }

    override suspend fun nextPage(cursor: SelfOwnedNativeHistoryDataCursor): List<SelfOwnedNativeHistoryDataRecord> =
        dataWork { task(dispose = { page -> page.forEach { it.clear() } }) { nextPageNative(cursor) } }

    private fun nextPageNative(cursor: SelfOwnedNativeHistoryDataCursor): List<SelfOwnedNativeHistoryDataRecord> {
        requireCursor(cursor)
        if (cursor.ended) return emptyList()
        val filtered = cursor.keyToken != null
        val started = cursor.lastKeyToken != null
        val sql = SELECT_METADATA + " FROM records INDEXED BY " + (if (filtered) "record_key" else "record_order") +
            " WHERE partition=? AND record_id<=?" + (if (filtered) " AND key_token=?" else "") +
            (if (!started) "" else if (filtered) " AND (sequence,ordinal)>(?,?)" else " AND (sequence,ordinal,key_token)>(?,?,?)") +
            " ORDER BY sequence,ordinal,key_token LIMIT 64"
        val parameters = mutableListOf<Parameter>(Number(cursor.partition.tag.toLong()), Number(cursor.highWater))
        if (filtered) parameters += Bytes(requireNotNull(cursor.keyToken))
        if (started) {
            parameters += Number(cursor.lastSequence); parameters += Number(cursor.lastOrdinal.toLong())
            if (!filtered) parameters += Bytes(requireNotNull(cursor.lastKeyToken))
        }
        val statement = query(sql, parameters)
        val page = mutableListOf<SelfOwnedNativeHistoryDataRecord>()
        try {
            while (statement.value.step()) {
                known(page.size < MAX_PAGE)
                val value = readRecord(statement.value, cursor.partition, cursor.exactKey)
                try {
                    known(value.recordId <= cursor.highWater)
                    val previous = page.lastOrNull()
                    val previousToken = previous?.keyToken ?: cursor.lastKeyToken
                    if (previousToken != null) {
                        val previousSequence = previous?.sequence ?: cursor.lastSequence
                        val previousOrdinal = previous?.ordinal ?: cursor.lastOrdinal
                        known(value.sequence > previousSequence || value.sequence == previousSequence &&
                            (value.ordinal > previousOrdinal || value.ordinal == previousOrdinal &&
                                compareTokens(value.keyToken, previousToken) > 0))
                    }
                    page += value
                } catch (failure: Throwable) { value.clear(); throw failure }
            }
            if (page.isEmpty()) cursor.ended = true
            else {
                val last = page.last()
                cursor.lastSequence = last.sequence; cursor.lastOrdinal = last.ordinal
                cursor.lastKeyToken?.fill(0); cursor.lastKeyToken = last.keyToken.copyOf()
            }
            return page
        } catch (failure: Throwable) { page.forEach { it.clear() }; throw failure }
        finally {
            try { statement.closeActual() }
            catch (failure: Throwable) { page.forEach { it.clear() }; throw failure }
        }
    }

    override suspend fun closeCursor(cursor: SelfOwnedNativeHistoryDataCursor): Unit =
        dataWork { task { closeCursorNative(cursor) } }

    private fun closeCursorNative(cursor: SelfOwnedNativeHistoryDataCursor) {
        known(cursor.controller === this)
        if (cursor.closed) return
        known(cursors.remove(cursor))
        cursor.closed = true; cursor.clear()
    }

    private fun requireCursor(cursor: SelfOwnedNativeHistoryDataCursor) {
        known(cursor.controller === this && !cursor.closed && cursor in cursors && cursor.highWater <= lastRecordId)
    }

    override suspend fun readPayloadChunk(record: SelfOwnedNativeHistoryDataRecord,
        chunkOrdinal: Int): ByteArray = dataWork {
        input(record.controller === this && chunkOrdinal >= 0 && chunkOrdinal < record.chunkCount)
        task(dispose = { it.fill(0) }) { readChunkNative(record, chunkOrdinal) }
    }

    override suspend fun readPayloadBatch(record: SelfOwnedNativeHistoryDataRecord,
        firstOrdinal: Int, chunkCount: Int): ByteArray = dataWork {
        input(record.controller === this && firstOrdinal in 0 until record.chunkCount &&
            chunkCount in 1..SelfOwnedNativeHistoryWorkspace.MAX_BATCH_CHUNKS &&
            chunkCount <= record.chunkCount - firstOrdinal)
        task(dispose = { it.fill(0) }) {
            withCheckedRecord(record) { readChunkRange(it, firstOrdinal, chunkCount, requireNotNull(chunksStmt)) }
        }
    }

    private fun readChunkNative(record: SelfOwnedNativeHistoryDataRecord, chunkOrdinal: Int): ByteArray =
        withCheckedRecord(record) { readChunkRange(it, chunkOrdinal, 1, requireNotNull(chunksStmt)) }

    private fun <T> withCheckedRecord(record: SelfOwnedNativeHistoryDataRecord, use: (Metadata) -> T): T {
        val stmt = requireNotNull(metadataByIdStmt).value
        val metadata: Metadata
        try {
            stmt.bindLong(1, record.recordId)
            known(stmt.step())
            val current = readRecord(stmt, record.partition, null)
            try {
                val key = current.keyBytes()
                try {
                    known(current.recordId == record.recordId && current.sequence == record.sequence && current.ordinal == record.ordinal &&
                        current.payloadBytes == record.payloadBytes && current.keyToken.contentEquals(record.keyToken) && record.matchesKey(key))
                    metadata = Metadata(current.recordId, current.partition, current.keyToken.copyOf(), current.sequence,
                        current.ordinal, current.payloadBytes, key.size)
                } finally { key.fill(0) }
                known(!stmt.step())
            } finally { current.clear() }
        } finally { stmt.reset(); stmt.clearBindings() }
        return try { use(metadata) } finally { metadata.token.fill(0) }
    }

    private fun readChunkRange(metadata: Metadata, firstOrdinal: Int, chunkCount: Int,
        reusable: OwnedStatement? = null): ByteArray {
        if (reusable != null) {
            val stmt = reusable.value
            var plaintext: ByteArray? = null
            try {
                stmt.bindLong(1, metadata.id)
                stmt.bindLong(2, firstOrdinal.toLong())
                stmt.bindLong(3, (firstOrdinal + chunkCount).toLong())
                val bytes = assembleNativeHistoryPayloadBatch(metadata.size, firstOrdinal, chunkCount) { ordinal ->
                    work.requireActive()
                    known(stmt.step() && integer(stmt, 0) == ordinal.toLong())
                    val size = minOf(MAX_CHUNK, metadata.size - ordinal * MAX_CHUNK)
                    val envelope = boundedBlob(stmt, 1, 2, size + ENVELOPE_OVERHEAD)
                    try { decrypt(metadata, PAYLOAD_DOMAIN, ordinal, size, envelope) } finally { envelope.fill(0) }
                }
                plaintext = bytes
                known(!stmt.step())
                return bytes
            } catch (failure: Throwable) {
                plaintext?.fill(0)
                throw failure
            } finally {
                try { stmt.reset(); stmt.clearBindings() }
                catch (failure: Throwable) { plaintext?.fill(0); throw failure }
            }
        }
        val statement = query(
            SELECT_CHUNKS_SQL,
            listOf(Number(metadata.id), Number(firstOrdinal.toLong()), Number((firstOrdinal + chunkCount).toLong())),
        )
        var plaintext: ByteArray? = null
        try {
            val bytes = assembleNativeHistoryPayloadBatch(metadata.size, firstOrdinal, chunkCount) { ordinal ->
                work.requireActive()
                known(statement.value.step() && integer(statement.value, 0) == ordinal.toLong())
                val size = minOf(MAX_CHUNK, metadata.size - ordinal * MAX_CHUNK)
                val envelope = boundedBlob(statement.value, 1, 2, size + ENVELOPE_OVERHEAD)
                try { decrypt(metadata, PAYLOAD_DOMAIN, ordinal, size, envelope) } finally { envelope.fill(0) }
            }
            plaintext = bytes
            known(!statement.value.step())
            return bytes
        } catch (failure: Throwable) {
            plaintext?.fill(0)
            throw failure
        } finally {
            try { statement.closeActual() }
            catch (failure: Throwable) { plaintext?.fill(0); throw failure }
        }
    }

    private fun readRecord(statement: SQLiteStatement, expectedPartition: SelfOwnedNativeHistoryDataPartition,
        exactKey: ByteArray?, verifiedToken: ByteArray? = null): SelfOwnedNativeHistoryDataRecord {
        known(statement.getColumnCount() == 10)
        val id = integer(statement, 0); val partition = integer(statement, 1)
        known(id in 1L..lastRecordId && partition == expectedPartition.tag.toLong())
        val token = boundedBlob(statement, 2, 3, TOKEN_BYTES)
        try {
            val sequence = integer(statement, 4); val ordinal = integer(statement, 5)
            val size = integer(statement, 6); val keySize = integer(statement, 7)
            known(sequence >= 0 && ordinal in 0..Int.MAX_VALUE.toLong() && size in 0..MAX_PAYLOAD.toLong() && keySize in 0..MAX_KEY.toLong())
            val metadata = Metadata(id, expectedPartition, token, sequence, ordinal.toInt(), size.toInt(), keySize.toInt())
            val envelope = boundedBlob(statement, 8, 9, keySize.toInt() + ENVELOPE_OVERHEAD)
            try {
                val key = decrypt(metadata, KEY_DOMAIN, 0, keySize.toInt(), envelope)
                try {
                    if (exactKey != null && verifiedToken != null) {
                        known(token.contentEquals(verifiedToken) && key.contentEquals(exactKey))
                    } else {
                        val actualToken = keyTokenFor(expectedPartition, key)
                        try { known(actualToken.contentEquals(token) && (exactKey == null || key.contentEquals(exactKey))) }
                        finally { actualToken.fill(0) }
                    }
                    return record(metadata, key)
                } finally { key.fill(0) }
            } finally { envelope.fill(0) }
        } finally { token.fill(0) }
    }

    private fun record(metadata: Metadata, key: ByteArray): SelfOwnedNativeHistoryDataRecord =
        SelfOwnedNativeHistoryDataRecord(this, metadata.id, metadata.partition, metadata.sequence,
            metadata.ordinal, metadata.size, metadata.token.copyOf(), key)

    private data class Metadata(val id: Long, val partition: SelfOwnedNativeHistoryDataPartition,
        val token: ByteArray, val sequence: Long, val ordinal: Int, val size: Int, val keySize: Int)

    private fun keyTokenFor(partition: SelfOwnedNativeHistoryDataPartition, key: ByteArray): ByteArray {
        val prefix = requireNotNull(keyTokenPrefix)
        val input = ByteArray(prefix.size + 8 + key.size)
        prefix.copyInto(input)
        var out = prefix.size
        out = putBeInt(input, out, partition.tag)
        out = putBeInt(input, out, key.size)
        key.copyInto(input, out)
        return try { requireNotNull(workspaceHmac).doFinal(input) }
        catch (failure: Throwable) { workspaceHmac?.reset(); throw failure }
        finally { input.fill(0) }
    }

    private fun aad(metadata: Metadata, domain: Int, chunk: Int, clearSize: Int): ByteArray {
        val prefix = requireNotNull(aadPrefix)
        val token = metadata.token
        val outBytes = ByteArray(prefix.size + 52 + token.size)
        prefix.copyInto(outBytes)
        var out = prefix.size
        out = putBeLong(outBytes, out, metadata.id)
        out = putBeInt(outBytes, out, metadata.partition.tag)
        out = putBeInt(outBytes, out, token.size)
        token.copyInto(outBytes, out); out += token.size
        out = putBeLong(outBytes, out, metadata.sequence)
        out = putBeInt(outBytes, out, metadata.ordinal)
        out = putBeInt(outBytes, out, metadata.size)
        out = putBeInt(outBytes, out, metadata.keySize)
        out = putBeInt(outBytes, out, (metadata.size + MAX_CHUNK - 1) / MAX_CHUNK)
        out = putBeInt(outBytes, out, domain)
        out = putBeInt(outBytes, out, chunk)
        putBeInt(outBytes, out, clearSize)
        return outBytes
    }

    private fun putBeInt(dest: ByteArray, offset: Int, value: Int): Int {
        known(value >= 0)
        dest[offset] = (value ushr 24).toByte()
        dest[offset + 1] = (value ushr 16).toByte()
        dest[offset + 2] = (value ushr 8).toByte()
        dest[offset + 3] = value.toByte()
        return offset + 4
    }

    private fun putBeLong(dest: ByteArray, offset: Int, value: Long): Int {
        known(value >= 0L)
        dest[offset] = (value ushr 56).toByte()
        dest[offset + 1] = (value ushr 48).toByte()
        dest[offset + 2] = (value ushr 40).toByte()
        dest[offset + 3] = (value ushr 32).toByte()
        dest[offset + 4] = (value ushr 24).toByte()
        dest[offset + 5] = (value ushr 16).toByte()
        dest[offset + 6] = (value ushr 8).toByte()
        dest[offset + 7] = value.toByte()
        return offset + 8
    }

    private fun encrypt(metadata: Metadata, domain: Int, chunk: Int, input: ByteArray,
        offset: Int, size: Int): ByteArray {
        known(size in 0..MAX_CHUNK && nextNonce < Long.MAX_VALUE)
        val nonce = ByteArray(NONCE_BYTES)
        requireNotNull(noncePrefix).copyInto(nonce)
        val counter = nextNonce++ // Consumed even if cipher/provider execution fails.
        for (index in 0..7) nonce[4 + index] = (counter ushr (56 - index * 8)).toByte()
        val associated = aad(metadata, domain, chunk, size)
        try {
            val cipher = requireNotNull(androidHistoryAesGcm.get())
            cipher.init(Cipher.ENCRYPT_MODE, requireNotNull(encryptionKey), GCMParameterSpec(128, nonce))
            cipher.updateAAD(associated)
            val ciphertext = cipher.doFinal(input, offset, size)
            try {
                known(ciphertext.size == size + TAG_BYTES)
                return ByteArray(size + ENVELOPE_OVERHEAD).also {
                    nonce.copyInto(it); ciphertext.copyInto(it, NONCE_BYTES)
                }
            } finally { ciphertext.fill(0) }
        } finally { nonce.fill(0); associated.fill(0) }
    }

    private fun decrypt(metadata: Metadata, domain: Int, chunk: Int, size: Int, envelope: ByteArray): ByteArray {
        known(envelope.size == size + ENVELOPE_OVERHEAD)
        val prefix = requireNotNull(noncePrefix)
        known((0..3).all { envelope[it] == prefix[it] })
        var counter = 0L
        for (index in 4 until NONCE_BYTES) counter = (counter shl 8) or (envelope[index].toLong() and 255)
        known(counter >= 0 && counter < nextNonce)
        val nonce = envelope.copyOfRange(0, NONCE_BYTES)
        val associated = aad(metadata, domain, chunk, size)
        try {
            val cipher = requireNotNull(androidHistoryAesGcm.get())
            cipher.init(Cipher.DECRYPT_MODE, requireNotNull(encryptionKey), GCMParameterSpec(128, nonce))
            cipher.updateAAD(associated)
            val bytes = cipher.doFinal(envelope, NONCE_BYTES, envelope.size - NONCE_BYTES)
            if (bytes.size != size) { bytes.fill(0); uncertain() }
            return bytes
        } finally { nonce.fill(0); associated.fill(0) }
    }

    override suspend fun close(): Unit = withContext(NonCancellable) {
        try {
            when (val result = work.run {
                object : AndroidOwnedTask<Unit> {
                    override fun execute() { closeNative() }
                    override fun discard(value: Unit) = Unit
                    override fun clearInputs() = Unit
                }
            }) {
                is AndroidOwnedResult.Value -> Unit
                is AndroidOwnedResult.Unavailable -> {
                    source.denyWorkspaceUseAndRequestClose(); throw NativeHistoryUnavailable(result.reason)
                }
            }
        } catch (failure: Throwable) { source.denyWorkspaceUseAndRequestClose(); throw failure }
    }

    /** Cleanup only. The retained reader invokes this before its own actual native close. */
    override fun closeNative() {
        if (state == State.CLOSED) return
        if (state == State.CLOSING || state == State.UNKNOWN) { work.nativeClosureUnknown(); uncertain() }
        state = State.CLOSING
        try {
            cursors.forEach { it.closed = true; it.clear() }; cursors.clear()
            for (statement in statements.toList().asReversed()) statement.closeActual()
            exactStmt = null; floorStmt = null; orderRangeStmt = null; chunksStmt = null
            existsStmt = null; insertRecordStmt = null; insertChunkStmt = null; metadataByIdStmt = null
            connection?.let {
                if (it.inTransaction()) execute("ROLLBACK")
                known(!it.inTransaction())
                if (connectionCloseStarted) uncertain()
                connectionCloseStarted = true
                it.close() // Forget only after the actual SQLite close returned.
                connection = null
            }
            if (directoryCreated) {
                checkFootprint(active = false)
                val scratch = requireNotNull(directory)
                for (name in names(active = false)) {
                    known(name in SCRATCH_NAMES)
                    val path = File(scratch, name)
                    val before = stamp(Os.lstat(path.path)); requireFile(before)
                    if (name == DATABASE_NAME) known(requireNotNull(databaseStamp).sameIdentity(before))
                    Os.remove(path.path)
                    known(lstatOrNull(path) == null)
                }
                known(names(active = false).isEmpty())
                known(requireNotNull(directoryStamp).sameDirectory(stamp(Os.lstat(scratch.path))))
                Os.remove(scratch.path)
                directoryRemoved = true
                known(lstatOrNull(scratch) == null)
            }
            for (descriptor in descriptors.toList().asReversed()) descriptor.closeActual()
            // Keys are never persisted. Drop provider references; JVM erasure is not claimed.
            encryptionKey = null; indexKey = null; workspaceHmac = null
            workspaceId?.fill(0); workspaceId = null
            noncePrefix?.fill(0); noncePrefix = null
            keyTokenPrefix?.fill(0); keyTokenPrefix = null
            aadPrefix?.fill(0); aadPrefix = null
            state = State.CLOSED
        } catch (failure: Throwable) { state = State.UNKNOWN; work.nativeClosureUnknown(); throw failure }
    }

    private suspend fun <T> dataWork(prepare: () -> AndroidOwnedTask<T>): T {
        try {
            return when (val result = work.run(prepare)) {
                is AndroidOwnedResult.Value -> result.value
                is AndroidOwnedResult.Unavailable -> {
                    if (result.reason in setOf(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN,
                            SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN, SelfOwnedInstallationFailureV1.NATIVE_RETIRED)) {
                        source.denyWorkspaceUseAndRequestClose()
                    }
                    throw NativeHistoryUnavailable(result.reason)
                }
            }
        } catch (failure: CancellationException) { source.denyWorkspaceUseAndRequestClose(); throw failure }
    }

    private fun <T> task(clear: () -> Unit = {}, dispose: (T) -> Unit = {}, body: () -> T): AndroidOwnedTask<T> =
        object : AndroidOwnedTask<T> {
            override fun execute(): T {
                guard()
                val value = body()
                try { guard(); return value }
                catch (failure: Throwable) { dispose(value); throw failure }
            }
            override fun discard(value: T) { dispose(value) }
            override fun clearInputs() { clear() }
        }

    private fun guard() {
        known(state == State.OPEN)
        source.requireWorkspaceNative(original)
        checkFootprint(active = true)
        work.requireActive()
    }

    private fun checkFootprint(active: Boolean) {
        val parent = requireNotNull(parentStamp)
        known(parent.sameDirectory(stamp(Os.lstat(environment.noBackupDirectory.path))))
        known(parent.sameDirectory(stamp(Os.fstat(requireNotNull(parentDescriptor).fd))))
        val scratch = requireNotNull(directory)
        known(directoryCreated && !directoryRemoved)
        val expected = requireNotNull(directoryStamp)
        known(expected.sameDirectory(stamp(Os.lstat(scratch.path))))
        known(expected.sameDirectory(stamp(Os.fstat(requireNotNull(directoryDescriptor).fd))))
        val files = names(active)
        known(files.all { it in SCRATCH_NAMES } && files.toSet().size == files.size)
        for (name in files) {
            val observed = stamp(Os.lstat(File(scratch, name).path)); requireFile(observed)
            if (name == DATABASE_NAME) known(requireNotNull(databaseStamp).sameIdentity(observed))
        }
        databaseStamp?.let {
            known(DATABASE_NAME in files)
            known(it.sameIdentity(stamp(Os.fstat(requireNotNull(databaseDescriptor).fd))))
        }
    }

    private fun names(active: Boolean): List<String> {
        val scratch = requireNotNull(directory)
        if (active) return androidOwnedDirectoryNames(scratch, SCRATCH_NAMES.size, work)
        // Terminal owner cleanup is already watched but may be denied/closing. Do not require
        // active data admission or reopen a native source to enumerate its own fixed artifacts.
        val cursor = try { AndroidNativeFiles.openDirectory(scratch.path) }
        catch (failure: AndroidNativeFiles.ClosureUncertainException) { work.nativeClosureUnknown(); throw failure }
        return try {
            val result = mutableListOf<String>()
            while (true) {
                val name = cursor.nextName() ?: break
                known(result.size < SCRATCH_NAMES.size)
                result += name
            }
            result
        } finally {
            try { cursor.close() } catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
        }
    }

    private inner class OwnedDescriptor {
        var native: FileDescriptor? = null
        val fd: FileDescriptor get() = requireNotNull(native)
        private var closeStarted = false
        fun closeActual() {
            if (closeStarted) { work.nativeClosureUnknown(); uncertain() }
            closeStarted = true
            native?.let {
                try { AndroidNativeFiles.close(it); native = null }
                catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
            }
            descriptors.remove(this)
        }
    }

    private fun openDescriptor(path: File, flags: Int, mode: Int): OwnedDescriptor {
        val descriptor = OwnedDescriptor().also { descriptors += it }
        descriptor.native = androidOwnedOpenDescriptor(path, flags, mode, work)
        known(AndroidNativeFiles.closeOnExec(descriptor.fd))
        return descriptor
    }

    private fun openDirectory(path: File, expected: Stamp): OwnedDescriptor {
        val descriptor = openDescriptor(path, OsConstants.O_RDONLY or OsConstants.O_NONBLOCK or OsConstants.O_NOFOLLOW, 0)
        known(expected.sameDirectory(stamp(Os.fstat(descriptor.fd))) && expected.sameDirectory(stamp(Os.lstat(path.path))))
        return descriptor
    }

    private inner class OwnedStatement(val value: SQLiteStatement, private val parameters: List<Parameter>) {
        private var closeStarted = false
        fun closeActual() {
            if (closeStarted) { work.nativeClosureUnknown(); uncertain() }
            closeStarted = true
            try { value.close(); statements.remove(this) }
            catch (failure: Throwable) { work.nativeClosureUnknown(); throw failure }
            finally { parameters.forEach { it.clear() } }
        }
    }

    private sealed interface Parameter {
        fun bind(statement: SQLiteStatement, index: Int)
        fun clear() = Unit
    }
    private class Number(private val value: Long) : Parameter {
        override fun bind(statement: SQLiteStatement, index: Int) { statement.bindLong(index, value) }
    }
    private class Bytes(value: ByteArray) : Parameter {
        private val value = value.copyOf()
        override fun bind(statement: SQLiteStatement, index: Int) { statement.bindBlob(index, value) }
        override fun clear() { value.fill(0) }
        // Only bounded ciphertext/keyed bytes are ever bound; no protected plaintext.
    }

    private fun prepareReusable(sql: String): OwnedStatement =
        OwnedStatement(requireNotNull(connection).prepare(sql), emptyList()).also { statements += it }

    private fun query(sql: String, parameters: List<Parameter> = emptyList()): OwnedStatement {
        val statement = OwnedStatement(requireNotNull(connection).prepare(sql), parameters).also { statements += it }
        try { parameters.forEachIndexed { index, parameter -> parameter.bind(statement.value, index + 1) }; return statement }
        catch (failure: Throwable) { statement.closeActual(); throw failure }
    }

    private fun execute(sql: String) {
        val statement = query(sql)
        try { known(!statement.value.step()) } finally { statement.closeActual() }
    }

    private fun scalarLong(sql: String): Long {
        val statement = query(sql)
        try {
            known(statement.value.step() && statement.value.getColumnCount() == 1)
            return integer(statement.value, 0).also { known(!statement.value.step()) }
        } finally { statement.closeActual() }
    }

    private fun scalarText(sql: String): String {
        val statement = query(sql)
        try {
            known(statement.value.step() && statement.value.getColumnCount() == 1 && statement.value.getColumnType(0) == 3)
            return statement.value.getText(0).also { known(it.length <= 32 && !statement.value.step()) }
        } finally { statement.closeActual() }
    }

    private fun verifyOnlyScratchMain(path: String) {
        val statement = query("PRAGMA database_list")
        try {
            known(statement.value.step() && integer(statement.value, 0) == 0L && statement.value.getColumnType(1) == 3 &&
                statement.value.getText(1) == "main" && statement.value.getColumnType(2) == 3 &&
                statement.value.getText(2) == path && !statement.value.step())
        } finally { statement.closeActual() }
        val temporary = query("SELECT rowid FROM temp.sqlite_schema LIMIT 1")
        try { known(!temporary.value.step()) } finally { temporary.closeActual() }
    }

    private fun integer(statement: SQLiteStatement, column: Int): Long {
        known(statement.getColumnType(column) == 1)
        return statement.getLong(column)
    }

    private fun boundedBlob(statement: SQLiteStatement, lengthColumn: Int, blobColumn: Int, exactSize: Int): ByteArray {
        known(integer(statement, lengthColumn) == exactSize.toLong() && statement.getColumnType(blobColumn) == 4)
        val bytes = statement.getBlob(blobColumn)
        if (bytes.size != exactSize) { bytes.fill(0); uncertain() }
        return bytes
    }

    private data class Stamp(val device: Long, val inode: Long, val uid: Int, val gid: Int, val mode: Int, val links: Long) {
        fun sameIdentity(other: Stamp): Boolean = device == other.device && inode == other.inode && uid == other.uid &&
            gid == other.gid && mode == other.mode && links == other.links
        fun sameDirectory(other: Stamp): Boolean = device == other.device && inode == other.inode && uid == other.uid &&
            gid == other.gid && mode == other.mode && OsConstants.S_ISDIR(other.mode)
    }
    private fun stamp(value: StructStat): Stamp = Stamp(value.st_dev, value.st_ino, value.st_uid, value.st_gid, value.st_mode, value.st_nlink)
    private fun requireDirectory(value: Stamp, owned: Boolean) {
        known(OsConstants.S_ISDIR(value.mode) && value.mode and 2 == 0)
        if (owned) known(value.uid == environment.uid && value.mode and 4095 == DIRECTORY_MODE)
    }
    private fun requireFile(value: Stamp) {
        known(OsConstants.S_ISREG(value.mode) && value.uid == environment.uid && value.mode and 4095 == FILE_MODE &&
            value.links == 1L && value.device == requireNotNull(directoryStamp).device)
    }
    private fun lstatOrNull(path: File): StructStat? = try { Os.lstat(path.path) }
    catch (failure: ErrnoException) { if (failure.errno == OsConstants.ENOENT) null else throw failure }
    private fun inputKey(key: ByteArray) { input(key.size <= MAX_KEY) }
    private fun compareTokens(left: ByteArray, right: ByteArray): Int {
        known(left.size == TOKEN_BYTES && right.size == TOKEN_BYTES)
        for (index in 0 until TOKEN_BYTES) {
            val comparison = (left[index].toInt() and 255).compareTo(right[index].toInt() and 255)
            if (comparison != 0) return comparison
        }
        return 0
    }
    private fun input(value: Boolean) { if (!value) selfOwnedFail(SelfOwnedInstallationFailureV1.INVALID_INPUT) }
    private fun known(value: Boolean) { if (!value) uncertain() }
    private fun uncertain(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)

    private companion object {
        const val DIRECTORY_PREFIX = "ukkera-native-history-data-v1-"
        const val DATABASE_NAME = "data.db"
        const val DIRECTORY_MODE = 448 // 0700
        const val FILE_MODE = 384 // 0600
        val SCRATCH_NAMES = setOf(DATABASE_NAME, "$DATABASE_NAME-journal")
        const val MAX_KEY = SelfOwnedNativeHistoryWorkspace.MAX_KEY_BYTES
        const val MAX_PAYLOAD = SelfOwnedNativeHistoryWorkspace.MAX_PAYLOAD_BYTES
        const val MAX_CHUNK = SelfOwnedNativeHistoryWorkspace.MAX_CHUNK_BYTES
        const val MAX_PAGE = SelfOwnedNativeHistoryWorkspace.MAX_PAGE_RECORDS
        const val MAX_CURSORS = 64 // Live metadata resources, not a cumulative history limit.
        const val TOKEN_BYTES = 32
        const val NONCE_BYTES = 12
        const val TAG_BYTES = 16
        const val ENVELOPE_OVERHEAD = NONCE_BYTES + TAG_BYTES
        const val KEY_DOMAIN = 1
        const val PAYLOAD_DOMAIN = 2
        const val SELECT_METADATA = "SELECT record_id,partition,length(key_token),key_token,sequence,ordinal,payload_size,key_size,length(key_envelope),key_envelope"
        const val METADATA_BY_ID_SQL = "$SELECT_METADATA FROM records WHERE record_id=?"
        const val EXISTS_SQL = "SELECT 1 FROM records INDEXED BY record_key WHERE partition=? AND key_token=? AND sequence=? AND ordinal=? LIMIT 1"
        const val INSERT_RECORD_SQL = "INSERT INTO records(record_id,partition,key_token,sequence,ordinal,payload_size,key_size,key_envelope) VALUES(?,?,?,?,?,?,?,?)"
        const val INSERT_CHUNK_SQL = "INSERT INTO chunks(record_id,ordinal,envelope) VALUES(?,?,?)"
        const val EXACT_SQL = "$SELECT_METADATA FROM records INDEXED BY record_key WHERE partition=? AND key_token=? AND sequence=? AND ordinal=?"
        const val FLOOR_SQL = "$SELECT_METADATA FROM records INDEXED BY record_key WHERE partition=? AND key_token=? AND sequence<? ORDER BY sequence DESC,ordinal DESC LIMIT 1"
        const val ORDER_RANGE_SQL = "$SELECT_METADATA FROM records INDEXED BY record_key WHERE partition=? AND key_token=? AND (sequence,ordinal)>=(?,?) ORDER BY sequence,ordinal LIMIT ?"
        const val SELECT_CHUNKS_SQL = "SELECT ordinal,length(envelope),envelope FROM chunks WHERE record_id=? AND ordinal>=? AND ordinal<? ORDER BY ordinal"
        val androidHistoryAesGcm: ThreadLocal<Cipher> = ThreadLocal.withInitial { Cipher.getInstance("AES/GCM/NoPadding") }
    }
}
