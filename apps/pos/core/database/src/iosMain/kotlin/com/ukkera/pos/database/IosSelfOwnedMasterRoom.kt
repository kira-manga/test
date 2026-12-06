package com.ukkera.pos.database

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosDeviceProtectedLocalStorage
import com.ukkera.pos.security.IosLocalAuthenticationEntropy
import com.ukkera.pos.security.IosLocalPasswordHasher
import com.ukkera.pos.security.IosSelfOwnedOriginalNamespace
import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.LocalAuthenticatedPeerSource
import com.ukkera.pos.security.LocalAuthenticationEnvironment
import com.ukkera.pos.security.ProtectedPepperReference
import com.ukkera.pos.security.ProtectedStorageKeyReference
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.runBlocking
import platform.posix.ENOENT
import platform.posix.O_NOFOLLOW
import platform.posix.O_RDONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.open

/**
 * Genuine iPhone/iPad owned current-schema Room v10 database acquisition (E3-030 / #250).
 *
 * Binds one [MasterRoomDatabase] instance strictly to an open, continuity-verified
 * [IosSelfOwnedOriginalNamespace] using [BundledSQLiteDriver] and the exact shared
 * [buildOwnedMasterRoom] schema v10 profile (including all protected-table triggers,
 * immutable-facts guards, foreign keys, and durability PRAGMAs).
 *
 * [openExisting] refuses a missing `master.db` instead of silently creating an empty database;
 * [createNew] requires an empty `database` directory. Every SQLite connection open re-verifies
 * exact path identity and namespace continuity, closing any newly opened connection before
 * throwing if the post-open check fails (#466).
 */
@OptIn(ExperimentalForeignApi::class)
public class IosSelfOwnedMasterRoom private constructor(
    private val verifyNamespaceContinuity: () -> Unit,
    internal val database: MasterRoomDatabase,
    public val databasePath: String,
    public val createdThisLifetime: Boolean,
    internal val isSimulatorFixture: Boolean,
) : AutoCloseable {
    private var closed: Boolean = false

    /** Re-verifies native namespace/boot continuity before allowing downstream Master composition. */
    public fun assertActive() {
        check(!closed) { "iOS owned MasterRoomDatabase is closed" }
        verifyNamespaceContinuity()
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
            requireCurrentLifetime = { !closed && runCatching { verifyNamespaceContinuity() }.isSuccess },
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
            maximumConcurrentAuthentication = 4,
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
            workers = 2,
            maximumQueuedRequests = 64,
            maximumRequestMillis = 15_000L,
            physicalRecordingGate = physicalRecordingGate,
            stockProjection = stockProjection,
        )
        return composition.endpoint
    }

    override fun close() {
        if (closed) return
        closed = true
        database.close()
    }

    override fun toString(): String = "IosSelfOwnedMasterRoom([REDACTED])"

    public companion object {
        private const val DATABASE_FILE_NAME = "master.db"

        /** Creates one brand-new owned current-schema v10 Room database inside an OS-verified production namespace. */
        public fun createNew(namespace: IosSelfOwnedOriginalNamespace): IosSelfOwnedMasterRoom =
            createNewInternal(
                databaseDirectoryPath = namespace::databaseDirectoryPath,
                verifyContinuity = namespace::assertContinuity,
                isSimulatorFixture = false,
            )

        /** Opens an existing owned current-schema v10 Room database inside an OS-verified production namespace. */
        public fun openExisting(namespace: IosSelfOwnedOriginalNamespace): IosSelfOwnedMasterRoom =
            openExistingInternal(
                databaseDirectoryPath = namespace::databaseDirectoryPath,
                verifyContinuity = namespace::assertContinuity,
                isSimulatorFixture = false,
            )

        /** Simulator-test-only fixture creation; never accepted by production composition APIs (#462). */
        internal fun createNewForSimulatorFixture(
            databaseDirectoryPath: () -> String,
            verifyContinuity: () -> Unit,
        ): IosSelfOwnedMasterRoom =
            createNewInternal(
                databaseDirectoryPath = databaseDirectoryPath,
                verifyContinuity = verifyContinuity,
                isSimulatorFixture = true,
            )

        /** Simulator-test-only fixture reopen; never accepted by production composition APIs (#462). */
        internal fun openExistingForSimulatorFixture(
            databaseDirectoryPath: () -> String,
            verifyContinuity: () -> Unit,
        ): IosSelfOwnedMasterRoom =
            openExistingInternal(
                databaseDirectoryPath = databaseDirectoryPath,
                verifyContinuity = verifyContinuity,
                isSimulatorFixture = true,
            )

        private fun createNewInternal(
            databaseDirectoryPath: () -> String,
            verifyContinuity: () -> Unit,
            isSimulatorFixture: Boolean,
        ): IosSelfOwnedMasterRoom {
            verifyContinuity()
            val dbPath = "${databaseDirectoryPath()}/$DATABASE_FILE_NAME"
            check(!fileExists(dbPath)) { "iOS master.db already exists; use openExisting" }
            val database = openAndVerifyRoom(dbPath, verifyContinuity)
            return try {
                check(fileExists(dbPath)) { "iOS master.db was not created on disk during initialization" }
                IosSelfOwnedMasterRoom(
                    verifyNamespaceContinuity = verifyContinuity,
                    database = database,
                    databasePath = dbPath,
                    createdThisLifetime = true,
                    isSimulatorFixture = isSimulatorFixture,
                )
            } catch (failure: Throwable) {
                try {
                    database.close()
                } catch (cleanupFailure: Throwable) {
                    failure.addSuppressed(cleanupFailure)
                }
                throw failure
            }
        }

        private fun openExistingInternal(
            databaseDirectoryPath: () -> String,
            verifyContinuity: () -> Unit,
            isSimulatorFixture: Boolean,
        ): IosSelfOwnedMasterRoom {
            verifyContinuity()
            val dbPath = "${databaseDirectoryPath()}/$DATABASE_FILE_NAME"
            check(fileExists(dbPath)) { "Existing iOS master.db is unavailable; refusing empty creation" }
            val database = openAndVerifyRoom(dbPath, verifyContinuity)
            return IosSelfOwnedMasterRoom(
                verifyNamespaceContinuity = verifyContinuity,
                database = database,
                databasePath = dbPath,
                createdThisLifetime = false,
                isSimulatorFixture = isSimulatorFixture,
            )
        }

        private fun openAndVerifyRoom(
            dbPath: String,
            verifyContinuity: () -> Unit,
        ): MasterRoomDatabase {
            val driver = IosOwnedRoomDriver(dbPath, verifyContinuity)
            val builder = Room.databaseBuilder<MasterRoomDatabase>(
                name = dbPath,
                factory = MasterRoomConstructor::initialize,
            )
            val database = buildOwnedMasterRoom(builder, driver)
            try {
                // Force lazy Room 3 initialization, schema v10 creation/verification, and
                // durability PRAGMAs (TRUNCATE + synchronous=FULL + foreign_keys=ON) immediately.
                runBlocking {
                    database.useWriterConnection { connection ->
                        requireDurableWriter(connection)
                        connection.usePrepared("SELECT identity_hash FROM room_master_table WHERE id=42") {
                            check(it.step() && it.getColumnType(0) == 3 && it.getText(0).length == 32 && !it.step())
                        }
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

        private fun fileExists(path: String): Boolean {
            val fd = open(path, O_RDONLY or O_NOFOLLOW)
            if (fd >= 0) {
                close(fd)
                return true
            }
            check(errno == ENOENT) { "iOS master.db path probe failed: errno=$errno" }
            return false
        }
    }

    internal class IosOwnedRoomDriver(
        private val expectedPath: String,
        private val verifyContinuity: () -> Unit,
        private val delegate: SQLiteDriver = BundledSQLiteDriver(),
    ) : SQLiteDriver {
        override fun open(fileName: String): SQLiteConnection {
            check(fileName == expectedPath) { "Refusing foreign SQLite path outside owned iOS namespace" }
            verifyContinuity()
            val connection = delegate.open(fileName)
            var handoffComplete = false
            return try {
                verifyContinuity()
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
