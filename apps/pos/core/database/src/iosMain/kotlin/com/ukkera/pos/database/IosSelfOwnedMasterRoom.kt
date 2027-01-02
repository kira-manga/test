package com.ukkera.pos.database

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosDeviceProtectedLocalStorage
import com.ukkera.pos.security.IosLocalAuthenticationEntropy
import com.ukkera.pos.security.IosLocalPasswordHasher
import com.ukkera.pos.security.IosSelfOwnedOriginalNamespace
import com.ukkera.pos.security.IosSelfOwnedSigningKey
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.LocalAuthenticatedPeerSource
import com.ukkera.pos.security.LocalAuthenticationEnvironment
import com.ukkera.pos.security.ProtectedPepperReference
import com.ukkera.pos.security.ProtectedStorageKeyReference
import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import platform.Foundation.NSLock
import platform.posix.EINTR
import platform.posix.ENOENT
import platform.posix.O_NOFOLLOW
import platform.posix.O_RDONLY
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.close
import platform.posix.errno
import platform.posix.fstat
import platform.posix.geteuid
import platform.posix.lstat
import platform.posix.open
import platform.posix.pread
import platform.posix.stat
import platform.posix.unlink

/**
 * Snapshot of one committed `branch_authority` row observed directly from an owned iOS Room v10
 * database (#441). Pure DATA for existing-original startup history verification.
 */
public data class IosMasterBranchAuthorityAnchorV1(
    public val scope: String,
    public val assignmentId: String,
    public val deviceId: String,
    public val epoch: Long,
    public val revision: Long,
    public val sequence: Long,
    public val journalHash: String,
) {
    override fun toString(): String = "IosMasterBranchAuthorityAnchorV1([REDACTED])"
}

/**
 * Exact committed schema and history anchor observed on read-only open of an iOS Master Room v10
 * database (#441). Never grants authority; used to refuse missing, empty, replaced, or history-
 * mismatched databases before opening Room read-write.
 */
public data class IosMasterHistoryAnchorV1(
    public val schemaVersion: Int,
    public val roomIdentityHash: String,
    public val branchAuthorities: List<IosMasterBranchAuthorityAnchorV1>,
    public val journalEnvelopeCount: Long,
    public val latestEnvelopeHash: String?,
) {
    override fun toString(): String = "IosMasterHistoryAnchorV1([REDACTED])"
}

/**
 * Bound original file, key, and history contract for one owned iOS Master Room database (#441).
 */
public data class IosMasterOriginalDatabaseBindingV1(
    public val databasePath: String,
    public val fileDevice: Long,
    public val fileInode: Long,
    public val signingKeyPublicPointHex: String?,
    public val storageKeyId: DomainId?,
    public val historyAnchor: IosMasterHistoryAnchorV1,
) {
    override fun toString(): String = "IosMasterOriginalDatabaseBindingV1([REDACTED])"
}

/**
 * Original signing/storage key custody pair bound into an iOS Master Room database (#441).
 */
public class IosMasterOriginalKeyCustody(
    public val signingKey: IosSelfOwnedSigningKey?,
    public val storageKeyId: DomainId,
) {
    override fun toString(): String = "IosMasterOriginalKeyCustody([REDACTED])"
}

/**
 * Genuine iPhone/iPad owned current-schema Room v10 database acquisition (E3-030 / #250, #441).
 *
 * Binds one exclusive single-writer [MasterRoomDatabase] instance strictly to an open,
 * continuity-verified [IosSelfOwnedOriginalNamespace] using [BundledSQLiteDriver] and the exact
 * shared [buildIosOwnedMasterRoom] schema v10 profile (including all protected-table triggers,
 * immutable-facts guards, foreign keys, and durability PRAGMAs).
 *
 * Enforces:
 * - Exclusive single-writer ownership per canonical database path: repeated or concurrent
 *   `createNew`/`openExisting` calls against the same active namespace fail closed without
 *   modifying `master.db` (#441).
 * - Pre-open existing-original verification on a strict read-only descriptor/SQLite handle BEFORE
 *   Room initializes: refuses missing, symlinked, zero-length, non-SQLite, replaced (device/inode
 *   mismatch), key-mismatched, or history-mismatched databases without initializing or modifying
 *   `master.db` (#441).
 * - Unconfirmed cleanup retention: a failed or cancelled [close] keeps the wrapper in an uncertain
 *   state and retains the exclusive writer slot as unconfirmed rather than marking closed (#441).
 * - Every SQLite connection open re-verifies exact path identity, file device/inode, and namespace
 *   continuity, closing any newly opened connection before throwing if post-open checks fail (#466).
 */
@OptIn(ExperimentalForeignApi::class)
public class IosSelfOwnedMasterRoom private constructor(
    private val verifyNamespaceContinuity: () -> Unit,
    internal val database: MasterRoomDatabase,
    public val databasePath: String,
    public val createdThisLifetime: Boolean,
    internal val isSimulatorFixture: Boolean,
    private val initialBinding: IosMasterOriginalDatabaseBindingV1,
    private val releaseWriterSlot: () -> Unit,
    private val markWriterSlotUncertain: () -> Unit,
    private val closeDatabase: () -> Unit = { database.close() },
) : AutoCloseable {
    private enum class LifecyclePhase { OPEN, CLOSING, CLOSED, UNCERTAIN }

    private val lifecycleLock: NSLock = NSLock()
    private var phase: LifecyclePhase = LifecyclePhase.OPEN
    private var unconfirmedCloseFailure: Throwable? = null

    private inline fun <T> withLifecycleLock(block: () -> T): T {
        lifecycleLock.lock()
        return try {
            block()
        } finally {
            lifecycleLock.unlock()
        }
    }

    /** Exact original file, key, and history binding observed when this Room owner was acquired (#441). */
    public fun originalBinding(): IosMasterOriginalDatabaseBindingV1 = withLifecycleLock {
        check(phase == LifecyclePhase.OPEN) { "iOS owned MasterRoomDatabase is not open (phase=$phase)" }
        initialBinding
    }

    /**
     * Observes the current committed schema/history anchor on the active writer connection and
     * returns an updated [IosMasterOriginalDatabaseBindingV1] bound to this exact file identity (#441).
     */
    public suspend fun observeCurrentBinding(): IosMasterOriginalDatabaseBindingV1 {
        assertActive()
        val currentHistory = database.useWriterConnection { connection ->
            readHistoryAnchorFromTransactor(connection)
        }
        assertActive()
        return initialBinding.copy(historyAnchor = currentHistory)
    }

    /** Suspending alias of [observeCurrentBinding] kept for source compatibility. */
    public suspend fun observeCurrentBindingSuspend(): IosMasterOriginalDatabaseBindingV1 =
        observeCurrentBinding()

    /**
     * Captures a consistent SQLite snapshot via `VACUUM INTO ?` and reads the exact committed
     * history anchor inside the **same** writer-connection acquisition so concurrent endpoint
     * commits cannot skew the snapshot relative to the reported anchor.
     */
    internal suspend fun captureFullStateSnapshotWithAnchor(destinationPath: String): IosMasterOriginalDatabaseBindingV1 {
        assertActive()
        val capturedHistory = database.useWriterConnection { connection ->
            connection.usePrepared("VACUUM INTO ?") { stmt ->
                stmt.bindText(1, destinationPath)
                stmt.step()
            }
            readHistoryAnchorFromTransactor(connection)
        }
        assertActive()
        return initialBinding.copy(historyAnchor = capturedHistory)
    }

    /** Re-verifies active lifecycle, native namespace/boot continuity, and exact database file identity. */
    public fun assertActive(): Unit = withLifecycleLock {
        assertActiveLocked()
    }

    private fun assertActiveLocked() {
        check(phase == LifecyclePhase.OPEN) {
            if (phase == LifecyclePhase.UNCERTAIN) {
                "iOS owned MasterRoomDatabase closure is unconfirmed"
            } else {
                "iOS owned MasterRoomDatabase is closed"
            }
        }
        verifyNamespaceContinuity()
        val currentFile = statRegularDatabaseFile(databasePath)
        check(
            currentFile.device == initialBinding.fileDevice &&
                currentFile.inode == initialBinding.fileInode,
        ) { "iOS master.db file identity changed while open" }
    }

    /**
     * Composes one genuine [LocalMasterEndpoint] over this exact owned Room v10 database and
     * Keychain-backed [IosDeviceProtectedLocalStorage] + [IosLocalPasswordHasher] (E3-032 / #252).
     * Never invents accounts, sessions, permissions, or synthetic providers, and refuses
     * simulator-fixture databases on the production API (#462).
     */
    public fun composeMasterEndpoint(
        scope: BranchScope,
        authority: AuthorityIdentity,
        storageKey: IosSelfOwnedStorageKey,
        storageKeyReference: ProtectedStorageKeyReference,
        pepperKey: IosSelfOwnedStorageKey,
        pepperReference: ProtectedPepperReference,
        handlers: List<MasterCommandHandler>,
        readHandlers: List<MasterReadHandler>,
        environment: LocalAuthenticationEnvironment,
        peers: LocalAuthenticatedPeerSource,
        runtime: MasterRuntimeVerifier,
        clock: MasterClock,
        retirement: LocalMasterRetirement,
        physicalRecordingGate: PhysicalRecordingExecutionGate = UnavailablePhysicalRecordingExecutionGate,
        stockProjection: StockCanonicalProjectionV2? = null,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): LocalMasterEndpoint {
        check(!isSimulatorFixture) {
            "Refusing simulator-fixture iOS MasterRoomDatabase in production composeMasterEndpoint"
        }
        return composeMasterEndpointInternal(
            scope = scope,
            authority = authority,
            storageKey = storageKey,
            storageKeyReference = storageKeyReference,
            pepperKey = pepperKey,
            pepperReference = pepperReference,
            handlers = handlers,
            readHandlers = readHandlers,
            environment = environment,
            peers = peers,
            runtime = runtime,
            clock = clock,
            retirement = retirement,
            physicalRecordingGate = physicalRecordingGate,
            stockProjection = stockProjection,
            dispatcher = dispatcher,
        )
    }

    internal fun composeMasterEndpointForSimulatorFixture(
        scope: BranchScope,
        authority: AuthorityIdentity,
        storageKey: IosSelfOwnedStorageKey,
        storageKeyReference: ProtectedStorageKeyReference,
        pepperKey: IosSelfOwnedStorageKey,
        pepperReference: ProtectedPepperReference,
        handlers: List<MasterCommandHandler>,
        readHandlers: List<MasterReadHandler>,
        environment: LocalAuthenticationEnvironment,
        peers: LocalAuthenticatedPeerSource,
        runtime: MasterRuntimeVerifier,
        clock: MasterClock,
        retirement: LocalMasterRetirement,
        physicalRecordingGate: PhysicalRecordingExecutionGate = UnavailablePhysicalRecordingExecutionGate,
        stockProjection: StockCanonicalProjectionV2? = null,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): LocalMasterEndpoint {
        check(isSimulatorFixture) {
            "Simulator-fixture Master endpoint helper requires a simulator-fixture room"
        }
        return composeMasterEndpointInternal(
            scope = scope,
            authority = authority,
            storageKey = storageKey,
            storageKeyReference = storageKeyReference,
            pepperKey = pepperKey,
            pepperReference = pepperReference,
            handlers = handlers,
            readHandlers = readHandlers,
            environment = environment,
            peers = peers,
            runtime = runtime,
            clock = clock,
            retirement = retirement,
            physicalRecordingGate = physicalRecordingGate,
            stockProjection = stockProjection,
            dispatcher = dispatcher,
        )
    }

    private fun composeMasterEndpointInternal(
        scope: BranchScope,
        authority: AuthorityIdentity,
        storageKey: IosSelfOwnedStorageKey,
        storageKeyReference: ProtectedStorageKeyReference,
        pepperKey: IosSelfOwnedStorageKey,
        pepperReference: ProtectedPepperReference,
        handlers: List<MasterCommandHandler>,
        readHandlers: List<MasterReadHandler>,
        environment: LocalAuthenticationEnvironment,
        peers: LocalAuthenticatedPeerSource,
        runtime: MasterRuntimeVerifier,
        clock: MasterClock,
        retirement: LocalMasterRetirement,
        physicalRecordingGate: PhysicalRecordingExecutionGate,
        stockProjection: StockCanonicalProjectionV2?,
        dispatcher: CoroutineDispatcher,
    ): LocalMasterEndpoint {
        assertActive()
        val protection = IosDeviceProtectedLocalStorage(
            expectedReference = storageKeyReference,
            storageKey = storageKey,
            requireCurrentLifetime = { runCatching { assertActive(); true }.getOrDefault(false) },
        )
        val passwords = IosLocalPasswordHasher(
            pepper = pepperKey.asDeviceProtectedPepper(pepperReference),
            entropy = IosLocalAuthenticationEntropy,
        )
        val dependencies = LocalMasterSecurityDependencies(
            protection = protection,
            storageKey = storageKeyReference,
            passwords = passwords,
            pepperReference = pepperReference,
            entropy = IosLocalAuthenticationEntropy,
            environment = environment,
            peers = peers,
            maximumConcurrentAuthentication = 256,
        )
        val composition = RoomLocalMasterComposition(
            database = database,
            scope = scope,
            authority = authority,
            handlers = handlers,
            readHandlers = readHandlers,
            security = dependencies,
            runtime = runtime,
            clock = clock,
            retirement = retirement,
            watchdogDispatcher = Dispatchers.Default,
            dispatcher = dispatcher,
            workers = 8,
            maximumQueuedRequests = 512,
            maximumRequestMillis = 60_000L,
            physicalRecordingGate = physicalRecordingGate,
            stockProjection = stockProjection,
            rpcSessionFence = LocalMasterRpcSessionFence(maxSessions = 512),
        )
        return composition.endpoint
    }

    private fun beginCloseLocked(): Boolean = withLifecycleLock {
        when (phase) {
            LifecyclePhase.CLOSED -> false
            LifecyclePhase.CLOSING, LifecyclePhase.UNCERTAIN -> throw IllegalStateException(
                "iOS owned MasterRoomDatabase closure is unconfirmed",
                unconfirmedCloseFailure,
            )
            LifecyclePhase.OPEN -> {
                phase = LifecyclePhase.CLOSING
                true
            }
        }
    }

    private fun finishClose(failure: Throwable?) {
        if (failure != null) {
            withLifecycleLock {
                unconfirmedCloseFailure = failure
                phase = LifecyclePhase.UNCERTAIN
                markWriterSlotUncertain()
            }
            throw failure
        }
        withLifecycleLock {
            phase = LifecyclePhase.CLOSED
            releaseWriterSlot()
        }
    }

    /**
     * Closes the owned Room database and releases the exclusive writer slot ONLY upon confirmed
     * completion. Any failure or cancellation leaves the wrapper in an unconfirmed state so
     * subsequent [close] calls and competing writer opens fail closed (#441).
     *
     * Avoids `runBlocking { database.useWriterConnection { ... } }` so synchronous teardown never
     * blocks a coroutine dispatcher thread; closing the database invokes `DurableWalConnection.close()`,
     * which checkpoints the WAL synchronously. Coroutine callers should prefer [closeSuspend].
     */
    override fun close() {
        if (!beginCloseLocked()) return
        var firstError: Throwable? = null
        try {
            closeDatabase()
        } catch (closeFailure: Throwable) {
            firstError = closeFailure
        }
        finishClose(firstError)
    }

    /**
     * Suspending counterpart to [close] for coroutine callers such as
     * [IosSelfOwnedMasterService.quiesceAndClose]: checkpoints WAL on Room's writer connection
     * without blocking a coroutine thread via `runBlocking`, and always closes the underlying
     * Room database in `finally` so a WAL checkpoint failure never leaks SQLite descriptors.
     */
    public suspend fun closeSuspend(): Boolean {
        if (!beginCloseLocked()) return true
        var firstError: Throwable? = null
        withContext(NonCancellable) {
            try {
                database.useWriterConnection { connection ->
                    checkpointMasterWal(connection)
                }
            } catch (failure: Throwable) {
                firstError = failure
            } finally {
                try {
                    closeDatabase()
                } catch (closeFailure: Throwable) {
                    val existing = firstError
                    if (existing == null) firstError = closeFailure
                    else if (existing !== closeFailure) existing.addSuppressed(closeFailure)
                }
            }
            finishClose(firstError)
        }
        currentCoroutineContext().ensureActive()
        return true
    }

    override fun toString(): String = "IosSelfOwnedMasterRoom([REDACTED])"

    public companion object {
        private const val DATABASE_FILE_NAME = "master.db"
        private val EXPECTED_SCHEMA_VERSION: Int = RuntimeHistoryProfileV2.PROPOSED_ROOM_VERSION
        private const val SQLITE_HEADER_MIN_BYTES = 100L
        private val SQLITE_MAGIC_BYTES: ByteArray = "SQLite format 3\u0000".encodeToByteArray()

        private enum class WriterSlotState { ACTIVE, UNCERTAIN_CLOSE }

        private val activeWritersLock: NSLock = NSLock()
        private val activeWriters: MutableMap<String, WriterSlotState> = mutableMapOf()

        private fun acquireExclusiveWriterSlot(dbPath: String) {
            activeWritersLock.lock()
            try {
                val existing = activeWriters[dbPath]
                check(existing == null) {
                    when (existing) {
                        WriterSlotState.ACTIVE ->
                            "iOS MasterRoomDatabase exclusive single-writer ownership is already active for this namespace"
                        WriterSlotState.UNCERTAIN_CLOSE ->
                            "iOS MasterRoomDatabase previous writer cleanup is unconfirmed; refusing new acquisition"
                        null -> error("unreachable")
                    }
                }
                activeWriters[dbPath] = WriterSlotState.ACTIVE
            } finally {
                activeWritersLock.unlock()
            }
        }

        private fun releaseExclusiveWriterSlot(dbPath: String) {
            activeWritersLock.lock()
            try {
                activeWriters.remove(dbPath)
            } finally {
                activeWritersLock.unlock()
            }
        }

        private fun markExclusiveWriterSlotUncertain(dbPath: String) {
            activeWritersLock.lock()
            try {
                activeWriters[dbPath] = WriterSlotState.UNCERTAIN_CLOSE
            } finally {
                activeWritersLock.unlock()
            }
        }

        /** Creates one brand-new owned current-schema v10 Room database inside an OS-verified production namespace. */
        public suspend fun createNewSuspend(
            namespace: IosSelfOwnedOriginalNamespace,
            originalKeyCustody: IosMasterOriginalKeyCustody? = null,
        ): IosSelfOwnedMasterRoom =
            createNewInternal(
                databaseDirectoryPath = namespace::databaseDirectoryPath,
                verifyContinuity = namespace::assertContinuity,
                applyDatabaseProtection = namespace::applyAndVerifyDatabaseFileProtection,
                originalKeyCustody = originalKeyCustody,
                isSimulatorFixture = false,
            )

        /** Synchronous compatibility wrapper around [createNewSuspend] for non-coroutine callers. */
        public fun createNew(
            namespace: IosSelfOwnedOriginalNamespace,
            originalKeyCustody: IosMasterOriginalKeyCustody? = null,
        ): IosSelfOwnedMasterRoom = runBlocking {
            createNewSuspend(namespace, originalKeyCustody)
        }

        /**
         * Opens an existing owned current-schema v10 Room database inside an OS-verified production
         * namespace. Enforces exclusive single-writer ownership and pre-open read-only validation of
         * file existence, non-empty SQLite header, schema v10, triggers, and optional bound original
         * file/key/history BEFORE opening Room read-write (#441).
         */
        public suspend fun openExistingSuspend(
            namespace: IosSelfOwnedOriginalNamespace,
            expectedBinding: IosMasterOriginalDatabaseBindingV1? = null,
            originalKeyCustody: IosMasterOriginalKeyCustody? = null,
        ): IosSelfOwnedMasterRoom =
            openExistingInternal(
                databaseDirectoryPath = namespace::databaseDirectoryPath,
                verifyContinuity = namespace::assertContinuity,
                verifyDatabaseProtection = namespace::verifyExistingDatabaseFileProtection,
                expectedBinding = expectedBinding,
                originalKeyCustody = originalKeyCustody,
                isSimulatorFixture = false,
            )

        /** Synchronous compatibility wrapper around [openExistingSuspend] for non-coroutine callers. */
        public fun openExisting(
            namespace: IosSelfOwnedOriginalNamespace,
            expectedBinding: IosMasterOriginalDatabaseBindingV1? = null,
            originalKeyCustody: IosMasterOriginalKeyCustody? = null,
        ): IosSelfOwnedMasterRoom = runBlocking {
            openExistingSuspend(namespace, expectedBinding, originalKeyCustody)
        }

        /** Simulator-test-only fixture creation; never accepted by production composition APIs (#462). */
        internal fun createNewForSimulatorFixture(
            databaseDirectoryPath: () -> String,
            verifyContinuity: () -> Unit,
            applyDatabaseProtection: (String) -> Unit = {},
            originalKeyCustody: IosMasterOriginalKeyCustody? = null,
            closeDatabaseOverride: ((MasterRoomDatabase) -> Unit)? = null,
        ): IosSelfOwnedMasterRoom = runBlocking {
            createNewInternal(
                databaseDirectoryPath = databaseDirectoryPath,
                verifyContinuity = verifyContinuity,
                applyDatabaseProtection = applyDatabaseProtection,
                originalKeyCustody = originalKeyCustody,
                isSimulatorFixture = true,
                closeDatabaseOverride = closeDatabaseOverride,
            )
        }

        /** Simulator-test-only fixture reopen; never accepted by production composition APIs (#462). */
        internal fun openExistingForSimulatorFixture(
            databaseDirectoryPath: () -> String,
            verifyContinuity: () -> Unit,
            verifyDatabaseProtection: (String) -> Unit = {},
            expectedBinding: IosMasterOriginalDatabaseBindingV1? = null,
            originalKeyCustody: IosMasterOriginalKeyCustody? = null,
            closeDatabaseOverride: ((MasterRoomDatabase) -> Unit)? = null,
        ): IosSelfOwnedMasterRoom = runBlocking {
            openExistingInternal(
                databaseDirectoryPath = databaseDirectoryPath,
                verifyContinuity = verifyContinuity,
                verifyDatabaseProtection = verifyDatabaseProtection,
                expectedBinding = expectedBinding,
                originalKeyCustody = originalKeyCustody,
                isSimulatorFixture = true,
                closeDatabaseOverride = closeDatabaseOverride,
            )
        }

        /** Opens an existing owned Room database or creates a new one bound to [custody] (#447, #436). */
        internal suspend fun openOrCreateForCustody(
            custody: com.ukkera.pos.security.IosOriginalTargetCustody,
            allowCreate: Boolean,
        ): IosSelfOwnedMasterRoom {
            val dbPath = "${custody.databaseDirectoryPath()}/$DATABASE_FILE_NAME"
            val keyCustody = IosMasterOriginalKeyCustody(custody.targetSigningKey, custody.coordinates.storageKeyId)
            return if (fileExists(dbPath)) {
                openExistingInternal(
                    databaseDirectoryPath = custody::databaseDirectoryPath,
                    verifyContinuity = custody::assertContinuity,
                    verifyDatabaseProtection = custody::verifyExistingDatabaseFileProtection,
                    expectedBinding = null,
                    originalKeyCustody = keyCustody,
                    isSimulatorFixture = custody.isSimulatorFixture,
                )
            } else {
                check(allowCreate) { "Existing iOS master.db is absent; refusing creation on existing-only open" }
                createNewInternal(
                    databaseDirectoryPath = custody::databaseDirectoryPath,
                    verifyContinuity = custody::assertContinuity,
                    applyDatabaseProtection = custody::applyAndVerifyDatabaseFileProtection,
                    originalKeyCustody = keyCustody,
                    isSimulatorFixture = custody.isSimulatorFixture,
                )
            }
        }

        private suspend fun createNewInternal(
            databaseDirectoryPath: () -> String,
            verifyContinuity: () -> Unit,
            applyDatabaseProtection: (String) -> Unit,
            originalKeyCustody: IosMasterOriginalKeyCustody?,
            isSimulatorFixture: Boolean,
            closeDatabaseOverride: ((MasterRoomDatabase) -> Unit)? = null,
        ): IosSelfOwnedMasterRoom {
            verifyContinuity()
            val dbPath = "${databaseDirectoryPath()}/$DATABASE_FILE_NAME"
            acquireExclusiveWriterSlot(dbPath)
            var database: MasterRoomDatabase? = null
            return try {
                check(!fileExists(dbPath)) { "iOS master.db already exists; use openExisting" }
                val opened = openAndVerifyRoom(
                    dbPath = dbPath,
                    verifyContinuity = verifyContinuity,
                    allowCreate = true,
                    expectedFileIdentity = null,
                )
                database = opened
                val createdStamp = statRegularDatabaseFile(dbPath)
                applyDatabaseProtection(dbPath)
                val historyAnchor = opened.useWriterConnection { connection ->
                    readHistoryAnchorFromTransactor(connection)
                }
                val signingPubHex = originalKeyCustody?.signingKey?.let { encodeHex(it.uncompressedPublicPoint()) }
                val binding = IosMasterOriginalDatabaseBindingV1(
                    databasePath = dbPath,
                    fileDevice = createdStamp.device,
                    fileInode = createdStamp.inode,
                    signingKeyPublicPointHex = signingPubHex,
                    storageKeyId = originalKeyCustody?.storageKeyId,
                    historyAnchor = historyAnchor,
                )
                IosSelfOwnedMasterRoom(
                    verifyNamespaceContinuity = verifyContinuity,
                    database = opened,
                    databasePath = dbPath,
                    createdThisLifetime = true,
                    isSimulatorFixture = isSimulatorFixture,
                    initialBinding = binding,
                    releaseWriterSlot = { releaseExclusiveWriterSlot(dbPath) },
                    markWriterSlotUncertain = { markExclusiveWriterSlotUncertain(dbPath) },
                    closeDatabase = { closeDatabaseOverride?.invoke(opened) ?: opened.close() },
                )
            } catch (failure: Throwable) {
                if (database != null) {
                    try {
                        database.close()
                        releaseExclusiveWriterSlot(dbPath)
                    } catch (cleanupFailure: Throwable) {
                        failure.addSuppressed(cleanupFailure)
                        markExclusiveWriterSlotUncertain(dbPath)
                    }
                } else {
                    releaseExclusiveWriterSlot(dbPath)
                }
                throw failure
            }
        }

        private suspend fun openExistingInternal(
            databaseDirectoryPath: () -> String,
            verifyContinuity: () -> Unit,
            verifyDatabaseProtection: (String) -> Unit,
            expectedBinding: IosMasterOriginalDatabaseBindingV1?,
            originalKeyCustody: IosMasterOriginalKeyCustody?,
            isSimulatorFixture: Boolean,
            closeDatabaseOverride: ((MasterRoomDatabase) -> Unit)? = null,
        ): IosSelfOwnedMasterRoom {
            verifyContinuity()
            val dbPath = "${databaseDirectoryPath()}/$DATABASE_FILE_NAME"
            acquireExclusiveWriterSlot(dbPath)
            var database: MasterRoomDatabase? = null
            return try {
                // 1. Pre-open file identity, non-empty SQLite header, and file protection check
                // BEFORE Room or any read-write SQLite open can initialize or modify master.db (#441).
                val existingStamp = statRegularDatabaseFile(dbPath, verifySqliteHeader = true)
                verifyDatabaseProtection(dbPath)
                if (expectedBinding != null) {
                    check(expectedBinding.databasePath == dbPath) {
                        "Expected iOS master.db binding path mismatch"
                    }
                    check(
                        existingStamp.device == expectedBinding.fileDevice &&
                            existingStamp.inode == expectedBinding.fileInode,
                    ) { "Existing iOS master.db file was replaced (device/inode mismatch)" }
                    if (expectedBinding.signingKeyPublicPointHex != null || expectedBinding.storageKeyId != null) {
                        val custody = checkNotNull(originalKeyCustody) {
                            "Bound iOS master.db original key custody must be supplied on openExisting"
                        }
                        if (expectedBinding.signingKeyPublicPointHex != null) {
                            val signingKey = checkNotNull(custody.signingKey) {
                                "Bound iOS master.db original signing key must be supplied on openExisting"
                            }
                            val actualPubHex = encodeHex(signingKey.uncompressedPublicPoint())
                            check(actualPubHex == expectedBinding.signingKeyPublicPointHex) {
                                "iOS original signing key does not match bound master.db identity"
                            }
                        }
                        if (expectedBinding.storageKeyId != null) {
                            check(custody.storageKeyId == expectedBinding.storageKeyId) {
                                "iOS original storage key does not match bound master.db identity"
                            }
                        }
                    }
                }

                // 2. If uncheckpointed WAL sidecars exist (e.g., post-crash / iOS Jetsam kill),
                // recover & truncate them via a bounded RW checkpoint BEFORE immutable read-only inspection (#727).
                recoverWalSidecarsIfPresent(dbPath)
                // Strict read-only SQLite inspection BEFORE Room opens read-write (#441):
                // refuses empty/foreign/uninitialized/corrupt/history-mismatched databases untouched.
                val preOpenHistory = verifyExistingDatabaseReadOnly(dbPath, expectedBinding?.historyAnchor)

                // 3. Open Room read-write WITHOUT SQLITE_OPEN_CREATE, pinned to exact (device, inode).
                val expectedFileIdentity = existingStamp.device to existingStamp.inode
                val opened = openAndVerifyRoom(
                    dbPath = dbPath,
                    verifyContinuity = verifyContinuity,
                    allowCreate = false,
                    expectedFileIdentity = expectedFileIdentity,
                )
                database = opened

                val postOpenStamp = statRegularDatabaseFile(dbPath)
                check(
                    postOpenStamp.device == existingStamp.device &&
                        postOpenStamp.inode == existingStamp.inode,
                ) { "iOS master.db file identity changed during open" }

                val signingPubHex = originalKeyCustody?.signingKey?.let { encodeHex(it.uncompressedPublicPoint()) }
                    ?: expectedBinding?.signingKeyPublicPointHex
                val storageKeyId = originalKeyCustody?.storageKeyId ?: expectedBinding?.storageKeyId
                val binding = IosMasterOriginalDatabaseBindingV1(
                    databasePath = dbPath,
                    fileDevice = existingStamp.device,
                    fileInode = existingStamp.inode,
                    signingKeyPublicPointHex = signingPubHex,
                    storageKeyId = storageKeyId,
                    historyAnchor = preOpenHistory,
                )
                IosSelfOwnedMasterRoom(
                    verifyNamespaceContinuity = verifyContinuity,
                    database = opened,
                    databasePath = dbPath,
                    createdThisLifetime = false,
                    isSimulatorFixture = isSimulatorFixture,
                    initialBinding = binding,
                    releaseWriterSlot = { releaseExclusiveWriterSlot(dbPath) },
                    markWriterSlotUncertain = { markExclusiveWriterSlotUncertain(dbPath) },
                    closeDatabase = { closeDatabaseOverride?.invoke(opened) ?: opened.close() },
                )
            } catch (failure: Throwable) {
                if (database != null) {
                    try {
                        database.close()
                        releaseExclusiveWriterSlot(dbPath)
                    } catch (cleanupFailure: Throwable) {
                        failure.addSuppressed(cleanupFailure)
                        markExclusiveWriterSlotUncertain(dbPath)
                    }
                } else {
                    releaseExclusiveWriterSlot(dbPath)
                }
                throw failure
            }
        }

        private suspend fun openAndVerifyRoom(
            dbPath: String,
            verifyContinuity: () -> Unit,
            allowCreate: Boolean,
            expectedFileIdentity: Pair<Long, Long>?,
        ): MasterRoomDatabase {
            val driver = IosOwnedRoomDriver(
                expectedPath = dbPath,
                verifyContinuity = verifyContinuity,
                allowCreate = allowCreate,
                expectedFileIdentity = expectedFileIdentity,
            )
            val builder = Room.databaseBuilder<MasterRoomDatabase>(
                name = dbPath,
                factory = MasterRoomConstructor::initialize,
            )
            val database = buildIosOwnedMasterRoom(builder, driver)
            try {
                // Force lazy Room 3 initialization, schema v10 creation/verification, and
                // durability PRAGMAs (WAL + synchronous=FULL + foreign_keys=ON) immediately.
                database.useWriterConnection { connection ->
                    requireDurableWriter(connection)
                    connection.usePrepared("SELECT identity_hash FROM room_master_table WHERE id=42") {
                        check(it.step() && it.getColumnType(0) == 3 && it.getText(0).length == 32 && !it.step())
                    }
                }
                return database
            } catch (failure: Throwable) {
                try {
                    database.close()
                } catch (cleanupFailure: Throwable) {
                    failure.addSuppressed(cleanupFailure)
                }
                throw failure
            }
        }

        private fun sidecarExistsNoFollow(path: String): Boolean = memScoped {
            val st = alloc<stat>()
            if (lstat(path, st.ptr) == 0) {
                check((st.st_mode.toInt() and S_IFMT) == S_IFREG) {
                    "iOS master.db WAL sidecar is not a regular file"
                }
                check(st.st_uid.toInt() == geteuid().toInt()) {
                    "iOS master.db WAL sidecar owner mismatch"
                }
                check(st.st_nlink.toLong() == 1L) {
                    "iOS master.db WAL sidecar must not have hard links"
                }
                true
            } else {
                check(errno == ENOENT) { "iOS master.db WAL sidecar lstat failed: errno=$errno" }
                false
            }
        }

        private fun unlinkOrphanedShmIfSafe(walPath: String, shmPath: String) {
            if (sidecarExistsNoFollow(walPath)) return
            if (!sidecarExistsNoFollow(shmPath)) return
            // -shm is a pure memory-mapped WAL index cache containing no committed frames.
            // When -wal is absent, an orphaned -shm would otherwise persist across PRAGMA journal_mode=DELETE.
            check(unlink(shmPath) == 0 || errno == ENOENT) {
                "Failed to remove orphaned iOS master.db -shm sidecar: errno=$errno"
            }
        }

        private fun recoverWalSidecarsIfPresent(dbPath: String) {
            val walPath = "$dbPath-wal"
            val shmPath = "$dbPath-shm"
            val walExists = sidecarExistsNoFollow(walPath)
            val shmExists = sidecarExistsNoFollow(shmPath)
            if (!walExists && !shmExists) return
            if (!walExists) {
                unlinkOrphanedShmIfSafe(walPath, shmPath)
                check(!sidecarExistsNoFollow(walPath) && !sidecarExistsNoFollow(shmPath)) {
                    "iOS master.db orphaned -shm sidecar persisted after cleanup"
                }
                return
            }
            val recoveryConn = BundledSQLiteDriver().open(dbPath, SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW)
            try {
                recoveryConn.prepare("PRAGMA trusted_schema=OFF").use { it.step() }
                recoveryConn.prepare("PRAGMA synchronous = FULL").use { it.step() }
                checkpointMasterWalRaw(recoveryConn)
                // Transition to DELETE journal mode before closing so SQLite guarantees unlink of
                // 0-byte -wal/-shm sidecars prior to immutable read-only inspection.
                recoveryConn.prepare("PRAGMA journal_mode = DELETE").use { it.step() }
            } finally {
                recoveryConn.close()
            }
            unlinkOrphanedShmIfSafe(walPath, shmPath)
            check(!sidecarExistsNoFollow(walPath) && !sidecarExistsNoFollow(shmPath)) {
                "iOS master.db WAL sidecars persisted after recovery checkpoint"
            }
        }

        private fun verifyExistingDatabaseReadOnly(
            dbPath: String,
            expectedHistory: IosMasterHistoryAnchorV1?,
        ): IosMasterHistoryAnchorV1 {
            val uri = buildString(dbPath.length + 24) {
                append("file:")
                if (!dbPath.startsWith("/")) append('/')
                for (ch in dbPath) {
                    when (ch) {
                        '%' -> append("%25")
                        '?' -> append("%3F")
                        '#' -> append("%23")
                        else -> append(ch)
                    }
                }
                append("?immutable=1")
            }
            val connection = BundledSQLiteDriver().open(uri, SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW or 0x00000040)
            return try {
                connection.prepare("PRAGMA trusted_schema=OFF").use { it.step() }
                val userVersion = connection.prepare("PRAGMA main.user_version").use { stmt ->
                    check(stmt.step()) { "Existing iOS master.db missing PRAGMA user_version" }
                    stmt.getLong(0).toInt()
                }
                check(userVersion == EXPECTED_SCHEMA_VERSION) {
                    "Existing iOS master.db schema version mismatch: expected=$EXPECTED_SCHEMA_VERSION observed=$userVersion"
                }
                val identityHash = connection.prepare("SELECT identity_hash FROM room_master_table WHERE id=42").use { stmt ->
                    check(stmt.step() && stmt.getColumnType(0) == 3) {
                        "Existing iOS master.db missing room_master_table identity hash"
                    }
                    val value = stmt.getText(0)
                    check(value.length == 32 && !stmt.step()) {
                        "Existing iOS master.db has invalid room_master_table identity hash"
                    }
                    value
                }
                // Verify all immutable-fact schema guards are present before opening writable.
                val presentTriggers = mutableSetOf<String>()
                connection.prepare("SELECT name FROM sqlite_master WHERE type='trigger'").use { stmt ->
                    while (stmt.step()) {
                        presentTriggers += stmt.getText(0)
                    }
                }
                for (requiredTrigger in ImmutableFactsCallback.triggerNames) {
                    check(requiredTrigger in presentTriggers) {
                        "Existing iOS master.db missing required immutable schema trigger: $requiredTrigger"
                    }
                }
                val observed = readHistoryAnchorFromSqliteConnection(connection, userVersion, identityHash)
                if (expectedHistory != null) {
                    check(observed == expectedHistory) {
                        "Existing iOS master.db history does not match bound original history anchor"
                    }
                }
                observed
            } finally {
                connection.close()
            }
        }

        private const val BRANCH_AUTHORITY_ANCHOR_SQL =
            "SELECT scope, assignmentId, deviceId, epoch, revision, sequence, journalHash " +
                "FROM branch_authority ORDER BY scope ASC"
        private const val JOURNAL_COUNT_SQL = "SELECT COUNT(*) FROM journal_envelope"
        private const val LATEST_JOURNAL_HASH_SQL =
            "SELECT hash FROM journal_envelope ORDER BY scope DESC, epoch DESC, sequence DESC LIMIT 1"

        private inline fun readHistoryAnchorWith(
            schemaVersion: Int,
            roomIdentityHash: String,
            query: (String, (SQLiteStatement) -> Unit) -> Unit,
        ): IosMasterHistoryAnchorV1 {
            val authorities = mutableListOf<IosMasterBranchAuthorityAnchorV1>()
            query(BRANCH_AUTHORITY_ANCHOR_SQL) { stmt ->
                while (stmt.step()) {
                    authorities += IosMasterBranchAuthorityAnchorV1(
                        scope = stmt.getText(0),
                        assignmentId = stmt.getText(1),
                        deviceId = stmt.getText(2),
                        epoch = stmt.getLong(3),
                        revision = stmt.getLong(4),
                        sequence = stmt.getLong(5),
                        journalHash = stmt.getText(6),
                    )
                }
            }
            var envelopeCount = 0L
            query(JOURNAL_COUNT_SQL) { stmt ->
                check(stmt.step()) { "Failed to read iOS master.db journal_envelope count" }
                envelopeCount = stmt.getLong(0)
            }
            var latestHash: String? = null
            query(LATEST_JOURNAL_HASH_SQL) { stmt ->
                if (stmt.step()) latestHash = stmt.getText(0)
            }
            return IosMasterHistoryAnchorV1(
                schemaVersion = schemaVersion,
                roomIdentityHash = roomIdentityHash,
                branchAuthorities = authorities,
                journalEnvelopeCount = envelopeCount,
                latestEnvelopeHash = latestHash,
            )
        }

        private fun readHistoryAnchorFromSqliteConnection(
            connection: SQLiteConnection,
            schemaVersion: Int,
            roomIdentityHash: String,
        ): IosMasterHistoryAnchorV1 = readHistoryAnchorWith(schemaVersion, roomIdentityHash) { sql, block ->
            connection.prepare(sql).use(block)
        }

        private suspend fun readHistoryAnchorFromTransactor(
            connection: androidx.room3.Transactor,
        ): IosMasterHistoryAnchorV1 {
            val schemaVersion = connection.usePrepared("PRAGMA main.user_version") { stmt ->
                check(stmt.step())
                stmt.getLong(0).toInt()
            }
            val identityHash = connection.usePrepared("SELECT identity_hash FROM room_master_table WHERE id=42") { stmt ->
                check(stmt.step() && stmt.getColumnType(0) == 3)
                stmt.getText(0)
            }
            return readHistoryAnchorWith(schemaVersion, identityHash) { sql, block ->
                connection.usePrepared(sql, block)
            }
        }

        private data class FileStamp(
            val device: Long,
            val inode: Long,
            val size: Long,
            val uid: Int,
            val mode: Int,
            val links: Long,
        )

        private fun statRegularDatabaseFile(path: String, verifySqliteHeader: Boolean = false): FileStamp = memScoped {
            val fd = openNoFollowReadOnly(path)
            check(fd >= 0) {
                if (verifySqliteHeader) "Existing iOS master.db is unavailable; refusing empty creation"
                else "iOS master.db is unavailable: errno=$errno"
            }
            try {
                val st = alloc<stat>()
                check(fstat(fd, st.ptr) == 0) { "iOS master.db fstat failed: errno=$errno" }
                val mode = st.st_mode.toInt()
                check((mode and S_IFMT) == S_IFREG) { "iOS master.db is not a regular file" }
                check(st.st_uid.toInt() == geteuid().toInt()) { "iOS master.db owner mismatch" }
                check(st.st_nlink.toLong() == 1L) { "iOS master.db must not have hard links" }
                if (verifySqliteHeader) {
                    check(st.st_size >= SQLITE_HEADER_MIN_BYTES) {
                        "Existing iOS master.db is empty or truncated (${st.st_size} bytes); refusing initialization"
                    }
                    val header = ByteArray(SQLITE_MAGIC_BYTES.size)
                    var offset = 0
                    header.usePinned { pinned ->
                        while (offset < header.size) {
                            val n = pread(fd, pinned.addressOf(offset), (header.size - offset).convert(), offset.toLong())
                            if (n < 0) {
                                if (errno == EINTR) continue
                                error("Failed reading existing iOS master.db header: errno=$errno")
                            }
                            check(n > 0L) { "Unexpected EOF reading existing iOS master.db header" }
                            offset += n.toInt()
                        }
                    }
                    check(header.contentEquals(SQLITE_MAGIC_BYTES)) {
                        "Existing iOS master.db does not contain a valid SQLite 3 header; refusing initialization"
                    }
                }
                FileStamp(
                    device = st.st_dev.toLong(),
                    inode = st.st_ino.toLong(),
                    size = st.st_size,
                    uid = st.st_uid.toInt(),
                    mode = mode,
                    links = st.st_nlink.toLong(),
                )
            } finally {
                close(fd)
            }
        }

        private fun openNoFollowReadOnly(path: String): Int {
            while (true) {
                val fd = open(path, O_RDONLY or O_NOFOLLOW)
                if (fd >= 0 || errno != EINTR) return fd
            }
        }

        private fun fileExists(path: String): Boolean {
            val fd = openNoFollowReadOnly(path)
            if (fd >= 0) {
                close(fd)
                return true
            }
            check(errno == ENOENT) { "iOS master.db path probe failed: errno=$errno" }
            return false
        }

        private fun encodeHex(bytes: ByteArray): String {
            val alphabet = "0123456789abcdef"
            return buildString(bytes.size * 2) {
                for (b in bytes) {
                    val v = b.toInt() and 0xff
                    append(alphabet[v ushr 4])
                    append(alphabet[v and 0x0f])
                }
            }
        }
    }

    internal class IosOwnedRoomDriver(
        private val expectedPath: String,
        private val verifyContinuity: () -> Unit,
        private val delegate: SQLiteDriver = BundledSQLiteDriver(),
        private val allowCreate: Boolean = true,
        private val expectedFileIdentity: Pair<Long, Long>? = null,
    ) : SQLiteDriver {
        override fun open(fileName: String): SQLiteConnection {
            check(fileName == expectedPath) { "Refusing foreign SQLite path outside owned iOS namespace" }
            verifyContinuity()
            if (expectedFileIdentity != null) {
                val before = statRegularDatabaseFile(fileName)
                check(before.device == expectedFileIdentity.first && before.inode == expectedFileIdentity.second) {
                    "Refusing SQLite open after iOS master.db file replacement"
                }
            }
            val connection = if (delegate is BundledSQLiteDriver) {
                val flags = if (allowCreate) {
                    SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE or SQLITE_OPEN_NOFOLLOW
                } else {
                    SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW
                }
                delegate.open(fileName, flags)
            } else {
                delegate.open(fileName)
            }
            var handoffComplete = false
            return try {
                verifyContinuity()
                if (expectedFileIdentity != null) {
                    val after = statRegularDatabaseFile(fileName)
                    check(after.device == expectedFileIdentity.first && after.inode == expectedFileIdentity.second) {
                        "iOS master.db file identity changed during SQLite open"
                    }
                }
                handoffComplete = true
                connection
            } catch (failure: Throwable) {
                if (!handoffComplete) {
                    try {
                        connection.close()
                    } catch (cleanupFailure: Throwable) {
                        failure.addSuppressed(cleanupFailure)
                    }
                }
                throw failure
            }
        }
    }
}
