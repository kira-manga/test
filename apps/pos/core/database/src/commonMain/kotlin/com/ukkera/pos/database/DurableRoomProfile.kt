package com.ukkera.pos.database

import androidx.room3.RoomDatabase
import androidx.room3.Transactor
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.security.SelfOwnedNativeRoomCoroutineDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/**
 * Room3 3.0.3 WAL durability profile (Option B / #727):
 * - Enforces `PRAGMA journal_mode = WAL` with `PRAGMA synchronous = FULL`, `PRAGMA foreign_keys = ON`,
 *   `PRAGMA busy_timeout = 15000`, `PRAGMA wal_autocheckpoint = 1000`, and right-sized page cache
 *   (`PRAGMA cache_size = -8192` on writer / `-4096` on pooled WAL readers, bounding total native RAM).
 * - Intercepts Room's automatic WAL `PRAGMA synchronous = NORMAL` downgrade during initial connection
 *   setup so `FULL` durability holds BEFORE migrations, schema creation, and every subsequent query
 *   (without silently repairing explicit post-open tampering).
 * - Standard non-owned databases use Room's full multi-connection WAL reader/writer pool; self-owned
 *   custody drivers retain their single owned writer pool while running in WAL + `synchronous = FULL`.
 */
internal fun <T : RoomDatabase> buildDurableRoom(
    builder: RoomDatabase.Builder<T>,
    driver: SQLiteDriver = BundledSQLiteDriver(),
): T {
    require(!driver.hasConnectionPool) { "Driver-internal pools are not qualified" }
    val owned = (driver as? SelfOwnedNativeRoomCoroutineDriver)?.ownedRoomCoroutines
    val configuredDriver = if (owned != null) driver else DurableWalSqliteDriver(driver)
    val configuredBuilder = builder
        .setDriver(configuredDriver)
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        .setQueryCoroutineContext(owned?.contextForActualBuilder(driver) ?: Dispatchers.IO)
        .addCallback(DurableRoomTuningCallback)
        .addCallback(ImmutableFactsCallback)
    if (owned != null) {
        configuredBuilder.setSingleConnectionPool()
    }
    val database = configuredBuilder.build()
    owned?.afterActualBuilder(driver)
    return database
}

/** Platform-specific writer SQLite page cache size in KiB (negative = KiB): 16 MiB desktop/iOS, 8 MiB Android. */
internal expect fun durableRoomWriterCacheSizeKib(): Int

internal suspend fun requireDurableWriter(connection: Transactor) {
    check(!connection.inTransaction()) { "Success must not escape an enclosing transaction" }
    check(connection.usePrepared("PRAGMA main.journal_mode") { it.step() && it.getText(0).lowercase() == "wal" }) {
        "Unexpected journal mode: WAL required"
    }
    check(connection.usePrepared("PRAGMA main.synchronous") { it.step() && it.getLong(0) == 2L }) { "Writer is not synchronous FULL" }
    check(connection.usePrepared("PRAGMA foreign_keys") { it.step() && it.getLong(0) == 1L }) { "Foreign keys are disabled" }
    check(connection.usePrepared("PRAGMA database_list") {
        var persistentMain = false
        while (it.step()) if (it.getText(1) == "main") persistentMain = it.getText(2).isNotEmpty()
        persistentMain
    }) { "Master financial storage must be file-backed" }
}

/**
 * Pure read-only durability gate: on a single-connection self-owned [RoomRuntimeHistoryOwner] whose
 * writer connection has already passed [requireDurableWriter] on open/write, skips re-running the
 * 4 connection-persistent SQLite PRAGMAs on every read while still forbidding nested transactions.
 * Write loans and direct/unowned databases always run the full [requireDurableWriter] check.
 */
internal suspend fun requireDurableReadConnection(database: MasterRoomDatabase, connection: Transactor) {
    if (database.runtimeHistoryOwner?.isWriterDurabilityVerified() == true) {
        check(!connection.inTransaction()) { "Success must not escape an enclosing transaction" }
    } else {
        requireDurableWriter(connection)
    }
}

/** Explicitly checkpoints and truncates the WAL into the main database file (`closed_wal_bytes == 0`). */
internal suspend fun checkpointMasterWal(connection: Transactor) {
    connection.usePrepared("PRAGMA main.wal_checkpoint(TRUNCATE)") { stmt ->
        check(stmt.step()) { "WAL checkpoint returned no status row" }
        val busy = stmt.getLong(0)
        val log = stmt.getLong(1)
        val checkpointed = stmt.getLong(2)
        check(!stmt.step()) { "WAL checkpoint returned multiple status rows" }
        check(busy == 0L && (log == -1L || log == checkpointed)) {
            "WAL checkpoint incomplete: busy=$busy log=$log checkpointed=$checkpointed"
        }
    }
}

/** Synchronous WAL checkpoint for raw SQLiteConnection lifecycle/backup/compaction boundaries. */
internal fun checkpointMasterWalRaw(connection: SQLiteConnection) {
    connection.prepare("PRAGMA main.wal_checkpoint(TRUNCATE)").use { stmt ->
        check(stmt.step()) { "WAL checkpoint returned no status row" }
        val busy = stmt.getLong(0)
        val log = stmt.getLong(1)
        val checkpointed = stmt.getLong(2)
        check(!stmt.step()) { "WAL checkpoint returned multiple status rows" }
        check(busy == 0L && (log == -1L || log == checkpointed)) {
            "WAL checkpoint incomplete: busy=$busy log=$log checkpointed=$checkpointed"
        }
    }
}

/** Connection-local SQLite WAL & page cache tuning applied on database open. */
private object DurableRoomTuningCallback : RoomDatabase.Callback() {
    override suspend fun onOpen(connection: SQLiteConnection) {
        connection.prepare("PRAGMA synchronous = FULL").use { it.step() }
        connection.prepare("PRAGMA foreign_keys = ON").use { it.step() }
        connection.prepare("PRAGMA busy_timeout = 15000").use { it.step() }
        connection.prepare("PRAGMA wal_autocheckpoint = 1000").use { it.step() }
        connection.prepare("PRAGMA temp_store = MEMORY").use { it.step() }
        connection.prepare("PRAGMA cache_size = ${durableRoomWriterCacheSizeKib()}").use { it.step() }
    }
}

private class DurableWalSqliteDriver(
    private val delegate: SQLiteDriver,
) : SQLiteDriver {
    override val hasConnectionPool: Boolean get() = false

    override fun open(fileName: String): SQLiteConnection {
        val raw = delegate.open(fileName)
        return try {
            // Apply connection-local defaults on BOTH writer and WAL reader pool connections.
            // Pooled reader connections keep a bounded 4 MiB cache (-4096); writer upgrades in onOpen.
            raw.prepare("PRAGMA synchronous = FULL").use { it.step() }
            raw.prepare("PRAGMA foreign_keys = ON").use { it.step() }
            raw.prepare("PRAGMA busy_timeout = 15000").use { it.step() }
            raw.prepare("PRAGMA temp_store = MEMORY").use { it.step() }
            raw.prepare("PRAGMA cache_size = -4096").use { it.step() }
            DurableWalConnection(raw)
        } catch (failure: Throwable) {
            try { raw.close() } catch (_: Throwable) { }
            throw failure
        }
    }

    private class DurableWalConnection(
        private val raw: SQLiteConnection,
    ) : SQLiteConnection {
        private var initialSyncEnforced = false
        private var readOnlyConnection = false
        private var closed = false

        override fun inTransaction(): Boolean = raw.inTransaction()

        override fun prepare(sql: String): SQLiteStatement {
            val trimmed = sql.trim()
            if (trimmed.equals("PRAGMA query_only = 1", ignoreCase = true) ||
                trimmed.equals("PRAGMA query_only=1", ignoreCase = true) ||
                trimmed.equals("PRAGMA query_only = ON", ignoreCase = true)
            ) {
                readOnlyConnection = true
            }
            val actualSql = if (!initialSyncEnforced && isRoomInitialNormalSync(trimmed)) {
                initialSyncEnforced = true
                "PRAGMA synchronous = FULL"
            } else {
                // Keep armed across Room's initial PRAGMA setup (journal_mode, foreign_keys,
                // busy_timeout, query_only, user_version) so Room's single WAL-init
                // `PRAGMA synchronous = NORMAL` is upgraded to FULL on both writer and reader
                // connections, then disarm on the first non-PRAGMA SQL statement so any later
                // caller downgrade (`PRAGMA synchronous = NORMAL`) executes verbatim and fails closed.
                if (!initialSyncEnforced && !trimmed.startsWith("PRAGMA ", ignoreCase = true)) {
                    initialSyncEnforced = true
                }
                sql
            }
            return raw.prepare(actualSql)
        }

        override fun close() {
            if (closed) return
            closed = true
            try {
                if (!readOnlyConnection) {
                    val activeTx = try { raw.inTransaction() } catch (_: Throwable) { true }
                    if (!activeTx) {
                        try {
                            checkpointMasterWalRaw(raw)
                        } catch (_: Throwable) {
                            // Best-effort truncate on close (e.g. in-memory DB or concurrent reader still open);
                            // explicit backup/migration/compaction boundaries call checkpointMasterWalRaw fail-closed.
                        }
                    }
                }
            } finally {
                raw.close()
            }
        }

        private fun isRoomInitialNormalSync(normalized: String): Boolean =
            normalized.equals("PRAGMA synchronous = NORMAL", ignoreCase = true) ||
                normalized.equals("PRAGMA main.synchronous = NORMAL", ignoreCase = true)
    }
}

/** Immutable financial facts cannot be rewritten even through an accidental internal DAO. */
internal object ImmutableFactsCallback : RoomDatabase.Callback() {
    private val immutableIdentity: Map<String, String> = mapOf(
        "operation_result" to "scope=NEW.scope AND (operationId=NEW.operationId OR (epoch=NEW.epoch AND sequence=NEW.sequence))",
        "journal_envelope" to "scope=NEW.scope AND ((epoch=NEW.epoch AND sequence=NEW.sequence) OR operationId=NEW.operationId)",
        "audit_event" to "id=NEW.id",
        "outbox_intent" to "scope=NEW.scope AND operationId=NEW.operationId AND ordinal=NEW.ordinal",
        "branch_authority" to "scope=NEW.scope",
        "aggregate_state" to "scope=NEW.scope AND kind=NEW.kind AND id=NEW.id",
        "unique_claim" to "scope=NEW.scope AND namespace=NEW.namespace AND `key`=NEW.`key`",
    )
    private data class GuardDefinition(val table: String, val sql: String)
    // One definition supplies both creation and verification. Room's identity hash
    // does not include trigger bodies; checking names alone misses a no-op/wrong-table
    // guard. Exact DDL comparison is intentional for this pinned SQLite/schema profile.
    // This detects schema drift, NOT a hostile process able to rewrite the live file.
    private val definitions: Map<String, GuardDefinition> = buildMap {
        for (table in listOf("operation_result", "journal_envelope", "audit_event", "outbox_intent")) {
            for (operation in listOf("UPDATE", "DELETE")) {
                val name = "${table}_immutable_${operation.lowercase()}"
                put(name, GuardDefinition(table, "CREATE TRIGGER $name BEFORE $operation ON $table BEGIN SELECT RAISE(ABORT, 'immutable fact'); END"))
            }
        }
        // REPLACE performs an implicit delete which does not necessarily fire DELETE
        // triggers (recursive_triggers is normally off). Reject it BEFORE conflict
        // replacement, including conflicts on each alternate unique identity.
        for ((table, predicate) in immutableIdentity) {
            val name = "${table}_no_replace"
            put(name, GuardDefinition(table, "CREATE TRIGGER $name BEFORE INSERT ON $table WHEN EXISTS(SELECT 1 FROM $table WHERE $predicate) BEGIN SELECT RAISE(ABORT, 'identity already exists'); END"))
        }
        put("aggregate_revision_insert", GuardDefinition("aggregate_state", "CREATE TRIGGER aggregate_revision_insert BEFORE INSERT ON aggregate_state WHEN NEW.revision != 1 BEGIN SELECT RAISE(ABORT, 'initial revision'); END"))
        put("aggregate_revision_update", GuardDefinition("aggregate_state", "CREATE TRIGGER aggregate_revision_update BEFORE UPDATE ON aggregate_state WHEN NEW.revision != OLD.revision + 1 OR NEW.scope != OLD.scope OR NEW.kind != OLD.kind OR NEW.id != OLD.id BEGIN SELECT RAISE(ABORT, 'aggregate identity or revision'); END"))
    }

    val triggerNames: List<String> get() = definitions.keys.toList()

    override suspend fun onCreate(connection: SQLiteConnection) {
        for (guard in definitions.values) connection.prepare(guard.sql).use { it.step() }
    }

    override suspend fun onOpen(connection: SQLiteConnection) {
        // Verification only: journal/synchronous configuration was done earlier by
        // Room, including the migration. Never silently repair missing integrity guards.
        for ((name, expected) in definitions) {
            connection.prepare("SELECT tbl_name, sql FROM sqlite_master WHERE type='trigger' AND name=?").use {
                it.bindText(1, name)
                check(it.step() && it.getText(0) == expected.table && it.getText(1) == expected.sql) {
                    "Missing or changed immutable schema guard"
                }
            }
        }
    }
}
