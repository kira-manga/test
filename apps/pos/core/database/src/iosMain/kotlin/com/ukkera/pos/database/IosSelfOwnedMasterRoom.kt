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
import kotlinx.cinterop.ExperimentalForeignApi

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
 * exact path identity and [IosSelfOwnedOriginalNamespace.assertContinuity].
 */
@OptIn(ExperimentalForeignApi::class)
public class IosSelfOwnedMasterRoom private constructor(
    private val namespace: IosSelfOwnedOriginalNamespace,
    internal val database: MasterRoomDatabase,
    public val databasePath: String,
    public val createdThisLifetime: Boolean,
) : AutoCloseable {
    private var closed: Boolean = false

    /** Re-verifies native namespace/boot continuity before allowing downstream Master composition. */
    public fun assertActive() {
        check(!closed) { "iOS owned MasterRoomDatabase is closed" }
        namespace.assertContinuity()
    }

    /**
     * Composes one genuine [LocalMasterEndpoint] over this exact owned Room v10 database and
     * Keychain-backed [IosDeviceProtectedLocalStorage] + [IosLocalPasswordHasher] (E3-032 / #252).
     * Never invents accounts, sessions, permissions, or synthetic providers.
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
        assertActive()
        val protection = IosDeviceProtectedLocalStorage(
            expectedReference = storageKeyReference,
            storageKey = storageKey,
            requireCurrentLifetime = { !closed && runCatching { namespace.assertContinuity() }.isSuccess },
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

        /** Creates one brand-new owned current-schema v10 Room database inside an empty namespace. */
        public fun createNew(namespace: IosSelfOwnedOriginalNamespace): IosSelfOwnedMasterRoom {
            namespace.assertContinuity()
            val dbPath = "${namespace.databaseDirectoryPath()}/$DATABASE_FILE_NAME"
            check(!fileExists(dbPath)) { "iOS master.db already exists; use openExisting" }
            val database = openAndVerifyRoom(namespace, dbPath)
            check(fileExists(dbPath)) { "iOS master.db was not created on disk during initialization" }
            return IosSelfOwnedMasterRoom(namespace, database, dbPath, createdThisLifetime = true)
        }

        /** Opens an existing owned current-schema v10 Room database without ever creating a replacement. */
        public fun openExisting(namespace: IosSelfOwnedOriginalNamespace): IosSelfOwnedMasterRoom {
            namespace.assertContinuity()
            val dbPath = "${namespace.databaseDirectoryPath()}/$DATABASE_FILE_NAME"
            check(fileExists(dbPath)) { "Existing iOS master.db is unavailable; refusing empty creation" }
            val database = openAndVerifyRoom(namespace, dbPath)
            return IosSelfOwnedMasterRoom(namespace, database, dbPath, createdThisLifetime = false)
        }

        private fun openAndVerifyRoom(
            namespace: IosSelfOwnedOriginalNamespace,
            dbPath: String,
        ): MasterRoomDatabase {
            val driver = IosOwnedRoomDriver(namespace, dbPath)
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
                runCatching { database.close() }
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

    private class IosOwnedRoomDriver(
        private val namespace: IosSelfOwnedOriginalNamespace,
        private val expectedPath: String,
    ) : SQLiteDriver {
        private val delegate = BundledSQLiteDriver()

        override fun open(fileName: String): SQLiteConnection {
            check(fileName == expectedPath) { "Refusing foreign SQLite path outside owned iOS namespace" }
            namespace.assertContinuity()
            val connection = delegate.open(fileName)
            namespace.assertContinuity()
            return connection
        }
    }
}
