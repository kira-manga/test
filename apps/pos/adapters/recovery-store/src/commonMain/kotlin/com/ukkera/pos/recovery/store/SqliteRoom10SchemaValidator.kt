package com.ukkera.pos.recovery.store

import androidx.sqlite.SQLiteConnection
import com.ukkera.pos.security.NativeHistoryOwnedSqlV2
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2
import com.ukkera.pos.security.NativeHistoryTableV2
import kotlin.coroutines.cancellation.CancellationException

/**
 * Shared pure-SQLite structural verification for Master Room Schema v10 restore candidates.
 * Used identically across JVM, Android, and iOS migration runners.
 */
internal fun validateRoom10Schema(
    conn: SQLiteConnection,
    targetSchemaVersion: Int = MasterRoomSchemaMigrationRegistry.TARGET_SCHEMA_VERSION,
    targetRoomIdentityHash: String = MasterRoomSchemaMigrationRegistry.ROOM_10_IDENTITY,
) {
    val actualVersion = try {
        conn.queryLong("PRAGMA main.user_version").toInt()
    } catch (cancelled: CancellationException) {
        throw cancelled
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
            "Expected user_version=$targetSchemaVersion after migration, got $actualVersion",
        )
    }
    val actualIdentity = try {
        conn.queryText("SELECT identity_hash FROM room_master_table WHERE id = 42")
    } catch (cancelled: CancellationException) {
        throw cancelled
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
            "Expected Room $targetSchemaVersion identity hash after migration",
        )
    }
    val existingTables = conn.sqliteObjects("table").keys
    val requiredTables = NativeHistoryTableV2.entries.map { it.sqlName }.toSet() + "room_master_table"
    if (!existingTables.containsAll(requiredTables)) {
        val missing = (requiredTables - existingTables).sorted()
        throw MasterRestoreMigrationException(
            MasterRestoreRefusal.SCHEMA_UNSUPPORTED,
            "Room 10 candidate missing required tables: $missing",
        )
    }
    for (table in NativeHistoryTableV2.entries) {
        val actualColumns = conn.tableColumns(table.sqlName)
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
            val actualIndices = conn.tableIndices(table.sqlName)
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
    if (conn.hasSqliteObject("trigger", "__rh_guard_1_update")) {
        val triggers = conn.sqliteObjects("trigger")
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
        if (conn.queryLong("SELECT count(*) FROM `runtime_history_write_frame_v2`") != 0L ||
            conn.queryLong("SELECT count(*) FROM `runtime_history_capture_v2`") != 0L
        ) {
            throw MasterRestoreMigrationException(
                MasterRestoreRefusal.INTEGRITY_FAILED,
                "Restored candidate contains an uncommitted runtime history write frame",
            )
        }
    }
}

internal data class ObservedSqliteColumn(
    val ordinal: Int,
    val name: String,
    val type: String,
    val notNull: Boolean,
    val pkOrdinal: Int,
)

internal data class ObservedSqliteIndex(
    val name: String,
    val unique: Boolean,
    val columns: List<String>,
)

internal fun SQLiteConnection.execSql(sql: String) {
    prepare(sql).use { it.step() }
}

internal fun SQLiteConnection.queryLong(sql: String): Long =
    prepare(sql).use { stmt ->
        check(stmt.step()) { "Expected row for $sql" }
        stmt.getLong(0)
    }

internal fun SQLiteConnection.queryText(sql: String): String =
    prepare(sql).use { stmt ->
        check(stmt.step()) { "Expected row for $sql" }
        stmt.getText(0)
    }

internal fun SQLiteConnection.hasRows(sql: String): Boolean =
    prepare(sql).use { stmt -> stmt.step() }

internal fun SQLiteConnection.hasSqliteObject(type: String, name: String): Boolean =
    prepare("SELECT 1 FROM main.sqlite_master WHERE type = ? AND name = ?").use { stmt ->
        stmt.bindText(1, type)
        stmt.bindText(2, name)
        stmt.step()
    }

internal fun SQLiteConnection.sqliteObjects(type: String): Map<String, Pair<String, String?>> = buildMap {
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

internal fun SQLiteConnection.tableColumns(tableName: String): List<ObservedSqliteColumn> = buildList {
    val quoted = "`" + tableName.replace("`", "``") + "`"
    prepare("PRAGMA table_xinfo($quoted)").use { stmt ->
        while (stmt.step()) {
            if (stmt.getLong(6) != 0L) continue
            add(
                ObservedSqliteColumn(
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

internal fun SQLiteConnection.tableIndices(tableName: String): Map<String, ObservedSqliteIndex> {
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
            put(indexName, ObservedSqliteIndex(indexName, unique, cols))
        }
    }
}
